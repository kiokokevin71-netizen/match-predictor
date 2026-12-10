package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrImageResult(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val rawText: String,
    val overallConfidence: Double,
    val candidates: List<ParsedFixtureCandidate>
)

data class StagedScreenshot(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String = "READY", // READY, PROCESSING, DONE, ERROR
    val extractedCount: Int = 0,
    val confidence: Double? = null,
    val errorMessage: String? = null
)

class MlKitOcrService(private val context: Context) {

    companion object {
        const val MAX_UPLOAD_BYTES = 20L * 1024L * 1024L // 20 MB guard
        private val ALLOWED_MIME_TYPES = setOf("image/png", "image/jpeg", "image/jpg", "image/webp")
    }

    fun inspectUri(uri: Uri): StagedScreenshot {
        val mime = context.contentResolver.getType(uri)?.lowercase() ?: "image/jpeg"
        val (name, size) = queryMeta(uri)
        return StagedScreenshot(
            uri = uri,
            displayName = name,
            mimeType = mime,
            sizeBytes = size,
            status = if (mime in ALLOWED_MIME_TYPES && size <= MAX_UPLOAD_BYTES) "READY" else "ERROR",
            errorMessage = when {
                mime !in ALLOWED_MIME_TYPES -> "Unsupported format: $mime"
                size > MAX_UPLOAD_BYTES -> "Exceeds 20 MB limit"
                else -> null
            }
        )
    }

    suspend fun processScreenshotsBatch(
        uris: List<Uri>,
        maxConcurrency: Int = 3,
        onItemProgress: (Uri, String, OcrImageResult?, String?) -> Unit = { _, _, _, _ -> }
    ): List<Result<OcrImageResult>> = coroutineScope {
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 4))
        uris.map { uri ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    onItemProgress(uri, "PROCESSING", null, null)
                    val res = processScreenshot(uri)
                    res.onSuccess { ocr ->
                        onItemProgress(uri, "DONE", ocr, null)
                    }.onFailure { err ->
                        onItemProgress(uri, "ERROR", null, err.message)
                    }
                    res
                }
            }
        }.awaitAll()
    }

    suspend fun processScreenshot(uri: Uri): Result<OcrImageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase() ?: "image/jpeg"
            require(mimeType in ALLOWED_MIME_TYPES) {
                "Unsupported image format ($mimeType). Upload PNG, JPEG, or WEBP."
            }

            val (displayName, sizeBytes) = queryMeta(uri)
            require(sizeBytes <= MAX_UPLOAD_BYTES) {
                "Image exceeds 20 MB limit (${sizeBytes / (1024 * 1024)} MB)."
            }

            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read image stream.")
            require(bytes.size <= MAX_UPLOAD_BYTES) { "Image exceeds 20 MB limit." }

            val hash = ScreenshotOcrParser.sha256Hex(bytes)

            // Upscale low-width screenshots so small bookmaker decimal odds remain legible for ML Kit
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val inputImage = if (rawBitmap != null) {
                val processedBitmap = upscaleIfNeeded(rawBitmap)
                InputImage.fromBitmap(processedBitmap, 0)
            } else {
                InputImage.fromFilePath(context, uri)
            }

            val visionText = recognizeText(inputImage)

            val elements = mutableListOf<OcrLineElement>()
            val confidences = mutableListOf<Double>()

            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val box = line.boundingBox
                    val lineConf = line.confidence.toDouble().takeIf { it > 0.0 && it <= 1.0 }
                    if (lineConf != null) confidences.add(lineConf)
                    elements.add(
                        OcrLineElement(
                            text = line.text,
                            centerY = box?.exactCenterY() ?: 0f,
                            leftX = (box?.left ?: 0).toFloat(),
                            height = (box?.height() ?: 24).toFloat(),
                            confidence = lineConf
                        )
                    )
                }
            }

            val groupedRows = ScreenshotOcrParser.groupSpatialLines(elements)
            val structuredText = if (groupedRows.isNotEmpty()) {
                groupedRows.joinToString("\n")
            } else {
                visionText.text
            }

            val overallConf = if (confidences.isNotEmpty()) {
                confidences.average().coerceIn(0.25, 0.99)
            } else if (structuredText.isNotBlank()) {
                0.82
            } else {
                0.20
            }

            val parsedCandidates = ScreenshotOcrParser.parseRawText(structuredText, overallConf)

            OcrImageResult(
                uriString = uri.toString(),
                displayName = displayName,
                mimeType = mimeType,
                fileSizeBytes = bytes.size.toLong(),
                sha256Hash = hash,
                rawText = structuredText,
                overallConfidence = overallConf,
                candidates = parsedCandidates
            )
        }
    }

    private fun upscaleIfNeeded(bitmap: Bitmap): Bitmap {
        val targetMinWidth = 1280
        return if (bitmap.width in 1 until targetMinWidth) {
            val scale = (targetMinWidth.toFloat() / bitmap.width.toFloat()).coerceAtMost(2.5f)
            val w = (bitmap.width * scale).toInt()
            val h = (bitmap.height * scale).toInt()
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
    }

    private suspend fun recognizeText(image: InputImage): Text = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                recognizer.close()
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener { e ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(e)
            }
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = "screenshot_${System.currentTimeMillis()}.png"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }
}
