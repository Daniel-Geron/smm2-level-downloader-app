package io.github.daniel_geron.smm2injector

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import io.github.daniel_geron.smm2injector.archive.CourseCrypto
import io.github.daniel_geron.smm2injector.archive.CourseThumbnail
import io.github.daniel_geron.smm2injector.archive.GameGraphics
import io.github.daniel_geron.smm2injector.archive.Sprite
import io.github.daniel_geron.smm2injector.archive.ThumbCanvas
import io.github.daniel_geron.smm2injector.archive.ThumbnailMode
import java.io.ByteArrayOutputStream

/** Draws the stand-in Coursebot pictures (see [CourseThumbnail]) as JPEGs. */
object ThumbnailImage {
    /**
     * A JPEG of a name card or a level sketch, null for the other modes. [course] is the decrypted
     * course data; sketches use the game's graphics when [graphics] are given.
     */
    fun generate(mode: ThumbnailMode, course: ByteArray, code: String, graphics: GameGraphics? = null): ByteArray? {
        if (mode != ThumbnailMode.CARD && mode != ThumbnailMode.SKETCH) return null
        val bitmap = Bitmap.createBitmap(CourseThumbnail.WIDTH, CourseThumbnail.HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(Canvas(bitmap))
        try {
            val parsed = CourseThumbnail.Course(course)
            if (mode == ThumbnailMode.CARD) {
                CourseThumbnail.drawCard(canvas, parsed, MariOverApi.formatCode(code))
            } else {
                CourseThumbnail.drawSketch(canvas, parsed, graphics)
            }
            // Lower the quality if needed so it fits in a thumbnail file.
            for (quality in listOf(90, 80, 65, 50)) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= CourseCrypto.THUMBNAIL_JPEG_SIZE) return out.toByteArray()
            }
            return null
        } finally {
            canvas.recycle()
            bitmap.recycle()
        }
    }

    private class AndroidCanvas(private val canvas: Canvas) : ThumbCanvas {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pixels = Paint().apply { isFilterBitmap = false }
        private val bitmaps = java.util.IdentityHashMap<Sprite, Bitmap>()

        fun recycle() {
            bitmaps.values.forEach { it.recycle() }
            bitmaps.clear()
        }

        override fun drawSprite(sprite: Sprite, sx: Int, sy: Int, sw: Int, sh: Int, dx: Float, dy: Float, dw: Float, dh: Float, flipH: Boolean, flipV: Boolean) {
            if (sw <= 0 || sh <= 0) return
            val bitmap = bitmaps.getOrPut(sprite) {
                Bitmap.createBitmap(sprite.argb, sprite.width, sprite.height, Bitmap.Config.ARGB_8888)
            }
            canvas.save()
            canvas.translate(if (flipH) dx + dw else dx, if (flipV) dy + dh else dy)
            canvas.scale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
            canvas.drawBitmap(bitmap, android.graphics.Rect(sx, sy, sx + sw, sy + sh), RectF(0f, 0f, dw, dh), pixels)
            canvas.restore()
        }

        private fun textPaint(size: Float, bold: Boolean) = text.apply {
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        override fun fillRect(x: Float, y: Float, w: Float, h: Float, argb: Int) {
            fill.color = argb
            canvas.drawRect(x, y, x + w, y + h, fill)
        }

        override fun fillOval(x: Float, y: Float, w: Float, h: Float, argb: Int) {
            fill.color = argb
            canvas.drawOval(x, y, x + w, y + h, fill)
        }

        override fun fillPolygon(xs: FloatArray, ys: FloatArray, argb: Int) {
            val path = Path()
            path.moveTo(xs[0], ys[0])
            for (i in 1 until xs.size) path.lineTo(xs[i], ys[i])
            path.close()
            fill.color = argb
            canvas.drawPath(path, fill)
        }

        override fun textWidth(text: String, size: Float, bold: Boolean): Float =
            textPaint(size, bold).measureText(text)

        override fun drawText(text: String, x: Float, baseline: Float, size: Float, argb: Int, bold: Boolean) {
            val paint = textPaint(size, bold)
            paint.color = argb
            canvas.drawText(text, x, baseline, paint)
        }
    }
}
