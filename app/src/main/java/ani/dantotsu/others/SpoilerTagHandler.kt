package ani.dantotsu.others

import android.text.style.ClickableSpan
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.RenderProps
import io.noties.markwon.html.HtmlTag
import io.noties.markwon.html.tag.SimpleTagHandler

/**
 * AniList's html spoilers: `<span class="markdown-spoiler" data-label="...">`,
 * `<div class="markdown-spoiler" data-label="...">` and `<div rel="spoiler">`.
 * Any other span or div is left alone.
 */
class SpoilerTagHandler : SimpleTagHandler() {
    internal class SpoilerLabelSpan(
        val label: String,
        val spoilerSpan: SpoilerPlugin.RedditSpoilerSpan,
        val clickableSpan: ClickableSpan,
    )

    override fun getSpans(configuration: MarkwonConfiguration, renderProps: RenderProps, tag: HtmlTag): Any? {
        val attrs = tag.attributes()
        if (!isSpoiler(attrs["class"], attrs["rel"])) return null
        val label = formatLabel(attrs["data-label"])
        val spoilerSpan = SpoilerPlugin.RedditSpoilerSpan(label)
        val clickableSpan = spoilerSpan.createClickableSpan()
        return if (label != null) {
            arrayOf(spoilerSpan, clickableSpan, SpoilerLabelSpan(label, spoilerSpan, clickableSpan))
        } else {
            arrayOf(spoilerSpan, clickableSpan)
        }
    }

    override fun supportedTags(): Collection<String> = setOf("span", "div")

    companion object {
        internal fun isSpoiler(cls: String?, rel: String?): Boolean =
            cls?.split(' ')?.contains("markdown-spoiler") == true || rel == "spoiler"

        internal fun formatLabel(rawLabel: String?): String? =
            rawLabel?.trim()?.takeIf { it.isNotEmpty() }
    }
}
