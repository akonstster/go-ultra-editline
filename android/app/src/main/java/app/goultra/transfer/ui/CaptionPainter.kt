package app.goultra.transfer.ui

import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import app.goultra.transfer.camera.CaptionFont
import app.goultra.transfer.camera.CaptionStyle
import app.goultra.transfer.camera.captionContrastColor
import app.goultra.transfer.camera.PositionedText
import app.goultra.transfer.camera.ProjectTextCue
import app.goultra.transfer.camera.TextCueKind
import kotlin.math.abs

internal fun captionTypeface(assets: AssetManager, style: CaptionStyle): Typeface {
    val base = when (style.font) {
        CaptionFont.SERIF -> Typeface.SERIF
        CaptionFont.MONO -> Typeface.MONOSPACE
        else -> Typeface.DEFAULT
    }
    val font = style.font.asset ?: return Typeface.create(base, style.fontWeight, false)
    return Typeface.Builder(assets, "caption-fonts/$font.ttf").setWeight(style.fontWeight)
        .setFontVariationSettings("'wght' ${style.fontWeight}").setFallback("sans-serif").build()
        ?: Typeface.create(base, style.fontWeight, false)
}

internal class CaptionPainter(private val assets: AssetManager) {
    private val cache = android.util.LruCache<Pair<ProjectTextCue, Int>, StaticLayout>(24)
    private val typefaces = android.util.LruCache<Pair<CaptionFont, Int>, Typeface>(16)
    private val background = Paint(Paint.ANTI_ALIAS_FLAG)

    private data class Placement(val cue: ProjectTextCue, val layout: StaticLayout, val x: Float,
                                 val padding: Float, val box: CaptionFrameBox)
    private data class FrameLayout(val width: Float, val height: Float, val cues: List<ProjectTextCue>,
                                   val placements: List<Placement>)
    private var frameLayout: FrameLayout? = null

    fun draw(canvas: Canvas, width: Float, height: Float, cues: List<ProjectTextCue>) {
        if (width <= 0f || height <= 0f || cues.isEmpty()) return
        for ((cue, layout, x, padding, box) in placements(width, height, cues)) {
            val y = box.top + padding * 0.35f
            drawCaption(canvas, cue, layout, x, y, padding)
        }
    }

    fun hit(width: Float, height: Float, cues: List<ProjectTextCue>, x: Float, y: Float, padding: Float): ProjectTextCue? =
        placements(width, height, cues).lastOrNull { (_, _, _, _, box) ->
            x in box.left - padding..box.right + padding && y in box.top - padding..box.bottom + padding
        }?.cue

    private fun placements(width: Float, height: Float, cues: List<ProjectTextCue>): List<Placement> =
        (frameLayout?.takeIf { it.width == width && it.height == height && it.cues == cues }
            ?: FrameLayout(width, height, cues, layoutFrame(width, height, cues)).also { frameLayout = it }).placements

    private fun layoutFrame(width: Float, height: Float, cues: List<ProjectTextCue>): List<Placement> {
        val placed = ArrayList<Placement>(cues.size)
        val ordered = cues.sortedBy { it.kind != TextCueKind.TITLE }
        // Reduce all captions together if the composition is too crowded at the chosen sizes.
        for (scale in listOf(1f, 0.8f, 0.64f, 0.5f)) {
            placed.clear()
            for (cue in ordered) measure(cue, width, height, scale, placed)?.let(placed::add)
            if (placed.size == cues.size) break
        }
        return placed
    }

    private fun measure(cue: ProjectTextCue, width: Float, height: Float, scale: Float,
                        placed: List<Placement>): Placement? {
        val size = (minOf(width * 0.051f, height * 0.085f) * cue.style.scale * scale).coerceAtLeast(1f)
        val padding = size * 0.32f
        val lineWidth = (width * 0.86f).toInt().coerceAtLeast(1)
        val key = cue to (size * 64).toInt() * 65_536 + lineWidth
        val layout = cache.get(key) ?: makeLayout(cue, size, lineWidth).also { cache.put(key, it) }
        val left = (0 until layout.lineCount).minOf(layout::getLineLeft)
        val right = (0 until layout.lineCount).maxOf(layout::getLineRight)
        val visibleWidth = right - left + 2f * padding
        val x = (cue.style.x * width - visibleWidth / 2f).coerceIn(0f, (width - visibleWidth).coerceAtLeast(0f))
        val boxHeight = layout.height + padding * 0.7f
        val wanted = CaptionFrameBox(x, x + visibleWidth, cue.style.y * height - boxHeight / 2f, boxHeight)
        val box = placeCaption(wanted, height, size * 0.2f, placed.map { it.box }) ?: return null
        return Placement(cue, layout, x - left + padding, padding, box)
    }

    private fun drawCaption(canvas: Canvas, cue: ProjectTextCue, layout: StaticLayout, x: Float, y: Float, padding: Float) {
        background.color = cue.style.background
        for (i in 0 until layout.lineCount) {
            canvas.drawRoundRect(x + layout.getLineLeft(i) - padding, y + layout.getLineTop(i) - padding * 0.35f,
                x + layout.getLineRight(i) + padding, y + layout.getLineBottom(i) + padding * 0.35f,
                padding, padding, background)
        }
        canvas.save()
        canvas.translate(x, y)
        if (cue.style.outline > 0) {
            val ink = layout.paint
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = ink.textSize * cue.style.outline
            ink.strokeJoin = Paint.Join.ROUND
            ink.color = captionContrastColor(cue.style.color)
            layout.draw(canvas)
            ink.style = Paint.Style.FILL
            ink.color = cue.style.color
        }
        layout.draw(canvas)
        canvas.restore()
    }

    private fun makeLayout(cue: ProjectTextCue, size: Float, width: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cue.style.color
            textSize = size
            val key = cue.style.font to cue.style.fontWeight
            typeface = typefaces.get(key) ?: captionTypeface(assets, cue.style).also { typefaces.put(key, it) }
            if (cue.style.outline == 0f && cue.style.background ushr 24 < 230) {
                setShadowLayer(size * 0.14f, 0f, size * 0.055f, captionContrastColor(cue.style.color))
            }
        }
        return StaticLayout.Builder.obtain(cue.text, 0, cue.text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build()
    }
}

internal data class CaptionFrameBox(val left: Float, val right: Float, val top: Float, val height: Float) {
    val bottom get() = top + height
}

internal fun placeCaption(wanted: CaptionFrameBox, frameHeight: Float, gap: Float,
                          occupied: List<CaptionFrameBox>): CaptionFrameBox? {
    val limit = frameHeight - wanted.height
    if (limit < 0f) return null
    val top = wanted.top.coerceIn(0f, limit)
    val neighbors = occupied.filter { it.left < wanted.right + gap && it.right > wanted.left - gap }
    val positions = sequenceOf(top) + neighbors.asSequence().flatMap {
        sequenceOf(it.top - wanted.height - gap, it.bottom + gap)
    }
    val found = positions.filter { candidate ->
        candidate in 0f..limit && neighbors.none {
            candidate < it.bottom + gap - 0.01f && candidate + wanted.height > it.top - gap + 0.01f
        }
    }.minWithOrNull(compareBy<Float> { abs(it - top) }.thenBy { it })
    return found?.let { wanted.copy(top = it) }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun captionEffect(assets: AssetManager, captions: List<PositionedText>,
                           watermark: android.graphics.drawable.Drawable? = null,
                           watermarkUntilMs: Long = Long.MAX_VALUE): OverlayEffect =
    OverlayEffect(listOf(object : BitmapOverlay() {
        private val painter = CaptionPainter(assets)
        private var size = Size(1, 1)
        private var visible = emptyList<ProjectTextCue>()
        private var watermarkVisible = false
        private var bitmap: Bitmap? = null
        private var spare: Bitmap? = null

        override fun configure(videoSize: Size) {
            if (size != videoSize) {
                size = videoSize
                bitmap = null
                spare = null
            }
        }

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val at = presentationTimeUs / 1000L
            val active = captions.filter { at >= it.fromMs && at < it.untilMs }.map { it.cue }
            val brand = watermark != null && at < watermarkUntilMs
            bitmap?.takeIf { active == visible && brand == watermarkVisible }?.let { return it }
            val image = spare ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
            image.eraseColor(android.graphics.Color.TRANSPARENT)
            val canvas = Canvas(image)
            painter.draw(canvas, size.width.toFloat(), size.height.toFloat(), active)
            if (brand) drawExportMark(canvas, checkNotNull(watermark), size.width, size.height)
            visible = active
            watermarkVisible = brand
            spare = bitmap
            bitmap = image
            return image
        }
    }))

private fun drawExportMark(canvas: Canvas, mark: android.graphics.drawable.Drawable, width: Int, height: Int) {
    val unit = minOf(width, height).toFloat()
    val icon = (unit * 0.035f).coerceAtLeast(1f)
    val margin = unit * 0.035f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textSize = icon * 0.66f
        color = 0x4dffffff
        setShadowLayer(icon * 0.08f, 0f, icon * 0.025f, 0x55000000)
    }
    val right = width - margin
    val bottom = height - margin
    val textX = right - paint.measureText("Editline")
    val iconRight = textX - icon * 0.27f
    val baseline = bottom - icon * 0.5f - (paint.ascent() + paint.descent()) / 2f
    mark.setBounds((iconRight - icon).toInt(), (bottom - icon).toInt(), iconRight.toInt(), bottom.toInt())
    mark.alpha = 77
    mark.draw(canvas)
    canvas.drawText("Editline", textX, baseline, paint)
}
