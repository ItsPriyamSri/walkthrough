package app.walkthrough.pdf

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import app.walkthrough.data.BitmapUtil
import java.io.File

data class PdfItem(
    val photoFiles: List<File>,
    val description: String,
)

data class PdfRoomSection(
    val roomName: String,
    val paragraph: String,
    val items: List<PdfItem>,
)

data class PdfInput(
    val matterName: String,
    val purpose: String,
    val clientName: String?,   // optional, local-only source
    val clientAddress: String?, // optional, local-only source
    val dateLabel: String,
    val rooms: List<PdfRoomSection>,
    val missingFacts: List<String>,
)

/**
 * Builds the workfile PDF on-device with android.graphics.pdf.PdfDocument.
 * Header: matter, purpose, date, optional client (from local store).
 * Photos are embedded from local files only. No values anywhere.
 */
object PdfBuilder {

    private const val PAGE_W = 612  // US Letter, points
    private const val PAGE_H = 792
    private const val MARGIN = 48f

    fun build(input: PdfInput, outFile: File) {
        val doc = PdfDocument()
        var pageNum = 0
        var page = startPage(doc, ++pageNum)
        var canvas = page.canvas
        var y = MARGIN + 8f

        val h1 = Paint().apply { isAntiAlias = true; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 20f; color = 0xFF15171A.toInt() }
        val h2 = Paint().apply { isAntiAlias = true; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 13f; color = 0xFF15171A.toInt() }
        val body = Paint().apply { isAntiAlias = true; textSize = 10.5f; color = 0xFF15171A.toInt() }

        fun footer(p: PdfDocument.Page, pageNumber: Int) {
            val f = Paint().apply { isAntiAlias = true; textSize = 8f; color = 0xFF5B6166.toInt() }
            p.canvas.drawText(
                "Descriptions only. No values stated.   •   Page $pageNumber",
                MARGIN, PAGE_H - 20f, f,
            )
        }

        fun newPageIfNeeded(needed: Float) {
            if (y + needed > PAGE_H - MARGIN - 24f) {
                footer(page, pageNum)
                doc.finishPage(page)
                page = startPage(doc, ++pageNum)
                canvas = page.canvas
                y = MARGIN + 8f
            }
        }

        // --- header ---
        canvas.drawText("Walkthrough — Appraisal Workfile", MARGIN, y, h2); y += 22f
        canvas.drawText(input.matterName, MARGIN, y, h1); y += 18f
        canvas.drawText("Purpose: ${input.purpose}   •   Date: ${input.dateLabel}", MARGIN, y, body); y += 14f
        if (!input.clientName.isNullOrBlank()) {
            canvas.drawText("Client: ${input.clientName}", MARGIN, y, body); y += 14f
        }
        if (!input.clientAddress.isNullOrBlank()) {
            for (line in wrap(input.clientAddress, body, PAGE_W - 2 * MARGIN)) {
                canvas.drawText(line, MARGIN, y, body); y += 14f
            }
        }
        y += 8f
        canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, Paint().apply { color = 0xFFC6C9C2.toInt(); strokeWidth = 1f })
        y += 18f

        // --- rooms ---
        for (room in input.rooms) {
            newPageIfNeeded(80f)
            canvas.drawText(room.roomName, MARGIN, y, h2); y += 16f
            if (room.paragraph.isNotBlank()) {
                for (line in wrap(room.paragraph, body, PAGE_W - 2 * MARGIN)) {
                    newPageIfNeeded(16f)
                    canvas.drawText(line, MARGIN, y, body); y += 14f
                }
                y += 8f
            }
            for (item in room.items) {
                newPageIfNeeded(200f)
                // photo row: primary large enough to read, details beside it
                var x = MARGIN
                var thumbBottom = y
                for (file in item.photoFiles.take(3)) {
                    val bmp = BitmapUtil.loadThumbnail(file, 900) ?: continue
                    val size = if (x == MARGIN) 168f else 96f
                    val scale = minOf(size / bmp.width, size / bmp.height)
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    canvas.drawBitmap(bmp, null, android.graphics.RectF(x, y, x + w, y + h), null)
                    thumbBottom = maxOf(thumbBottom, y + h)
                    x += w + 12f
                }
                y = thumbBottom + 4f
                for (line in wrap(item.description, body, PAGE_W - 2 * MARGIN)) {
                    newPageIfNeeded(16f)
                    canvas.drawText(line, MARGIN, y, body); y += 14f
                }
                y += 12f
            }
            y += 4f
        }

        // --- missing facts appendix ---
        newPageIfNeeded(120f)
        y += 4f
        canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, Paint().apply { color = 0xFFC6C9C2.toInt(); strokeWidth = 1f })
        y += 18f
        canvas.drawText("Facts still missing", MARGIN, y, h2); y += 16f
        if (input.missingFacts.isEmpty()) {
            canvas.drawText("None recorded.", MARGIN, y, body); y += 14f
        } else {
            for (fact in input.missingFacts) {
                for (line in wrap("• $fact", body, PAGE_W - 2 * MARGIN)) {
                    newPageIfNeeded(16f)
                    canvas.drawText(line, MARGIN, y, body); y += 14f
                }
            }
        }

        // --- footer on the final page ---
        footer(page, pageNum)
        doc.finishPage(page)

        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun startPage(doc: PdfDocument, number: Int): PdfDocument.Page {
        val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, number).create()
        return doc.startPage(info)
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "${current} $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current.clear(); current.append(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current.clear(); current.append(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
