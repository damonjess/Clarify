package com.clarify.evidence.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import com.clarify.evidence.media.Annotation
import com.clarify.evidence.media.AnnotationKind
import com.clarify.evidence.media.FilterInstance
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.roundToInt

/** A generated report plus the hash of the exact PDF that was written. */
data class ReportOutput(val file: File, val sha256: String)

/**
 * Builds a PDF that states what the file is, how it was imported, whether the stored copy still
 * matches its recorded hash, the saved filter chain, a source/output comparison with annotations,
 * and every processing step performed on it.
 */
object Report {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT = 42f
    private const val BOTTOM = 60f
    private const val CHARS_PER_LINE = 92

    fun write(
        context: Context,
        item: EvidenceItem,
        originalIntact: Boolean?,
        chain: List<FilterInstance>,
        sourcePreview: Bitmap?,
        outputPreview: Bitmap?,
        frameMs: Long? = null,
        annotations: List<Annotation> = emptyList()
    ): ReportOutput {
        val directory = File(context.filesDir, "reports").apply { mkdirs() }
        val base = item.name.substringBeforeLast('.').take(20)
        val reference = item.id.take(8)
        fun reportName(stamp: Long) = "report-$base-$reference-$stamp.pdf"
        var stamp = System.currentTimeMillis()
        var target = File(directory, reportName(stamp))
        while (target.exists()) {
            stamp += 1
            target = File(directory, reportName(stamp))
        }
        val temp = File(directory, "${target.name}.tmp")

        val document = PdfDocument()
        val body = Paint().apply {
            color = Color.BLACK
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            isAntiAlias = true
        }
        val heading = Paint(body).apply { textSize = 16f; isFakeBoldText = true }
        val section = Paint(body).apply { textSize = 10.5f; isFakeBoldText = true }
        val footerPaint = Paint(body).apply {
            textSize = 7.5f
            color = Color.GRAY
        }
        val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val framePaint = Paint(body).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = Color.LTGRAY
        }
        val annotationInk = Paint().apply {
            color = Color.rgb(210, 150, 20)
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            isAntiAlias = true
            strokeCap = Paint.Cap.ROUND
        }
        val annotationText = Paint(body).apply {
            color = Color.rgb(235, 175, 35)
            textSize = 8.5f
            isFakeBoldText = true
            typeface = Typeface.DEFAULT_BOLD
        }
        val annotationChip = Paint().apply {
            color = Color.argb(205, 0, 0, 0)
        }

        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = page.canvas
        var y = 52f

        fun stampFooter() {
            canvas.drawText(
                "Clarify · evidence processing report · ${item.id}",
                LEFT,
                PAGE_HEIGHT - 28f,
                footerPaint
            )
            canvas.drawText(
                "Page $pageNumber",
                PAGE_WIDTH - LEFT - 42f,
                PAGE_HEIGHT - 28f,
                footerPaint
            )
        }

        fun newPage() {
            stampFooter()
            document.finishPage(page)
            pageNumber += 1
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            canvas = page.canvas
            y = 52f
        }

        fun line(text: String, paint: Paint = body, gap: Float = paint.textSize + 5.5f) {
            if (y > PAGE_HEIGHT - BOTTOM) newPage()
            canvas.drawText(text, LEFT, y, paint)
            y += gap
        }

        fun wrapped(text: String, paint: Paint = body) {
            text.split("\n").forEach { paragraph ->
                var rest = paragraph
                while (rest.length > CHARS_PER_LINE) {
                    var cut = rest.lastIndexOf(' ', CHARS_PER_LINE)
                    if (cut <= 0) cut = CHARS_PER_LINE
                    line(rest.substring(0, cut), paint)
                    rest = rest.substring(cut).trimStart()
                }
                line(rest, paint)
            }
        }

        fun spacer(height: Float = 10f) {
            y += height
        }

        fun drawReportLabel(text: String, anchorX: Float, anchorY: Float, image: RectF) {
            val width = annotationText.measureText(text)
            val x = anchorX.coerceIn(image.left, (image.right - width).coerceAtLeast(image.left))
            val y = anchorY.coerceIn(
                image.top + annotationText.textSize,
                image.bottom.coerceAtLeast(image.top + annotationText.textSize)
            )
            canvas.drawRect(
                x - 2f,
                y - annotationText.textSize - 2f,
                x + width + 2f,
                y + 2f,
                annotationChip
            )
            canvas.drawText(text, x, y, annotationText)
        }

        fun drawReportAnnotations(image: RectF, bitmap: Bitmap) {
            annotations
                .filter {
                    it.frameMs == null ||
                        (frameMs != null && it.isOnFrame(frameMs, item.frameRate))
                }
                .forEach { annotation ->
                val startX = image.left + annotation.startX.coerceIn(0f, 1f) * image.width()
                val startY = image.top + annotation.startY.coerceIn(0f, 1f) * image.height()
                val endX = image.left + annotation.endX.coerceIn(0f, 1f) * image.width()
                val endY = image.top + annotation.endY.coerceIn(0f, 1f) * image.height()
                when (annotation.kind) {
                    AnnotationKind.ARROW -> {
                        canvas.drawLine(startX, startY, endX, endY, annotationInk)
                        val angle = kotlin.math.atan2(
                            (endY - startY).toDouble(),
                            (endX - startX).toDouble()
                        )
                        val head = 8f
                        val leftX = endX - head * kotlin.math.cos(angle - 0.45).toFloat()
                        val leftY = endY - head * kotlin.math.sin(angle - 0.45).toFloat()
                        val rightX = endX - head * kotlin.math.cos(angle + 0.45).toFloat()
                        val rightY = endY - head * kotlin.math.sin(angle + 0.45).toFloat()
                        canvas.drawLine(endX, endY, leftX, leftY, annotationInk)
                        canvas.drawLine(endX, endY, rightX, rightY, annotationInk)
                    }

                    AnnotationKind.BOX -> {
                        canvas.drawRect(
                            RectF(
                                minOf(startX, endX),
                                minOf(startY, endY),
                                maxOf(startX, endX),
                                maxOf(startY, endY)
                            ),
                            annotationInk
                        )
                    }

                    AnnotationKind.MEASURE -> {
                        canvas.drawLine(startX, startY, endX, endY, annotationInk)
                        canvas.drawLine(startX - 4f, startY, startX + 4f, startY, annotationInk)
                        canvas.drawLine(endX - 4f, endY, endX + 4f, endY, annotationInk)
                        val pixels = annotation.lengthPx(bitmap.width, bitmap.height)
                        drawReportLabel(
                            "${pixels.roundToInt()} px",
                            (startX + endX) / 2f,
                            (startY + endY) / 2f - 4f,
                            image
                        )
                    }

                    AnnotationKind.TEXT -> {
                        if (annotation.text.isNotBlank()) {
                            drawReportLabel(annotation.text, startX, startY, image)
                        }
                    }
                }
            }
        }

        fun drawComparison(source: Bitmap, output: Bitmap) {
            val gap = 14f
            val boxWidth = (PAGE_WIDTH - 2 * LEFT - gap) / 2f
            val boxHeight = 240f
            val captionHeight = 22f
            if (y + boxHeight + captionHeight > PAGE_HEIGHT - BOTTOM) {
                newPage()
                line("4. VISUAL COMPARISON (CONTINUED)", section)
                spacer(6f)
            }
            val top = y

            fun draw(bitmap: Bitmap, left: Float): RectF? {
                if (bitmap.width <= 0 || bitmap.height <= 0) return null
                val scale = minOf(boxWidth / bitmap.width, boxHeight / bitmap.height)
                val width = bitmap.width * scale
                val height = bitmap.height * scale
                val destination = RectF(
                    left + (boxWidth - width) / 2f,
                    top,
                    left + (boxWidth + width) / 2f,
                    top + height
                )
                canvas.drawBitmap(bitmap, null, destination, imagePaint)
                canvas.drawRect(destination, framePaint)
                return destination
            }

            val sourceRect = draw(source, LEFT)
            val outputRect = draw(output, LEFT + boxWidth + gap)
            if (outputRect != null && annotations.isNotEmpty()) {
                drawReportAnnotations(outputRect, output)
            }
            val imageBottom = maxOf(
                sourceRect?.bottom ?: top,
                outputRect?.bottom ?: top
            )
            val captionY = imageBottom + 11f
            canvas.drawText("SOURCE · preview", LEFT, captionY, body)
            canvas.drawText("CHAIN OUTPUT · preview", LEFT + boxWidth + gap, captionY, body)
            y = captionY + 18f
        }

        line("EVIDENCE PROCESSING REPORT", heading, 26f)
        wrapped(
            "Generated ${EvidenceStore.formatTimestamp(System.currentTimeMillis())} on " +
                "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, " +
                "Android ${android.os.Build.VERSION.RELEASE}."
        )
        line("Software         : Clarify ${EvidenceStore.appVersion(context)}")
        spacer()

        line("1. EXHIBIT", section)
        line("File name        : ${item.name}")
        line("Stored as        : ${item.details.firstOrNull { it.first == "Stored as" }?.second ?: "original"}")
        line("Media type       : ${item.kind}")
        if (item.width != null && item.height != null) line("Dimensions       : ${item.width} x ${item.height}")
        item.durationMs?.let { line("Duration         : ${EvidenceStore.formatDuration(it)}") }
        item.frameRate?.let { line("Frame rate       : ${"%.3f".format(it)} fps") }
        frameMs?.let { at ->
            val frame = item.frameRate?.let { fps -> (at / 1000.0 * fps).toLong() }
            line(
                "Examined frame   : ${frameTime(at)}" +
                    (if (frame != null) " · frame $frame" else "")
            )
        }
        line("Size in bytes    : ${item.sizeBytes}")
        line("Imported at      : ${EvidenceStore.formatTimestamp(item.ingestedAt)}")
        line("Reference        : ${item.id}")
        spacer()

        line("2. INTEGRITY", section)
        wrapped("SHA-256 recorded at import:")
        wrapped(item.sha256)
        when (originalIntact) {
            true -> wrapped("Verification     : PASS - the stored original still matches the recorded hash.")
            false -> wrapped("Verification     : FAIL - the stored original does NOT match the recorded hash.")
            null -> wrapped("Verification     : not performed in this session.")
        }
        spacer()

        line("3. SOURCE DETAILS", section)
        item.details.forEach { (key, value) -> wrapped("$key: $value") }
        spacer()

        line("4. VISUAL COMPARISON", section)
        wrapped(
            "Preview renders of the source at the examined frame and of the enabled chain. These " +
                "images are scaled working previews, not the exported file; the export's rendered " +
                "dimensions are recorded in the operation log."
        )
        if (sourcePreview != null && outputPreview != null) {
            drawComparison(sourcePreview, outputPreview)
        } else {
            wrapped("Preview images are not available for this exhibit.")
        }
        spacer()

        line("5. ANNOTATIONS", section)
        if (annotations.isEmpty()) {
            wrapped("No overlay annotations recorded.")
        } else {
            wrapped(
                "Overlay annotations are stored normalized to the image. Marks for the examined " +
                    "frame are drawn on the chain output in the comparison above; every mark is " +
                    "listed here with its frame time, and no mark alters any pixels. Measure values " +
                    "are preview pixels, not calibrated world units."
            )
            val width = outputPreview?.width ?: item.width ?: 0
            val height = outputPreview?.height ?: item.height ?: 0
            annotations.forEachIndexed { index, annotation ->
                val frame = annotation.frameMs?.let { " · frame ${frameTime(it)}" } ?: ""
                wrapped("${index + 1}. ${annotation.summary(width, height)}$frame")
            }
        }
        spacer()

        line("6. FILTER CHAIN", section)
        wrapped("Chain 1 is stored with the exhibit and is the processing state at report time.")
        if (chain.isEmpty()) {
            wrapped("No filters have been added. Exporting would write the stored pixels unchanged.")
        } else {
            chain.forEachIndexed { index, filter ->
                wrapped(
                    "${index + 1}. ${if (filter.enabled) "[enabled] " else "[bypassed] "}${filter.describe()}"
                )
            }
            spacer(4f)
            wrapped(
                "Enabled filters are applied in the order listed. Bypassed filters are recorded for " +
                    "the case file but do not contribute to the output."
            )
        }
        spacer()

        line("7. PROCESSING LOG", section)
        if (item.operations.isEmpty()) {
            line("No operations recorded.")
        } else {
            item.operations.forEachIndexed { index, operation ->
                wrapped(
                    "${index + 1}. ${EvidenceStore.formatTimestamp(operation.at)}  [${operation.tool}]"
                )
                wrapped("   ${operation.detail}")
                operation.output?.let { wrapped("   Output: $it") }
            }
        }
        spacer()

        line("8. METHOD NOTE", section)
        wrapped(
            "The original file was copied once at import and has not been modified. Every adjustment is a " +
                "filter in a non-destructive chain: filters are applied on screen, and an export applies the " +
                "enabled filters in chain order to produce a new PNG with its own hash. Brightness/contrast, " +
                "exposure, white balance, saturation, levels, smart adjust, grayscale, invert and posterize are " +
                "fixed per-pixel mappings. Unsharp mask and denoise use a separable box kernel; edge detect uses " +
                "a fixed Sobel operator; rotate/flip only relocates pixels; pixelate averages fixed blocks. " +
                "Spatial radii and block sizes are quoted at a 1440-pixel reference long edge and scale with " +
                "the render size so the preview and the export match. Previews are decoded at up to 1280 " +
                "pixels on the long edge; exports are decoded below a 4096-pixel sampling bound and each " +
                "output's rendered dimensions are recorded in the processing log. Overlay annotations are " +
                "stored separately and drawn on the comparison image; they never alter evidence pixels. " +
                "No content is added, removed or generated. This report records what the tool did; it is not a statement of " +
                "examination-grade validation. Validation records for this build should be produced by the " +
                "laboratory using it."
        )
        spacer(14f)

        stampFooter()
        document.finishPage(page)

        try {
            try {
                FileOutputStream(temp).use { out ->
                    document.writeTo(out)
                    out.flush()
                    out.fd.sync()
                }
            } finally {
                document.close()
            }
        } catch (error: Throwable) {
            if (temp.exists()) temp.delete()
            throw error
        }

        val hash = try {
            sha256(temp)
        } catch (error: Throwable) {
            if (temp.exists()) temp.delete()
            throw error
        }
        try {
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: Throwable) {
            if (temp.exists()) temp.delete()
            throw error
        }
        return ReportOutput(target, hash)
    }

    private fun frameTime(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        val minutes = safe / 60_000
        val seconds = (safe % 60_000) / 1000.0
        return String.format(java.util.Locale.US, "%02d:%06.3f", minutes, seconds)
    }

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
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}
