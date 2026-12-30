package com.tabassum.assistant

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

data class PhotoEditRequest(
    val instruction: String,
    val preserveFaceIdentity: Boolean = true,
    val saturation: Float = 1.15f,
    val contrast: Float = 1.08f,
    val warmth: Float = 1.06f
) {
    fun toIdentitySafePrompt(): String {
        val lock = if (preserveFaceIdentity) {
            "Keep exact same face identity, eyes, nose, jawline, skin texture, and expression without altering facial features."
        } else {
            "Stylized variation."
        }
        return "$lock Apply color grading and scene request: $instruction"
    }
}

object PhotoColorEngine {
    fun applyLocalColorGrade(source: Bitmap, req: PhotoEditRequest): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val satMatrix = ColorMatrix().apply { setSaturation(req.saturation) }
        val scale = req.contrast
        val translate = (-0.5f * scale + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val warmthMatrix = ColorMatrix(
            floatArrayOf(
                req.warmth, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 2f - req.warmth, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val combined = ColorMatrix().apply {
            postConcat(satMatrix)
            postConcat(contrastMatrix)
            postConcat(warmthMatrix)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combined)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}
