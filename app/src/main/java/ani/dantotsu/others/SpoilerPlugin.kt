package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.ClickableSpan
import android.text.style.ReplacementSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.TextView
import com.google.android.material.color.MaterialColors
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.image.AsyncDrawableScheduler
import io.noties.markwon.image.AsyncDrawableSpan
import io.noties.markwon.utils.ColorUtils
import java.util.regex.Pattern
import kotlin.math.roundToInt

class SpoilerPlugin(private val anilist: Boolean = false) : AbstractMarkwonPlugin() {
    override fun beforeSetText(textView: TextView, markdown: Spanned) {
        val spannable = markdown as? Spannable ?: return
        applySpoilerSpans(spannable, ARE)
        if (!anilist) applySpoilerSpans(spannable, RE)
        if (spannable is Editable) {
            applyHtmlSpoilerLabels(spannable)
        }
        hideImagesInsideSpoilers(textView.context, spannable)
    }

    internal data class HiddenImageRecord(
        val imageSpan: AsyncDrawableSpan,
        val placeholderSpan: HiddenSpoilerImageSpan,
        val flags: Int,
    )

    class HiddenSpoilerImageSpan(
        private val label: String,
        private val bgColor: Int,
        private val textColor: Int,
        private val density: Float,
    ) : ReplacementSpan() {
        private val rect = RectF()

        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            val padH = 12f * density
            val padV = 6f * density
            val textWidth = paint.measureText(label)
            if (fm != null) {
                val origFm = paint.fontMetricsInt
                fm.ascent = (origFm.ascent - padV).roundToInt()
                fm.descent = (origFm.descent + padV).roundToInt()
                fm.top = fm.ascent
                fm.bottom = fm.descent
            }
            return (textWidth + padH * 2f).roundToInt()
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val savedColor = paint.color
            val savedStyle = paint.style
            val padH = 12f * density
            val padV = 4f * density
            val radius = 10f * density
            val textWidth = paint.measureText(label)
            val fm = paint.fontMetrics
            rect.set(
                x,
                y + fm.ascent - padV,
                x + textWidth + padH * 2f,
                y + fm.descent + padV
            )
            paint.color = bgColor
            paint.style = Paint.Style.FILL
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.color = textColor
            canvas.drawText(label, x + padH, y.toFloat(), paint)

            paint.color = savedColor
            paint.style = savedStyle
        }
    }

    class RedditSpoilerSpan(val label: String? = null) : CharacterStyle() {
        var revealed = false
            private set

        internal val hiddenImages = mutableListOf<HiddenImageRecord>()

        override fun updateDrawState(tp: TextPaint) {
            if (!revealed) {
                tp.bgColor = Color.DKGRAY
                tp.color = Color.DKGRAY
            } else {
                tp.bgColor = ColorUtils.applyAlpha(Color.DKGRAY, 25)
            }
        }

        fun setRevealed(revealed: Boolean) {
            this.revealed = revealed
        }

        fun createClickableSpan(): ClickableSpan = object : ClickableSpan() {
            override fun onClick(widget: View) {
                reveal(widget, this)
            }

            override fun updateDrawState(ds: TextPaint) {}
        }

        fun reveal(widget: View, clickableSpan: ClickableSpan? = null) {
            setRevealed(true)
            if (widget is TextView && widget.text is Spannable) {
                val spannable = widget.text as Spannable
                if (clickableSpan != null) {
                    spannable.removeSpan(clickableSpan)
                }
                if (hiddenImages.isNotEmpty()) {
                    hiddenImages.forEach { rec ->
                        val pStart = spannable.getSpanStart(rec.placeholderSpan)
                        val pEnd = spannable.getSpanEnd(rec.placeholderSpan)
                        spannable.removeSpan(rec.placeholderSpan)
                        if (pStart >= 0 && pEnd >= pStart) {
                            spannable.setSpan(rec.imageSpan, pStart, pEnd, rec.flags)
                        }
                    }
                    hiddenImages.clear()
                    widget.text = spannable
                    AsyncDrawableScheduler.schedule(widget)
                }
            }
            widget.postInvalidateOnAnimation()
        }
    }

    // we also could make text size smaller (but then MetricAffectingSpan should be used)
    private class HideSpoilerSyntaxSpan : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = 0
        }
    }

    companion object {
        // DOTALL: a spoiler may run over several lines or paragraphs.
        internal val RE: Pattern = Pattern.compile("\\|\\|.+?\\|\\|", Pattern.DOTALL)
        // ~!text!~ or ~!{label}text!~ (labelled spoilers): the label stays readable.
        internal val ARE: Pattern = Pattern.compile("~!(?:\\{([^}\r\n<>]*)\\})?(.+?)!~", Pattern.DOTALL)

        /** Hidden range of each spoiler and the syntax around it, for [applySpoilerSpans] and tests. */
        internal data class SpoilerRange(
            val start: Int,
            val end: Int,
            val hidden: List<IntRange>,
            val label: String? = null,
        )

        internal fun spoilerRanges(text: String, regex: Pattern): List<SpoilerRange> {
            val out = mutableListOf<SpoilerRange>()
            val m = regex.matcher(text)
            while (m.find()) {
                val s = m.start()
                val e = m.end()
                val rawLabel = if (m.groupCount() >= 1) m.group(1) else null
                val labelled = rawLabel != null
                // with a label: hide "~!{" and "}", keep the label, cover only what follows it
                val bodyStart = if (labelled) m.end(1) + 1 else s
                val hidden = if (labelled) listOf(s until m.start(1), m.end(1) until m.end(1) + 1, e - 2 until e)
                else listOf(s until s + 2, e - 2 until e)
                out += SpoilerRange(bodyStart, e, hidden, rawLabel?.trim()?.takeIf { it.isNotEmpty() })
            }
            return out
        }

        internal fun imagePlaceholderText(label: String?): String {
            val clean = label?.trim().orEmpty()
            return if (clean.isNotEmpty()) "$clean · tap to view" else "Spoiler image · tap to view"
        }

        internal fun hideImagesInsideSpoilers(context: Context, spannable: Spannable) {
            val spoilers = spannable.getSpans(0, spannable.length, RedditSpoilerSpan::class.java)
            if (spoilers.isEmpty()) return
            val bg = MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurfaceContainerHighest,
                Color.DKGRAY,
            )
            val fg = MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.LTGRAY,
            )
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            for (spoiler in spoilers) {
                if (spoiler.revealed) continue
                val sStart = spannable.getSpanStart(spoiler)
                val sEnd = spannable.getSpanEnd(spoiler)
                if (sStart < 0 || sEnd <= sStart) continue
                val images = spannable.getSpans(sStart, sEnd, AsyncDrawableSpan::class.java)
                for (img in images) {
                    val iStart = spannable.getSpanStart(img)
                    val iEnd = spannable.getSpanEnd(img)
                    if (iStart < sStart || iEnd > sEnd || iEnd <= iStart) continue
                    val flags = spannable.getSpanFlags(img)
                    val placeholder = HiddenSpoilerImageSpan(
                        label = imagePlaceholderText(spoiler.label),
                        bgColor = bg,
                        textColor = fg,
                        density = density,
                    )
                    spannable.removeSpan(img)
                    spannable.setSpan(placeholder, iStart, iEnd, flags)
                    spoiler.hiddenImages += HiddenImageRecord(img, placeholder, flags)
                }
            }
        }

        internal fun applyHtmlSpoilerLabels(editable: Editable) {
            val labelSpans = editable.getSpans(0, editable.length, SpoilerTagHandler.SpoilerLabelSpan::class.java)
                .sortedWith(
                    compareByDescending<SpoilerTagHandler.SpoilerLabelSpan> { editable.getSpanStart(it) }
                        .thenByDescending { editable.getSpanEnd(it) }
                )
            for (labelSpan in labelSpans) {
                val start = editable.getSpanStart(labelSpan)
                val end = editable.getSpanEnd(labelSpan)
                editable.removeSpan(labelSpan)
                if (start < 0 || end <= start) continue
                val prefix = "${labelSpan.label}: "
                editable.insert(start, prefix)
                val bodyStart = start + prefix.length
                val bodyEnd = end + prefix.length
                editable.setSpan(StyleSpan(Typeface.BOLD), start, bodyStart, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                editable.setSpan(labelSpan.spoilerSpan, bodyStart, bodyEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                editable.setSpan(labelSpan.clickableSpan, bodyStart, bodyEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        private fun applySpoilerSpans(spannable: Spannable, regex: Pattern = RE) {
            for (r in spoilerRanges(spannable.toString(), regex)) {
                val spoilerSpan = RedditSpoilerSpan(r.label)
                val clickableSpan = spoilerSpan.createClickableSpan()
                spannable.setSpan(spoilerSpan, r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spannable.setSpan(clickableSpan, r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                r.hidden.forEach {
                    spannable.setSpan(HideSpoilerSyntaxSpan(), it.first, it.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }
}
