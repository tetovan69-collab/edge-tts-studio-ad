package com.example.engine

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

enum class SupportedDocumentType {
    TXT,
    PDF,
    DOCX
}

/**
 * Extracts and cleans bilingual (Arabic & English) text from TXT, PDF, and DOCX files.
 * - TXT: UTF-8 BufferedReader via ContentResolver.
 * - PDF: Tom-Roush pdfbox-android (PDFBoxResourceLoader + PDFTextStripper).
 * - DOCX: Lightweight ZipInputStream + SAX parser reading word/document.xml (<w:t>, <w:p>, <w:br>, <w:tab>).
 */
object DocumentTextExtractor {

    const val MIME_TXT = "text/plain"
    const val MIME_PDF = "application/pdf"
    const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    val ACCEPTED_MIME_TYPES = arrayOf(MIME_TXT, MIME_PDF, MIME_DOCX)

    private val pdfBoxInitialized = AtomicBoolean(false)

    fun ensurePdfBoxInitialized(context: Context) {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    fun detectDocumentType(mimeType: String?, fileName: String?): SupportedDocumentType? {
        val mime = mimeType?.lowercase(Locale.US)?.trim().orEmpty()
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US)?.trim().orEmpty()

        return when {
            mime == MIME_TXT || mime.startsWith("text/") || ext == "txt" -> SupportedDocumentType.TXT
            mime == MIME_PDF || ext == "pdf" -> SupportedDocumentType.PDF
            mime == MIME_DOCX || ext == "docx" -> SupportedDocumentType.DOCX
            else -> null
        }
    }

    fun extractFromUri(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null
    ): String {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)
        val docType = detectDocumentType(mimeType, displayNameHint ?: uri.lastPathSegment)
            ?: throw IllegalArgumentException("نوع الملف غير مدعوم. يُسمح فقط بملفات TXT و PDF و DOCX.")

        val rawText = resolver.openInputStream(uri)?.use { stream ->
            when (docType) {
                SupportedDocumentType.TXT -> extractTxt(stream)
                SupportedDocumentType.PDF -> extractPdf(context, stream)
                SupportedDocumentType.DOCX -> extractDocx(stream)
            }
        } ?: throw IllegalStateException("تعذر فتح الملف المحدد للقراءة.")

        val cleaned = cleanExtractedText(rawText)
        if (cleaned.isBlank()) {
            val hint = if (docType == SupportedDocumentType.PDF) {
                "لم يتم العثور على نص قابل للاستخراج داخل ملف الـ PDF (قد يكون الملف ممسوحاً ضوئياً كصور)."
            } else {
                "الملف المختار فارغ أو لا يحتوي على نص."
            }
            throw IllegalStateException(hint)
        }
        return cleaned
    }

    fun extractTxt(inputStream: InputStream): String {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
        val text = reader.readText()
        return text.removePrefix("\uFEFF")
    }

    fun extractPdf(context: Context, inputStream: InputStream): String {
        ensurePdfBoxInitialized(context)
        return PDDocument.load(inputStream).use { document ->
            if (document.isEncrypted) {
                throw IllegalStateException("ملف الـ PDF محمي بكلمة مرور ولا يمكن استخراج نصه.")
            }
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }
            stripper.getText(document)
        }
    }

    fun extractDocx(inputStream: InputStream): String {
        var documentXmlBytes: ByteArray? = null
        ZipInputStream(BufferedInputStream(inputStream)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace('\\', '/')
                if (!entry.isDirectory && entryName.equals("word/document.xml", ignoreCase = true)) {
                    documentXmlBytes = zip.readBytes()
                    break
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val xmlBytes = documentXmlBytes
            ?: throw IllegalArgumentException("تعذر العثور على محتوى word/document.xml داخل ملف DOCX.")
        return parseWordDocumentXml(xmlBytes)
    }

    internal fun parseWordDocumentXml(xmlBytes: ByteArray): String {
        val sb = StringBuilder()
        var insideTextElement = false
        var insideDeletedText = false

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val parser = factory.newSAXParser()

        val handler = object : DefaultHandler() {
            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?
            ) {
                val tag = (localName?.takeIf { it.isNotBlank() } ?: qName.orEmpty()).substringAfter(':')
                when (tag) {
                    "delText" -> insideDeletedText = true
                    "t" -> if (!insideDeletedText) insideTextElement = true
                    "tab" -> sb.append(' ')
                    "br", "cr" -> sb.append('\n')
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (insideTextElement && !insideDeletedText && length > 0) {
                    sb.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotBlank() } ?: qName.orEmpty()).substringAfter(':')
                when (tag) {
                    "delText" -> insideDeletedText = false
                    "t" -> insideTextElement = false
                    "tc" -> {
                        if (sb.isNotEmpty() && !sb.last().isWhitespace()) {
                            sb.append(' ')
                        }
                    }
                    "p", "tr" -> {
                        if (sb.isNotEmpty() && sb.last() != '\n') {
                            sb.append('\n')
                        }
                    }
                }
            }
        }

        parser.parse(InputSource(ByteArrayInputStream(xmlBytes)), handler)
        return sb.toString()
    }

    fun cleanExtractedText(rawText: String): String {
        if (rawText.isBlank()) return ""

        // Normalize Windows/Mac line endings and Arabic Presentation Forms from PDFs
        val unicodeNormalized = Normalizer.normalize(
            rawText.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF"),
            Normalizer.Form.NFKC
        )

        val cleanedLines = unicodeNormalized
            .split('\n')
            .map { line ->
                line.replace('\u00A0', ' ')
                    .replace(Regex("""[ \t\u200B]+"""), " ")
                    .trim()
            }

        val result = StringBuilder()
        var previousWasBlank = false
        var hasContent = false
        for (line in cleanedLines) {
            if (line.isEmpty()) {
                if (hasContent) {
                    previousWasBlank = true
                }
            } else {
                if (hasContent) {
                    result.append(if (previousWasBlank) "\n\n" else "\n")
                }
                result.append(line)
                hasContent = true
                previousWasBlank = false
            }
        }
        return result.toString()
    }
}
