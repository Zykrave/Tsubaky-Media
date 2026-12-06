package ani.dantotsu.profile.activity

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.api.User as ApiUser
import ani.dantotsu.currContext
import ani.dantotsu.profile.User as ProfileUser
import ani.dantotsu.snackString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ActivityItemBuilder {

    data class NotificationContent(
        val text: String,
        val highlight: String? = null,
    )

    companion object {
        private const val MIN_VALID_TIMESTAMP_MS = 946684800000L // January 1, 2000

        fun buildContent(context: Context, notification: Notification): NotificationContent {
            val notificationType = NotificationType.entries.find {
                it.value == notification.notificationType
            } ?: return NotificationContent(notification.context.orEmpty())

            val userName = notification.user?.name?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notif_someone)
            val userHighlight = notification.user?.name?.takeIf { it.isNotBlank() }
            val mediaTitle = notification.media?.title?.english?.takeIf { it.isNotBlank() }
                ?: notification.media?.title?.romaji?.takeIf { it.isNotBlank() }
                ?: notification.media?.title?.userPreferred?.takeIf { it.isNotBlank() }
                ?: ""
            val mediaHighlight = mediaTitle.takeIf { it.isNotBlank() }

            return when (notificationType) {
                NotificationType.ACTIVITY_MESSAGE -> NotificationContent(
                    context.getString(R.string.notif_activity_message, userName),
                    userHighlight,
                )

                NotificationType.ACTIVITY_REPLY -> NotificationContent(
                    context.getString(R.string.notif_activity_reply, userName),
                    userHighlight,
                )

                NotificationType.FOLLOWING -> NotificationContent(
                    context.getString(R.string.notif_following, userName),
                    userHighlight,
                )

                NotificationType.FOLLOW_REQUEST -> NotificationContent(
                    context.getString(R.string.notif_follow_request, userName),
                    userHighlight,
                )

                NotificationType.FOLLOW_REQUEST_ACCEPTED -> NotificationContent(
                    context.getString(R.string.notif_follow_request_accepted, userName),
                    userHighlight,
                )

                NotificationType.ACTIVITY_MENTION -> NotificationContent(
                    context.getString(R.string.notif_activity_mention, userName),
                    userHighlight,
                )

                NotificationType.THREAD_COMMENT_MENTION -> NotificationContent(
                    context.getString(R.string.notif_thread_comment_mention, userName),
                    userHighlight,
                )

                NotificationType.THREAD_SUBSCRIBED -> NotificationContent(
                    context.getString(R.string.notif_thread_subscribed, userName),
                    userHighlight,
                )

                NotificationType.THREAD_COMMENT_REPLY -> NotificationContent(
                    context.getString(R.string.notif_thread_comment_reply, userName),
                    userHighlight,
                )

                NotificationType.AIRING -> NotificationContent(
                    context.getString(R.string.notif_airing, notification.episode ?: 0, mediaTitle),
                    mediaHighlight,
                )

                NotificationType.ACTIVITY_LIKE -> NotificationContent(
                    context.getString(R.string.notif_activity_like, userName),
                    userHighlight,
                )

                NotificationType.ACTIVITY_REPLY_LIKE -> NotificationContent(
                    context.getString(R.string.notif_activity_reply_like, userName),
                    userHighlight,
                )

                NotificationType.THREAD_LIKE -> NotificationContent(
                    context.getString(R.string.notif_thread_like, userName),
                    userHighlight,
                )

                NotificationType.THREAD_COMMENT_LIKE -> NotificationContent(
                    context.getString(R.string.notif_thread_comment_like, userName),
                    userHighlight,
                )

                NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> NotificationContent(
                    context.getString(R.string.notif_activity_reply_subscribed, userName),
                    userHighlight,
                )

                NotificationType.RELATED_MEDIA_ADDITION -> NotificationContent(
                    context.getString(R.string.notif_related_media_addition, mediaTitle),
                    mediaHighlight,
                )

                NotificationType.MEDIA_DATA_CHANGE -> {
                    val reason = notification.reason?.trim().orEmpty()
                    val text = if (reason.isNotEmpty()) {
                        context.getString(R.string.notif_media_data_change, mediaTitle, reason)
                    } else {
                        context.getString(R.string.notif_media_data_change_no_reason, mediaTitle)
                    }
                    NotificationContent(text, mediaHighlight)
                }

                NotificationType.MEDIA_MERGE -> NotificationContent(
                    context.getString(
                        R.string.notif_media_merge,
                        notification.deletedMediaTitles?.joinToString(", ").orEmpty(),
                        mediaTitle,
                    ),
                    mediaHighlight,
                )

                NotificationType.MEDIA_DELETION -> {
                    val deletedTitle = notification.deletedMediaTitle.orEmpty()
                    NotificationContent(
                        context.getString(R.string.notif_media_deletion, deletedTitle),
                        deletedTitle.takeIf { it.isNotBlank() },
                    )
                }

                NotificationType.COMMENT_REPLY,
                NotificationType.COMMENT_WARNING -> {
                    val raw = notification.context.orEmpty()
                    val title = raw.substringBefore("\n").takeIf { raw.contains("\n") && it.isNotBlank() }
                    NotificationContent(raw, title)
                }

                NotificationType.SUBSCRIPTION -> {
                    val raw = notification.context.orEmpty()
                    val title = raw.substringBefore(": ").takeIf { raw.contains(": ") && it.isNotBlank() }
                    NotificationContent(raw, title)
                }

                NotificationType.DANTOTSU_UPDATE -> NotificationContent(notification.context.orEmpty())
            }
        }

        fun getContent(context: Context, notification: Notification): String =
            buildContent(context, notification).text

        fun getStyledContent(
            context: Context,
            notification: Notification,
            highlightColor: Int,
        ): CharSequence {
            val content = buildContent(context, notification)
            val highlight = content.highlight ?: return content.text
            val start = content.text.indexOf(highlight)
            if (start < 0) return content.text
            return SpannableString(content.text).apply {
                setSpan(
                    ForegroundColorSpan(highlightColor),
                    start,
                    start + highlight.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }

        fun formatListActivityStatus(status: String?, progress: String?): String {
            val statusText = status.orEmpty()
                .trim()
                .replaceFirstChar { it.titlecase(Locale.getDefault()) }
            val cleanProgress = progress?.trim().orEmpty()
            val isPlanning = statusText.startsWith("plans", ignoreCase = true)
            val omitProgress = cleanProgress.isEmpty() || (isPlanning && cleanProgress == "0")
            return if (omitProgress) statusText else "$statusText $cleanProgress"
        }

        fun getDateTime(context: Context, timestamp: Int): String {
            val res = context.resources
            return formatRelativeTime(
                timestampSeconds = timestamp,
                nowMillis = System.currentTimeMillis(),
                locale = Locale.getDefault(),
                justNow = context.getString(R.string.time_just_now),
                minutesAgo = { res.getQuantityString(R.plurals.time_minutes_ago, it, it) },
                hoursAgo = { res.getQuantityString(R.plurals.time_hours_ago, it, it) },
                daysAgo = { res.getQuantityString(R.plurals.time_days_ago, it, it) },
            )
        }

        fun getDateTime(timestamp: Int): String {
            currContext()?.let { return getDateTime(it, timestamp) }
            return formatRelativeTime(
                timestampSeconds = timestamp,
                nowMillis = System.currentTimeMillis(),
                locale = Locale.getDefault(),
                justNow = "Just now",
                minutesAgo = { if (it == 1) "1 minute ago" else "$it minutes ago" },
                hoursAgo = { if (it == 1) "1 hour ago" else "$it hours ago" },
                daysAgo = { if (it == 1) "1 day ago" else "$it days ago" },
            )
        }

        internal fun formatRelativeTime(
            timestampSeconds: Int,
            nowMillis: Long,
            locale: Locale,
            justNow: String,
            minutesAgo: (Int) -> String,
            hoursAgo: (Int) -> String,
            daysAgo: (Int) -> String,
        ): String {
            val targetMillis = timestampSeconds * 1000L
            if (targetMillis < MIN_VALID_TIMESTAMP_MS) {
                return ""
            }
            val difference = nowMillis - targetMillis
            if (difference <= 0L) {
                return justNow
            }
            return when (val daysDifference = difference / (1000L * 60 * 60 * 24)) {
                0L -> {
                    val hoursDifference = (difference / (1000L * 60 * 60)).toInt()
                    val minutesDifference = ((difference / (1000L * 60)) % 60).toInt()
                    when {
                        hoursDifference > 0 -> hoursAgo(hoursDifference)
                        minutesDifference > 0 -> minutesAgo(minutesDifference)
                        else -> justNow
                    }
                }

                in 1..6 -> daysAgo(daysDifference.toInt())
                else -> SimpleDateFormat("dd MMM yyyy", locale).format(Date(targetMillis))
            }
        }

        /** Maps AniList API user entries (e.g. activity/reply/story likes) to profile sheet models. */
        fun toProfileUsers(users: List<ApiUser>?): ArrayList<ProfileUser> {
            val result = ArrayList<ProfileUser>(users?.size ?: 0)
            users?.forEach { u ->
                result.add(
                    ProfileUser(
                        u.id,
                        u.name.toString(),
                        u.avatar?.medium,
                        u.bannerImage,
                        isFollowing = u.isFollowing,
                        isFollower = u.isFollower,
                    )
                )
            }
            return result
        }

        /** Shared AniList like-toggle mutation + main-thread callback/failure toast for activities, replies, and stories. */
        fun toggleAnilistLike(
            scope: CoroutineScope,
            id: Int,
            type: String,
            onSuccess: () -> Unit,
        ) {
            scope.launch {
                val res = Anilist.mutation.toggleLike(id, type)
                withContext(Dispatchers.Main) {
                    if (res != null) {
                        onSuccess()
                    } else {
                        snackString(R.string.activity_like_failed)
                    }
                }
            }
        }
    }
}
