package com.example.familyprotect.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface OcrOutcome {
    data class Success(val text: String, val preview: Bitmap?) : OcrOutcome
    data class Empty(val preview: Bitmap?) : OcrOutcome
    data class Failure(val reason: String, val preview: Bitmap?) : OcrOutcome
}

/**
 * Decodes an image URI downscaled to [maxSide] px so thumbnails stay memory-safe on older devices.
 */
suspend fun decodePreviewBitmap(ctx: Context, uri: Uri, maxSide: Int = 1280): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val rawMax = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (rawMax / sample > maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

/**
 * Runs on-device ML Kit text recognition on a selected or shared screenshot URI.
 */
suspend fun recognizeTextFromUri(ctx: Context, uri: Uri, vi: Boolean): OcrOutcome {
    val preview = decodePreviewBitmap(ctx, uri)
    if (preview == null) {
        return OcrOutcome.Failure(
            reason = if (vi) "Không mở được ảnh đã chọn. Hãy thử lại hoặc chọn ảnh khác." else "Could not open the selected image.",
            preview = null,
        )
    }
    return runCatching {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(ctx, uri) }
        val recognized = recognizeTextOnBitmap(image)
        val cleaned = cleanOcrText(recognized)
        if (cleaned.isEmpty()) {
            OcrOutcome.Empty(preview)
        } else {
            OcrOutcome.Success(cleaned, preview)
        }
    }.getOrElse {
        OcrOutcome.Failure(
            reason = if (vi) "Không nhận diện được chữ từ ảnh này. Bạn có thể tự nhập hoặc chọn ảnh rõ hơn."
            else "Could not recognize text from this image. Try a clearer screenshot or enter text manually.",
            preview = preview,
        )
    }
}

private val STATUS_CLUTTER_LINE = Regex("""^(\d{1,2}:\d{2}(\s?(AM|PM))?|LTE|4G|5G|VoLTE|Wi-Fi|\d{1,3}%|[|•·]+)$""", RegexOption.IGNORE_CASE)
private val URL_PREFIX_LINE = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)

/**
 * Post-processes raw ML Kit OCR output: removes Android status bar clutter (clock, battery, 4G/5G),
 * rejoins wrapped URLs split across lines, and normalizes whitespace.
 */
internal fun cleanOcrText(raw: String): String {
    val lines = raw.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !STATUS_CLUTTER_LINE.matches(it) }
    if (lines.isEmpty()) return ""

    val joined = mutableListOf<String>()
    for (line in lines) {
        val prev = joined.lastOrNull()
        val prevLooksIncompleteUrl = prev != null && URL_PREFIX_LINE.matches(prev) &&
            (prev.endsWith('/') || prev.endsWith('-') || prev.endsWith('?') || prev.endsWith('=') || prev.endsWith('.'))
        val lineLooksUrlContinuation = !line.contains(' ') &&
            (line.startsWith('/') || line.endsWith(".apk", ignoreCase = true) || Regex("""^[a-z0-9\-_./?=&%]+$""").matches(line))
        if (prevLooksIncompleteUrl && lineLooksUrlContinuation) {
            joined[joined.lastIndex] = prev + line
        } else {
            joined += line
        }
    }
    return joined.joinToString("\n").trim()
}

private suspend fun recognizeTextOnBitmap(image: InputImage): String =
    suspendCancellableCoroutine { cont ->
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        cont.invokeOnCancellation { client.close() }
        client.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text ?: "")
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
            .addOnCompleteListener {
                client.close()
            }
    }

/**
 * Generates a realistic sample screenshot Bitmap + extracted text for demo/emulator testing
 * when the device gallery does not yet contain real screenshots.
 */
fun createSampleScamScreenshot(vi: Boolean): Pair<Bitmap, String> {
    val w = 720
    val h = 440
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.parseColor("#ECE9E2"))

    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }
    canvas.drawRoundRect(RectF(28f, 36f, w - 28f, h - 36f), 28f, 28f, cardPaint)

    val senderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#193F36")
        textSize = 28f
        isFakeBoldText = true
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#202924")
        textSize = 27f
    }
    val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#B32D27")
        textSize = 26f
        isFakeBoldText = true
    }

    val lines = if (vi) {
        listOf(
            "Tin nhắn từ +84 899 123 456",
            "VCB thông báo: Tài khoản của bạn tạm khóa",
            "do phát hiện giao dịch bất thường. Vui lòng",
            "xác thực ngay trong 30 phút tại đường dẫn:",
            "vcb-xacthuc-24h.xyz",
        )
    } else {
        listOf(
            "SMS from +84 899 123 456",
            "Bank alert: Your account is temporarily locked",
            "due to unusual activity. Please verify your",
            "identity within 30 minutes at this link:",
            "vcb-xacthuc-24h.xyz",
        )
    }

    canvas.drawText(lines[0], 56f, 102f, senderPaint)
    canvas.drawText(lines[1], 56f, 168f, bodyPaint)
    canvas.drawText(lines[2], 56f, 212f, bodyPaint)
    canvas.drawText(lines[3], 56f, 256f, bodyPaint)
    canvas.drawText(lines[4], 56f, 316f, linkPaint)

    val text = if (vi) {
        "VCB thông báo: Tài khoản của bạn tạm khóa do phát hiện giao dịch bất thường. Vui lòng xác thực ngay trong 30 phút tại vcb-xacthuc-24h.xyz"
    } else {
        "Bank alert: Your account is temporarily locked due to unusual activity. Please verify within 30 minutes at vcb-xacthuc-24h.xyz"
    }
    return bmp to text
}
