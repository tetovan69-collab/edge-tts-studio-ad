package com.example.engine

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object ImageOcrExtractor {

    private val multiSpaceRegex = Regex("""[ \t]{2,}""")
    private val blankLinesRegex = Regex("""\n{3,}""")

    suspend fun extractFromUri(context: Context, uri: Uri): String {
        val inputImage = withContext(Dispatchers.IO) {
            try {
                InputImage.fromFilePath(context, uri)
            } catch (e: Exception) {
                throw IllegalStateException(
                    "تعذر فتح الصورة المحددة (${e.message ?: e.javaClass.simpleName})",
                    e
                )
            }
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val visionText = awaitTextRecognition(recognizer, inputImage)
            val cleaned = formatVisionResult(visionText)
            if (cleaned.isBlank()) {
                throw IllegalStateException(
                    "لم يتم العثور على نص مقروء داخل الصورة. يعمل محرك Google ML Kit محلياً بدون إنترنت لدعم النصوص الإنجليزية واللاتينية والمصطلحات الطبية."
                )
            }
            cleaned
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun awaitTextRecognition(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): Text = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) {
                    cont.resume(result)
                }
            }
            .addOnFailureListener { error ->
                if (cont.isActive) {
                    cont.resumeWithException(
                        IllegalStateException(
                            "فشل استخراج النص من الصورة عبر ML Kit: ${error.message ?: error.javaClass.simpleName}",
                            error
                        )
                    )
                }
            }
    }

    internal fun formatVisionResult(visionText: Text): String {
        if (visionText.textBlocks.isEmpty()) {
            return cleanRecognizedText(visionText.text)
        }
        val blockStrings = visionText.textBlocks.mapNotNull { block ->
            val blockLines = block.lines.mapNotNull { line ->
                line.text.trim().takeIf { it.isNotEmpty() }
            }
            if (blockLines.isEmpty()) null else blockLines.joinToString(" ")
        }
        return cleanRecognizedText(blockStrings.joinToString("\n\n"))
    }

    internal fun cleanRecognizedText(raw: String): String {
        if (raw.isBlank()) return ""
        val normalizedNewlines = raw.replace("\r\n", "\n").replace("\r", "\n")
        val cleanedLines = normalizedNewlines.lines().joinToString("\n") { line ->
            multiSpaceRegex.replace(line.trim(), " ")
        }
        return blankLinesRegex.replace(cleanedLines, "\n\n").trim()
    }
}
