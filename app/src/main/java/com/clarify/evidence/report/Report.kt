package com.clarify.evidence.report

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import java.io.File
import java.io.FileOutputStream

/**
 * Builds a PDF that states what the file is, how it was imported, whether the stored copy still
 * matches its recorded hash, and every processing step performed on it.
 */
object Report {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT = 42f
    private const val BOTTOM = 60f
    private const val CHARS_PER_LINE = 92

    fun write(context: Context, item: EvidenceItem, originalIntact: Boolean?): File {
        val directory = File(context.filesDir, "reports").apply { mkdirs() }
        val target = File(
            directory,
            "report-${item.name.substringBeforeLast('.').take(24)}-${System.currentTimeMillis()}.pdf"
        )

        val document = PdfDocument()
        val body = Paint().apply {
            color = Color.BLACK
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            isAntiAlias = true
        }
        val heading = Paint(body).apply { textSize = 16f; isFakeBoldText = true }
        val section = Paint(body).apply { textSize = 10.5f; isFakeBoldText = true }

        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = page.canvas
        var y = 52f

        fun newPage() {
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

        line("EVIDENCE PROCESSING REPORT", heading, 26f)
        wrapped("Generated ${EvidenceStore.formatTimestamp(System.currentTimeMillis())} on " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}.")
        spacer()

        line("1. EXHIBIT", section)
        line("File name        : ${item.name}")
        line("Stored as        : original")
        line("Media type       : ${item.kind}")
        if (item.width != null && item.height != null) line("Dimensions       : ${item.width} x ${item.height}")
        item.durationMs?.let { line("Duration         : ${EvidenceStore.formatDuration(it)}") }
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

        line("4. PROCESSING LOG", section)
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

        line("5. METHOD NOTE", section)
        wrapped(
            "The original file was copied once at import and has not been modified. All adjustments are " +
                "non-destructive: they are applied on screen and, when exported, written to a new file that " +
                "is listed above with its own hash. Brightness, contrast and saturation are linear pixel " +
                "operations applied uniformly to the whole frame; no content is added, removed or generated. " +
                "This report records what the tool did; it is not a statement of examination-grade validation. " +
                "Validation records for this build should be produced by the laboratory using it."
        )
        spacer(14f)
        line("Page $pageNumber", body)

        document.finishPage(page)
        FileOutputStream(target).use { document.writeTo(it) }
        document.close()
        return target
    }
}
