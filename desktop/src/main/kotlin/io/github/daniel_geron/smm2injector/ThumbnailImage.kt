package io.github.daniel_geron.smm2injector

import io.github.daniel_geron.smm2injector.archive.CourseCrypto
import io.github.daniel_geron.smm2injector.archive.CourseThumbnail
import io.github.daniel_geron.smm2injector.archive.GameGraphics
import io.github.daniel_geron.smm2injector.archive.Sprite
import io.github.daniel_geron.smm2injector.archive.ThumbCanvas
import io.github.daniel_geron.smm2injector.archive.ThumbnailMode
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** Draws the stand-in Coursebot pictures (see [CourseThumbnail]) as JPEGs. */
object ThumbnailImage {
    /**
     * A JPEG of a name card or a level sketch, null for the other modes. [course] is the decrypted
     * course data; sketches use the game's graphics when [graphics] are given.
     */
    fun generate(mode: ThumbnailMode, course: ByteArray, code: String, graphics: GameGraphics? = null): ByteArray? {
        if (mode != ThumbnailMode.CARD && mode != ThumbnailMode.SKETCH) return null
        val image = BufferedImage(CourseThumbnail.WIDTH, CourseThumbnail.HEIGHT, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            val canvas = Java2DCanvas(g)
            val parsed = CourseThumbnail.Course(course)
            if (mode == ThumbnailMode.CARD) {
                CourseThumbnail.drawCard(canvas, parsed, MariOverApi.formatCode(code))
            } else {
                CourseThumbnail.drawSketch(canvas, parsed, graphics)
            }
        } finally {
            g.dispose()
        }
        return toJpeg(image)
    }

    /** Encodes [image], lowering the quality if needed so it fits in a thumbnail file. */
    private fun toJpeg(image: BufferedImage): ByteArray? {
        for (quality in listOf(0.9f, 0.8f, 0.65f, 0.5f)) {
            val writer = ImageIO.getImageWritersByFormatName("jpg").next()
            val out = ByteArrayOutputStream()
            try {
                ImageIO.createImageOutputStream(out).use { stream ->
                    writer.output = stream
                    val param = writer.defaultWriteParam.apply {
                        compressionMode = ImageWriteParam.MODE_EXPLICIT
                        compressionQuality = quality
                    }
                    writer.write(null, IIOImage(image, null, null), param)
                }
            } finally {
                writer.dispose()
            }
            if (out.size() <= CourseCrypto.THUMBNAIL_JPEG_SIZE) return out.toByteArray()
        }
        return null
    }

    private class Java2DCanvas(private val g: Graphics2D) : ThumbCanvas {
        private val fonts = HashMap<Pair<Float, Boolean>, Font>()

        private fun font(size: Float, bold: Boolean) = fonts.getOrPut(size to bold) {
            Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(size)
        }

        private val images = java.util.IdentityHashMap<Sprite, BufferedImage>()

        private fun color(argb: Int) = Color(argb, true)

        override fun drawSprite(sprite: Sprite, sx: Int, sy: Int, sw: Int, sh: Int, dx: Float, dy: Float, dw: Float, dh: Float, flipH: Boolean, flipV: Boolean) {
            val image = images.getOrPut(sprite) {
                BufferedImage(sprite.width, sprite.height, BufferedImage.TYPE_INT_ARGB).apply {
                    setRGB(0, 0, sprite.width, sprite.height, sprite.argb, 0, sprite.width)
                }
            }
            if (sw <= 0 || sh <= 0) return
            val part = image.getSubimage(sx, sy, sw, sh)
            val t = AffineTransform()
            t.translate((if (flipH) dx + dw else dx).toDouble(), (if (flipV) dy + dh else dy).toDouble())
            t.scale((if (flipH) -dw else dw).toDouble() / sw, (if (flipV) -dh else dh).toDouble() / sh)
            val old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
            g.drawImage(part, t, null)
            if (old != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old)
        }

        override fun fillRect(x: Float, y: Float, w: Float, h: Float, argb: Int) {
            g.color = color(argb)
            g.fill(Rectangle2D.Float(x, y, w, h))
        }

        override fun fillOval(x: Float, y: Float, w: Float, h: Float, argb: Int) {
            g.color = color(argb)
            g.fill(Ellipse2D.Float(x, y, w, h))
        }

        override fun fillPolygon(xs: FloatArray, ys: FloatArray, argb: Int) {
            val path = Path2D.Float()
            path.moveTo(xs[0], ys[0])
            for (i in 1 until xs.size) path.lineTo(xs[i], ys[i])
            path.closePath()
            g.color = color(argb)
            g.fill(path)
        }

        override fun textWidth(text: String, size: Float, bold: Boolean): Float =
            g.getFontMetrics(font(size, bold)).getStringBounds(text, g).width.toFloat()

        override fun drawText(text: String, x: Float, baseline: Float, size: Float, argb: Int, bold: Boolean) {
            g.font = font(size, bold)
            g.color = color(argb)
            g.drawString(text, x, baseline)
        }
    }
}
