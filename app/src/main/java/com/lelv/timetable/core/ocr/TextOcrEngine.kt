package com.lelv.timetable.core.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

data class OcrSnapshot(
    val fullText: String,
    val lines: List<OcrLine>,
    val width: Int,
    val height: Int,
) {
    val isEmpty: Boolean get() = fullText.isBlank()
}

/**
 * 中文 OCR（ML Kit bundled model）：全部在本机运行，不把图片上传给大模型。
 * 识别结果带分块坐标，便于模型用坐标点按；坐标基于裁切后的原图偏移。
 */
class TextOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /**
     * v2.00.1：提前把识别器与模型加载热起来。
     * 无障碍服务连上时调用一次，避免第一次支付成功页才冷启 OCR 拖慢弹窗。
     */
    suspend fun warmUp() {
        val bitmap = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.WHITE)
            recognize(bitmap)
        } finally {
            runCatching { bitmap.recycle() }
        }
    }

    suspend fun recognize(bitmap: Bitmap, crop: Rect? = null): OcrSnapshot {
        val safeCrop = crop?.let { rect ->
            Rect(
                rect.left.coerceIn(0, bitmap.width - 1),
                rect.top.coerceIn(0, bitmap.height - 1),
                rect.right.coerceIn(1, bitmap.width),
                rect.bottom.coerceIn(1, bitmap.height),
            )
        }?.takeIf { it.width() >= 8 && it.height() >= 8 }
        val inputBitmap = if (safeCrop != null) Bitmap.createBitmap(bitmap, safeCrop.left, safeCrop.top, safeCrop.width(), safeCrop.height()) else bitmap
        val offsetX = safeCrop?.left ?: 0
        val offsetY = safeCrop?.top ?: 0
        try {
            val image = InputImage.fromBitmap(inputBitmap, 0)
            val result = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { error -> if (cont.isActive) cont.resumeWithException(error) }
                    .addOnCanceledListener { if (cont.isActive) cont.cancel() }
            }
            val lines = result.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val text = line.text.trim()
                    val box = line.boundingBox ?: return@mapNotNull null
                    if (text.isBlank()) null else OcrLine(
                        text = text,
                        left = box.left + offsetX,
                        top = box.top + offsetY,
                        right = box.right + offsetX,
                        bottom = box.bottom + offsetY,
                    )
                }
            }
            val full = result.text.trim().take(6000)
            return OcrSnapshot(
                fullText = full,
                lines = lines.take(120),
                width = bitmap.width,
                height = bitmap.height,
            )
        } finally {
            if (inputBitmap !== bitmap) inputBitmap.recycle()
        }
    }
}
