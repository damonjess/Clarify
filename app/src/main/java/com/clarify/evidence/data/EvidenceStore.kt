package com.clarify.evidence.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One recorded action taken on an exhibit. The log exists so any output can be traced back. */
data class Operation(
    val at: Long,
    val tool: String,
    val detail: String,
    val output: String? = null
)

/** A single imported file plus everything we know about it. */
data class EvidenceItem(
    val id: String,
    val name: String,
    val kind: String,            // "image" or "video"
    val sha256: String,
    val sizeBytes: Long,
    val ingestedAt: Long,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
    val details: List<Pair<String, String>>,
    val operations: List<Operation>
)

/**
 * Everything lives in the app's private storage:
 *   files/cases/<id>/original.<ext>   the untouched copy
 *   files/cases/<id>/meta.json        hash, details and the operation log
 *   files/cases/<id>/derived-*.png    outputs
 *   files/reports/<name>.pdf          generated reports
 *
 * The original is written once and never modified. Every adjustment produces a new file.
 */
class EvidenceStore(private val context: Context) {

    private val root: File = File(context.filesDir, "cases")

    fun items(): List<EvidenceItem> {
        root.mkdirs()
        return (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory }
            .mapNotNull { readMeta(it) }
            .sortedByDescending { it.ingestedAt }
    }

    fun item(id: String): EvidenceItem? = readMeta(File(root, id))

    fun originalFile(item: EvidenceItem): File? =
        (File(root, item.id).listFiles() ?: emptyArray())
            .firstOrNull { it.name.startsWith("original") }

    fun ingest(uri: Uri, mimeType: String?): EvidenceItem {
        val id = UUID.randomUUID().toString()
        val dir = File(root, id).apply { mkdirs() }
        val name = displayName(uri)
        val extension = name.substringAfterLast('.', "").lowercase().take(8)
        val kind = when {
            mimeType?.startsWith("video/") == true -> "video"
            mimeType?.startsWith("image/") == true -> "image"
            extension in VIDEO_EXTENSIONS -> "video"
            else -> "image"
        }
        val target = File(dir, if (extension.isEmpty()) "original" else "original.$extension")

        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val input = context.contentResolver.openInputStream(uri)
            ?: error("The selected file could not be opened.")
        input.use { stream ->
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                    size += read
                }
                out.flush()
                out.fd.sync()
            }
        }
        val hash = digest.digest().toHex()

        var width: Int? = null
        var height: Int? = null
        var durationMs: Long? = null

        if (kind == "image") {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.absolutePath, bounds)
            width = bounds.outWidth.takeIf { it > 0 }
            height = bounds.outHeight.takeIf { it > 0 }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(target.absolutePath)
                durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                width = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                height = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            } catch (_: Throwable) {
                // Unsupported container: the file is still preserved and hashed.
            } finally {
                retriever.release()
            }
        }

        val details = mutableListOf<Pair<String, String>>()
        details += "Original file name" to name
        details += "Stored as" to target.name
        details += "Type" to kind
        if (width != null && height != null) details += "Dimensions" to "$width x $height"
        if (durationMs != null) details += "Duration" to formatDuration(durationMs)
        details += "Bytes" to size.toString()
        details += "SHA-256" to hash
        details += "Imported at" to formatTimestamp(System.currentTimeMillis())
        details += "Device" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
        details += "Android" to android.os.Build.VERSION.RELEASE
        details += imageMetadata(target)

        val item = EvidenceItem(
            id = id,
            name = name,
            kind = kind,
            sha256 = hash,
            sizeBytes = size,
            ingestedAt = System.currentTimeMillis(),
            width = width,
            height = height,
            durationMs = durationMs,
            details = details,
            operations = listOf(
                Operation(System.currentTimeMillis(), "Import", "Copied from source and hashed", target.name)
            )
        )
        writeMeta(item)
        return item
    }

    fun addOperation(item: EvidenceItem, tool: String, detail: String, output: String? = null): EvidenceItem {
        val updated = item.copy(
            operations = item.operations + Operation(System.currentTimeMillis(), tool, detail, output)
        )
        writeMeta(updated)
        return updated
    }

    /** Writes an adjusted copy next to the original and records what produced it. */
    fun exportDerivative(
        item: EvidenceItem,
        bitmap: Bitmap,
        tool: String,
        detail: String
    ): EvidenceItem {
        val dir = File(root, item.id).apply { mkdirs() }
        val file = File(dir, "derived-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        val hash = sha256(file)
        return addOperation(item, tool, detail, "${file.name} · SHA-256 $hash")
    }

    /** Recomputes the hash of the stored original and compares it with the value recorded at import. */
    fun verify(item: EvidenceItem): Pair<Boolean, String> {
        val file = originalFile(item) ?: return false to "Original file is missing."
        val actual = sha256(file)
        return (actual == item.sha256) to actual
    }

    // ---------- storage helpers ----------

    private fun readMeta(dir: File): EvidenceItem? {
        val file = File(dir, "meta.json")
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText())
            val details = mutableListOf<Pair<String, String>>()
            val detailsJson = json.optJSONArray("details") ?: JSONArray()
            for (i in 0 until detailsJson.length()) {
                val entry = detailsJson.getJSONObject(i)
                details += entry.getString("key") to entry.getString("value")
            }
            val operations = mutableListOf<Operation>()
            val operationsJson = json.optJSONArray("operations") ?: JSONArray()
            for (i in 0 until operationsJson.length()) {
                val entry = operationsJson.getJSONObject(i)
                operations += Operation(
                    at = entry.getLong("at"),
                    tool = entry.getString("tool"),
                    detail = entry.getString("detail"),
                    output = if (entry.isNull("output")) null else entry.getString("output")
                )
            }
            EvidenceItem(
                id = json.getString("id"),
                name = json.getString("name"),
                kind = json.getString("kind"),
                sha256 = json.getString("sha256"),
                sizeBytes = json.getLong("sizeBytes"),
                ingestedAt = json.getLong("ingestedAt"),
                width = if (json.isNull("width")) null else json.getInt("width"),
                height = if (json.isNull("height")) null else json.getInt("height"),
                durationMs = if (json.isNull("durationMs")) null else json.getLong("durationMs"),
                details = details,
                operations = operations
            )
        }.getOrNull()
    }

    private fun writeMeta(item: EvidenceItem) {
        val detailsJson = JSONArray()
        item.details.forEach { (key, value) ->
            detailsJson.put(JSONObject().put("key", key).put("value", value))
        }
        val operationsJson = JSONArray()
        item.operations.forEach { operation ->
            operationsJson.put(
                JSONObject()
                    .put("at", operation.at)
                    .put("tool", operation.tool)
                    .put("detail", operation.detail)
                    .put("output", operation.output ?: JSONObject.NULL)
            )
        }
        val json = JSONObject()
            .put("id", item.id)
            .put("name", item.name)
            .put("kind", item.kind)
            .put("sha256", item.sha256)
            .put("sizeBytes", item.sizeBytes)
            .put("ingestedAt", item.ingestedAt)
            .put("width", item.width ?: JSONObject.NULL)
            .put("height", item.height ?: JSONObject.NULL)
            .put("durationMs", item.durationMs ?: JSONObject.NULL)
            .put("details", detailsJson)
            .put("operations", operationsJson)
        val dir = File(root, item.id).apply { mkdirs() }
        File(dir, "meta.json").writeText(json.toString(2))
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index)
                }
            }
        return uri.lastPathSegment ?: "evidence"
    }

    private fun imageMetadata(file: File): List<Pair<String, String>> {
        val exif = onlyIfImage(file) ?: return emptyList()
        return runCatching {
            buildList {
                fun addIfPresent(label: String, tag: String) {
                    exif.getAttribute(tag)?.takeIf { it.isNotBlank() }?.let { add(label to it) }
                }
                addIfPresent("Camera make", ExifInterface.TAG_MAKE)
                addIfPresent("Camera model", ExifInterface.TAG_MODEL)
                addIfPresent("Captured at", ExifInterface.TAG_DATETIME_ORIGINAL)
                addIfPresent("Software", ExifInterface.TAG_SOFTWARE)
                addIfPresent("Exposure", ExifInterface.TAG_EXPOSURE_TIME)
                addIfPresent("ISO", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                addIfPresent("Focal length", ExifInterface.TAG_FOCAL_LENGTH)
            }
        }.getOrDefault(emptyList())
    }

    private fun onlyIfImage(file: File): ExifInterface? =
        runCatching { ExifInterface(file.absolutePath) }.getOrNull()

    // ---------- small utilities ----------

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte ->
        "%02x".format(byte.toInt() and 0xff)
    }

    companion object {
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mov", "m4v", "mkv", "avi", "3gp", "3g2", "ts", "mts", "m2ts", "webm", "wmv", "flv"
        )

        fun formatDuration(millis: Long): String {
            val totalSeconds = millis / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            return "%d:%02d".format(minutes, seconds)
        }

        fun formatTimestamp(millis: Long): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
    }
}
