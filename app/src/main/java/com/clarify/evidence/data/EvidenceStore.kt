package com.clarify.evidence.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.clarify.evidence.media.Annotation
import com.clarify.evidence.media.AnnotationKind
import com.clarify.evidence.media.FilterInstance
import com.clarify.evidence.media.FilterType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
    val operations: List<Operation>,
    val frameRate: Double? = null
)

/** A saved output plus the details needed to report it. */
data class ExportResult(
    val item: EvidenceItem,
    val file: File,
    val sha256: String
)

/** An exhibit together with its saved filter chain, for the browser list. */
data class ExhibitListing(
    val item: EvidenceItem,
    val chain: List<FilterInstance>
) {
    val activeFilters: Int get() = chain.count { it.enabled }
}

/**
 * Everything lives in the app's private storage:
 *   files/cases/<id>/original.<ext>   the untouched copy
 *   files/cases/<id>/meta.json        hash, details and the operation log
 *   files/cases/<id>/chain.json       the saved, non-destructive filter chain
 *   files/cases/<id>/annotations.json  saved overlay annotations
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

    fun listings(): List<ExhibitListing> = items().map { ExhibitListing(it, loadChain(it)) }

    /**
     * Files named by the processing log. Publishing a file and logging it are separate writes, so
     * only offer files that have a provenance entry: a crash between the two must not present an
     * unlogged output as if it were accounted for.
     */
    private fun loggedNames(item: EvidenceItem): Set<String> =
        item.operations.mapNotNull { it.output?.substringBefore(" · ") }.toSet()

    /** Rendered PNGs written by previous exports, newest first. */
    fun derivatives(item: EvidenceItem): List<File> {
        val logged = loggedNames(item)
        return (File(root, item.id).listFiles() ?: emptyArray())
            .filter {
                it.isFile &&
                    it.name in logged &&
                    it.name.startsWith("derived-") &&
                    it.extension.equals("png", true)
            }
            .sortedByDescending { it.lastModified() }
    }

    /** PDF reports previously generated for this exhibit, newest first. */
    fun reports(item: EvidenceItem): List<File> {
        val base = item.name.substringBeforeLast('.').take(20)
        val prefix = "report-$base-${item.id.take(8)}-"
        val logged = loggedNames(item)
        val directory = File(context.filesDir, "reports")
        return (directory.listFiles() ?: emptyArray())
            .filter {
                it.isFile &&
                    it.name in logged &&
                    it.extension.equals("pdf", true) &&
                    it.name.startsWith(prefix)
            }
            .sortedByDescending { it.lastModified() }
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
        var frameRate: Double? = null

        if (kind == "image") {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.absolutePath, bounds)
            width = bounds.outWidth.takeIf { it > 0 }
            height = bounds.outHeight.takeIf { it > 0 }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(target.absolutePath)
                val duration = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                durationMs = duration
                width = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                height = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                val captureRate = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toDoubleOrNull()
                val frameCount = if (android.os.Build.VERSION.SDK_INT >= 28) {
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                        ?.toLongOrNull()
                } else {
                    null
                }
                frameRate = captureRate?.takeIf { it.isFinite() && it > 0.0 && it < 1000.0 }
                    ?: if (frameCount != null && duration != null && duration > 0) {
                        frameCount * 1000.0 / duration
                    } else {
                        null
                    }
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
        if (frameRate != null) details += "Frame rate" to String.format(Locale.US, "%.3f fps", frameRate)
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
            ),
            frameRate = frameRate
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

    /**
     * Writes an adjusted copy next to the original and records what produced it. The PNG is encoded
     * into a temp file, hashed, then renamed, so a crash or full disk never leaves a partial file
     * that the output list would offer to share.
     */
    fun exportDerivative(
        item: EvidenceItem,
        bitmap: Bitmap,
        tool: String,
        detail: String
    ): ExportResult {
        val dir = File(root, item.id).apply { mkdirs() }
        var stamp = System.currentTimeMillis()
        var file = File(dir, "derived-$stamp.png")
        while (file.exists()) {
            stamp += 1
            file = File(dir, "derived-$stamp.png")
        }
        val temp = File(dir, "${file.name}.tmp")
        try {
            FileOutputStream(temp).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    error("The rendered image could not be encoded.")
                }
                out.flush()
                out.fd.sync()
            }
            val hash = sha256(temp)
            moveAtomically(temp, file)
            val updated = addOperation(item, tool, detail, "${file.name} · SHA-256 $hash")
            return ExportResult(updated, file, hash)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    // ---------- filter chain ----------

    /**
     * Reads the chain saved with an exhibit. Chains are written atomically, so a chain that cannot
     * be parsed is copied aside before an empty chain is returned: the unreadable state is kept
     * for inspection rather than silently discarded.
     */
    fun loadChain(item: EvidenceItem): List<FilterInstance> {
        val file = File(File(root, item.id), CHAIN_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val json = JSONObject(file.readText())
            val entries = json.optJSONArray("filters") ?: JSONArray()
            buildList {
                for (index in 0 until entries.length()) {
                    val entry = entries.optJSONObject(index) ?: continue
                    val type = FilterType.fromName(entry.optString("type")) ?: continue
                    val params = type.defaults().toMutableMap()
                    val saved = entry.optJSONObject("params") ?: JSONObject()
                    type.params.forEach { param ->
                        if (saved.has(param.key)) {
                            params[param.key] = param.clamp(
                                saved.optDouble(param.key, param.default.toDouble()).toFloat()
                            )
                        }
                    }
                    add(
                        FilterInstance(
                            id = entry.optString("id").ifBlank { UUID.randomUUID().toString() },
                            type = type,
                            enabled = entry.optBoolean("enabled", true),
                            params = params
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            runCatching {
                file.copyTo(
                    File(file.parentFile, "chain-unreadable-${System.currentTimeMillis()}.json"),
                    overwrite = true
                )
            }
            emptyList()
        }
    }

    /** Persists the chain with the exhibit. The original bytes are untouched. */
    fun saveChain(item: EvidenceItem, chain: List<FilterInstance>) {
        val dir = File(root, item.id).apply { mkdirs() }
        val filters = JSONArray()
        chain.forEach { filter ->
            val params = JSONObject()
            filter.params.forEach { (key, value) -> params.put(key, value.toDouble()) }
            filters.put(
                JSONObject()
                    .put("id", filter.id)
                    .put("type", filter.type.name)
                    .put("enabled", filter.enabled)
                    .put("params", params)
            )
        }
        val json = JSONObject()
            .put("version", 1)
            .put("savedAt", System.currentTimeMillis())
            .put("filters", filters)

        writeAtomically(File(dir, CHAIN_FILE), json.toString(2))
    }

    /**
     * Reads the annotations saved with an exhibit. Annotations are overlays and never affect the
     * chain or the stored pixels. An unreadable file is copied aside for inspection.
     */
    fun loadAnnotations(item: EvidenceItem): List<Annotation> {
        val file = File(File(root, item.id), ANNOTATIONS_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val json = JSONObject(file.readText())
            val entries = json.optJSONArray("annotations") ?: JSONArray()
            buildList {
                for (index in 0 until entries.length()) {
                    val entry = entries.optJSONObject(index) ?: continue
                    val kind = AnnotationKind.fromName(entry.optString("kind")) ?: continue
                    add(
                        Annotation(
                            id = entry.optString("id").ifBlank { UUID.randomUUID().toString() },
                            kind = kind,
                            startX = entry.optDouble("startX", 0.0).toFloat().coerceIn(0f, 1f),
                            startY = entry.optDouble("startY", 0.0).toFloat().coerceIn(0f, 1f),
                            endX = entry.optDouble("endX", 0.0).toFloat().coerceIn(0f, 1f),
                            endY = entry.optDouble("endY", 0.0).toFloat().coerceIn(0f, 1f),
                            text = entry.optString("text"),
                            frameMs = if (entry.isNull("frameMs")) null else entry.optLong("frameMs")
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            runCatching {
                file.copyTo(
                    File(file.parentFile, "annotations-unreadable-${System.currentTimeMillis()}.json"),
                    overwrite = true
                )
            }
            emptyList()
        }
    }

    /** Persists overlay annotations atomically. Coordinates are normalized to the image. */
    fun saveAnnotations(item: EvidenceItem, annotations: List<Annotation>) {
        val dir = File(root, item.id).apply { mkdirs() }
        val entries = JSONArray()
        annotations.forEach { annotation ->
            entries.put(
                JSONObject()
                    .put("id", annotation.id)
                    .put("kind", annotation.kind.name)
                    .put("startX", annotation.startX.toDouble())
                    .put("startY", annotation.startY.toDouble())
                    .put("endX", annotation.endX.toDouble())
                    .put("endY", annotation.endY.toDouble())
                    .put("text", annotation.text)
                    .put("frameMs", annotation.frameMs ?: JSONObject.NULL)
            )
        }
        val json = JSONObject()
            .put("version", 1)
            .put("savedAt", System.currentTimeMillis())
            .put("annotations", entries)
        writeAtomically(File(dir, ANNOTATIONS_FILE), json.toString(2))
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
                operations = operations,
                frameRate = if (json.isNull("frameRate")) {
                    null
                } else {
                    json.optDouble("frameRate").takeIf { it.isFinite() }
                }
            )
        }.getOrNull()
    }

    /** Writes small state files through a temp file so a crash cannot truncate the audit data. */
    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        // A unique temp per writer: autosave, export, report and back handling can overlap, and a
        // shared chain.json.tmp lets one writer truncate another before the atomic move.
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            temp.writeText(text)
            moveAtomically(temp, target)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Throwable) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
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
            .put("frameRate", item.frameRate ?: JSONObject.NULL)
        val dir = File(root, item.id).apply { mkdirs() }
        writeAtomically(File(dir, "meta.json"), json.toString(2))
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
        private const val CHAIN_FILE = "chain.json"
        private const val ANNOTATIONS_FILE = "annotations.json"

        @Suppress("DEPRECATION")
        fun appVersion(context: Context): String =
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull().orEmpty()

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
