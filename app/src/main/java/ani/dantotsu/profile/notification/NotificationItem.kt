package ani.dantotsu.profile.notification

import android.content.res.ColorStateList
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.PaintDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RectShape
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.databinding.ItemNotificationBinding
import ani.dantotsu.loadImage
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationClickType
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.setAnimation
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.color.MaterialColors
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.viewbinding.BindableItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object NotificationScrim {
    // Horizontal scrim stops over blurred banner art: solid enough across the text region so
    // colorOnSurface / colorPrimary / colorOnSurfaceVariant pass 4.5:1 in light, dark and OLED,
    // fading toward the far edge so the banner art remains visible.
    val POSITIONS = floatArrayOf(0f, 0.55f, 1f)
    val ALPHAS = intArrayOf(0xF5, 0xE6, 0xAD)

    fun colorsFor(surfaceColor: Int): IntArray = IntArray(ALPHAS.size) { index ->
        (surfaceColor and 0x00FFFFFF) or (ALPHAS[index] shl 24)
    }

    fun createDrawable(surfaceColor: Int, isRtl: Boolean): PaintDrawable {
        val colors = colorsFor(surfaceColor)
        return PaintDrawable().apply {
            shape = RectShape()
            shaderFactory = object : ShapeDrawable.ShaderFactory() {
                override fun resize(width: Int, height: Int): Shader {
                    val startX = if (isRtl) width.toFloat() else 0f
                    val endX = if (isRtl) 0f else width.toFloat()
                    return LinearGradient(startX, 0f, endX, 0f, colors, POSITIONS, Shader.TileMode.CLAMP)
                }
            }
        }
    }
}

class NotificationItem(
    private val notification: Notification,
    val type: NotificationFragment.Companion.NotificationType,
    val parentAdapter: GroupieAdapter,
    val clickCallback: (Int, Int?, NotificationClickType) -> Unit,
) : BindableItem<ItemNotificationBinding>() {
    private lateinit var binding: ItemNotificationBinding

    override fun bind(viewBinding: ItemNotificationBinding, position: Int) {
        binding = viewBinding
        setAnimation(binding.root.context, binding.root)
        setBinding()
    }

    fun dialog() {
        val notificationType =
            NotificationType.entries.find { it.value == notification.notificationType } ?: return
        val canDeleteLocal = type == COMMENT || type == SUBSCRIPTION
        val canUnsubscribeActivity =
            notificationType == NotificationType.ACTIVITY_REPLY_SUBSCRIBED && notification.activityId != null

        if (!canDeleteLocal && !canUnsubscribeActivity) return

        val context = binding.root.context
        context.customAlertDialog().apply {
            if (canDeleteLocal) {
                setTitle(R.string.delete)
            } else {
                setTitle(R.string.activity_subscription)
            }
            setMessage(ActivityItemBuilder.getContent(context, notification))
            if (canDeleteLocal) {
                setPosButton(R.string.yes) {
                    if (type == COMMENT) {
                        val list = PrefManager.getNullableVal<List<CommentStore>>(
                            PrefName.CommentNotificationStore,
                            null
                        ) ?: listOf()
                        val newList = list.filter { it.commentId != notification.commentId }
                        PrefManager.setVal(PrefName.CommentNotificationStore, newList)
                        parentAdapter.remove(this@NotificationItem)
                    } else if (type == SUBSCRIPTION) {
                        val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
                            PrefName.SubscriptionNotificationStore,
                            null
                        ) ?: listOf()
                        val newList =
                            list.filter { (it.time / 1000L).toInt() != notification.createdAt }
                        PrefManager.setVal(PrefName.SubscriptionNotificationStore, newList)
                        parentAdapter.remove(this@NotificationItem)
                    }
                }
            }
            if (canUnsubscribeActivity) {
                val unsubscribeAction = {
                    val activityId = notification.activityId
                    if (activityId == null) {
                        snackString(context.getString(R.string.activity_unsubscribe_failed))
                    } else {
                        val lifecycleOwner = binding.root.findViewTreeLifecycleOwner()
                        if (lifecycleOwner == null) {
                            snackString(context.getString(R.string.activity_unsubscribe_unavailable))
                        } else {
                            lifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                                val success = runCatching {
                                    Anilist.mutation.toggleActivitySubscription(
                                        activityId,
                                        false
                                    )
                                }.onFailure {
                                    Logger.log("Failed to unsubscribe from activity: ${it.message}")
                                }.getOrDefault(false)
                                withContext(Dispatchers.Main) {
                                    if (success) {
                                        snackString(context.getString(R.string.activity_unsubscribed))
                                    } else {
                                        snackString(context.getString(R.string.activity_unsubscribe_failed))
                                    }
                                }
                            }
                        }
                    }
                }
                if (canDeleteLocal) {
                    setNeutralButton(R.string.unsubscribe) { unsubscribeAction() }
                } else {
                    setPosButton(R.string.unsubscribe) { unsubscribeAction() }
                }
            }
            setNegButton(R.string.no)
            show()
        }
    }

    override fun getLayout(): Int = R.layout.item_notification

    override fun initializeViewBinding(view: View): ItemNotificationBinding =
        ItemNotificationBinding.bind(view)

    private fun getNotificationTypeIcon(notificationType: NotificationType?): Int {
        return when (notificationType) {
            NotificationType.ACTIVITY_LIKE,
            NotificationType.ACTIVITY_REPLY_LIKE,
            NotificationType.THREAD_LIKE,
            NotificationType.THREAD_COMMENT_LIKE -> R.drawable.ic_round_favorite_24

            NotificationType.ACTIVITY_REPLY,
            NotificationType.THREAD_COMMENT_REPLY,
            NotificationType.COMMENT_REPLY -> R.drawable.ic_round_reply_24

            NotificationType.ACTIVITY_MESSAGE -> R.drawable.ic_round_mail_24

            NotificationType.FOLLOWING,
            NotificationType.FOLLOW_REQUEST,
            NotificationType.FOLLOW_REQUEST_ACCEPTED -> R.drawable.ic_round_person_24

            NotificationType.ACTIVITY_MENTION,
            NotificationType.THREAD_COMMENT_MENTION -> R.drawable.ic_round_comment_24

            NotificationType.AIRING,
            NotificationType.SUBSCRIPTION,
            NotificationType.THREAD_SUBSCRIBED,
            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> R.drawable.ic_round_notifications_active_24

            NotificationType.RELATED_MEDIA_ADDITION ->
                if (notification.media?.type?.name == "MANGA") {
                    R.drawable.ic_round_import_contacts_24
                } else {
                    R.drawable.ic_round_play_arrow_24
                }

            NotificationType.MEDIA_DATA_CHANGE,
            NotificationType.MEDIA_MERGE -> R.drawable.ic_round_notifications_none_24

            NotificationType.MEDIA_DELETION -> R.drawable.ic_round_delete_24

            NotificationType.COMMENT_WARNING,
            NotificationType.DANTOTSU_UPDATE -> R.drawable.ic_round_notifications_active_24

            null -> R.drawable.ic_round_notifications_none_24
        }
    }

    private fun bindArtwork(
        user: Boolean = false,
        commentNotification: Boolean = false,
        newRelease: Boolean = false,
        deletedMedia: Boolean = false,
    ) {
        val bannerUrl = when {
            deletedMedia -> null
            newRelease -> notification.banner ?: notification.image
            user -> notification.user?.bannerImage ?: notification.user?.avatar?.medium
            else -> notification.media?.bannerImage ?: notification.media?.coverImage?.large
        }

        if (!bannerUrl.isNullOrBlank()) {
            binding.notificationBannerImage.isVisible = true
            blurImage(binding.notificationBannerImage, bannerUrl)
        } else {
            binding.notificationBannerImage.setImageDrawable(null)
            binding.notificationBannerImage.isVisible = false
        }

        val surfaceColor = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorSurfaceContainer,
        )
        val isRtl = binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        binding.notificationScrim.background = NotificationScrim.createDrawable(surfaceColor, isRtl)

        // Reset recycled avatar properties cleanly before binding.
        binding.notificationCoverUser.scaleX = 1f
        binding.notificationCoverUser.scaleY = 1f
        binding.notificationCoverUser.setPadding(0, 0, 0, 0)
        ImageViewCompat.setImageTintList(binding.notificationCoverUser, null)

        when {
            deletedMedia -> {
                binding.notificationCoverContainer.isVisible = false
                binding.notificationCoverUserContainer.isVisible = true
                val iconPad = 12.toPx
                binding.notificationCoverUser.setPadding(iconPad, iconPad, iconPad, iconPad)
                binding.notificationCoverUser.setImageResource(R.drawable.ic_round_movie_filter_24)
                val variantColor = MaterialColors.getColor(
                    binding.root,
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                )
                ImageViewCompat.setImageTintList(
                    binding.notificationCoverUser,
                    ColorStateList.valueOf(variantColor),
                )
            }

            user -> {
                binding.notificationCoverContainer.isVisible = false
                binding.notificationCoverUserContainer.isVisible = true
                if (commentNotification) {
                    binding.notificationCoverUser.setImageResource(R.drawable.ic_dantotsu_round)
                    binding.notificationCoverUser.scaleX = 1.4f
                    binding.notificationCoverUser.scaleY = 1.4f
                } else {
                    binding.notificationCoverUser.loadImage(notification.user?.avatar?.large)
                }
            }

            else -> {
                binding.notificationCoverUserContainer.isVisible = false
                binding.notificationCoverContainer.isVisible = true
                val coverUrl = if (newRelease) notification.image else notification.media?.coverImage?.large
                binding.notificationCover.loadImage(coverUrl)
            }
        }
    }

    private fun setBinding() {
        val context = binding.root.context
        val notificationType = NotificationType.entries.find {
            it.value == notification.notificationType
        }
        val primaryColor = MaterialColors.getColor(
            binding.root,
            androidx.appcompat.R.attr.colorPrimary,
        )
        binding.notificationText.text =
            ActivityItemBuilder.getStyledContent(context, notification, primaryColor)
        binding.notificationDate.text =
            ActivityItemBuilder.getDateTime(context, notification.createdAt)
        binding.notificationTypeIcon.setImageResource(getNotificationTypeIcon(notificationType))

        binding.notificationCard.setOnClickListener(null)
        binding.notificationCoverUserContainer.setOnClickListener(null)
        binding.notificationCoverUserContainer.isClickable = false
        binding.notificationCoverContainer.setOnClickListener(null)
        binding.notificationCoverContainer.isClickable = false

        fun bindUserAvatarClick() {
            binding.notificationCoverUserContainer.isClickable = true
            binding.notificationCoverUserContainer.setOnClickListener {
                clickCallback(notification.user?.id ?: 0, null, NotificationClickType.USER)
            }
        }

        when (notificationType) {
            NotificationType.ACTIVITY_MESSAGE,
            NotificationType.ACTIVITY_REPLY,
            NotificationType.ACTIVITY_MENTION,
            NotificationType.ACTIVITY_LIKE,
            NotificationType.ACTIVITY_REPLY_LIKE,
            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> {
                bindArtwork(user = true)
                bindUserAvatarClick()
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.activityId ?: 0, null, NotificationClickType.ACTIVITY)
                }
            }

            NotificationType.FOLLOWING,
            NotificationType.FOLLOW_REQUEST,
            NotificationType.FOLLOW_REQUEST_ACCEPTED -> {
                bindArtwork(user = true)
                bindUserAvatarClick()
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.userId ?: 0, null, NotificationClickType.USER)
                }
            }

            NotificationType.THREAD_COMMENT_MENTION,
            NotificationType.THREAD_SUBSCRIBED,
            NotificationType.THREAD_COMMENT_REPLY -> {
                bindArtwork(user = true)
                bindUserAvatarClick()
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.user?.id ?: 0, null, NotificationClickType.USER)
                }
            }

            NotificationType.THREAD_LIKE -> {
                bindArtwork(user = true)
                bindUserAvatarClick()
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.thread?.id ?: 0, null, NotificationClickType.THREAD)
                }
            }

            NotificationType.THREAD_COMMENT_LIKE -> {
                bindArtwork(user = true)
                bindUserAvatarClick()
                binding.notificationCard.setOnClickListener {
                    clickCallback(
                        notification.thread?.id ?: 0,
                        notification.commentId,
                        NotificationClickType.THREAD,
                    )
                }
            }

            NotificationType.AIRING,
            NotificationType.RELATED_MEDIA_ADDITION,
            NotificationType.MEDIA_DATA_CHANGE,
            NotificationType.MEDIA_MERGE -> {
                bindArtwork()
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.media?.id ?: 0, null, NotificationClickType.MEDIA)
                }
            }

            NotificationType.MEDIA_DELETION -> {
                bindArtwork(deletedMedia = true)
            }

            NotificationType.COMMENT_REPLY,
            NotificationType.COMMENT_WARNING -> {
                bindArtwork(user = true, commentNotification = true)
                if (notification.commentId != null && notification.mediaId != null) {
                    binding.notificationCard.setOnClickListener {
                        clickCallback(
                            notification.mediaId,
                            notification.commentId,
                            NotificationClickType.COMMENT,
                        )
                    }
                }
            }

            NotificationType.DANTOTSU_UPDATE,
            null -> {
                bindArtwork(user = true)
            }

            NotificationType.SUBSCRIPTION -> {
                bindArtwork(newRelease = true)
                binding.notificationCard.setOnClickListener {
                    clickCallback(notification.mediaId ?: 0, null, NotificationClickType.MEDIA)
                }
            }
        }

        binding.notificationCoverUserContainer.setOnLongClickListener {
            dialog()
            true
        }
        binding.notificationCard.setOnLongClickListener {
            dialog()
            true
        }
    }
}
