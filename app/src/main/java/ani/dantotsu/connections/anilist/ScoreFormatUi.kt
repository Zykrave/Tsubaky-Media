package ani.dantotsu.connections.anilist

import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.ScoreFormat
import com.google.android.material.color.MaterialColors

/**
 * The signed-in user's AniList score format. Falls back to POINT_10_DECIMAL
 * (the old "x / 10" display) when unknown, e.g. MAL-only or not loaded yet.
 */
fun userScoreFormat(): ScoreFormat =
    ScoreFormat.entries.firstOrNull { it.name == Anilist.scoreFormat }
        ?: ScoreFormat.POINT_10_DECIMAL

/** Card/list score text in the user's format; see [ScoreFormats.cardText]. */
fun cardScoreText(userRaw: Int, meanScore: Int?): String =
    ScoreFormats.cardText(userRaw, meanScore, userScoreFormat())

/**
 * Binds a card score badge: tertiary container + person glyph for the user's own score,
 * primary container + star glyph for the community mean score.
 */
fun bindScoreBadge(
    container: View,
    scoreText: TextView,
    icon: ImageView,
    userScore: Int,
    meanScore: Int?,
    startCorner: Boolean = false,
) {
    val isUserScore = userScore != 0
    scoreText.text = cardScoreText(userScore, meanScore)
    val bgRes = when {
        isUserScore && startCorner -> R.drawable.item_user_score_start
        isUserScore -> R.drawable.item_user_score
        startCorner -> R.drawable.item_score_start
        else -> R.drawable.item_score
    }
    container.background = ContextCompat.getDrawable(
        container.context,
        bgRes,
    )
    icon.setImageResource(
        if (isUserScore) R.drawable.ic_round_person_24 else R.drawable.ic_round_star_24
    )
    val contentColor = MaterialColors.getColor(
        container,
        if (isUserScore) com.google.android.material.R.attr.colorOnTertiary
        else com.google.android.material.R.attr.colorOnPrimary,
    )
    scoreText.setTextColor(contentColor)
    icon.imageTintList = ColorStateList.valueOf(contentColor)
}
