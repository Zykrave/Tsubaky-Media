package ani.dantotsu.media

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.databinding.ActivityReviewViewBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.openImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReviewViewActivity : AppCompatActivity() {
    private lateinit var binding: ActivityReviewViewBinding
    private lateinit var review: Query.Review

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityReviewViewBinding.inflate(layoutInflater)
        binding.reviewAppBar.updatePadding(top = statusBarHeight)
        binding.reviewScrollView.updatePadding(bottom = binding.reviewScrollView.paddingBottom + navBarHeight)
        setContentView(binding.root)

        binding.reviewBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        @Suppress("DEPRECATION")
        val loaded = intent.getSerializableExtra("review") as? Query.Review
        if (loaded == null) {
            finish()
            return
        }
        review = loaded

        binding.userName.text = review.user?.name
        binding.userAvatar.loadImage(review.user?.avatar?.medium)
        binding.userTime.text = ActivityItemBuilder.getDateTime(review.createdAt)
        binding.reviewScore.text = formatReviewScore(review.score)

        val summaryText = review.summary.trim()
        binding.reviewSummary.isVisible = summaryText.isNotEmpty()
        binding.reviewSummary.text = summaryText

        val isOwnReview = review.user?.id == Anilist.userid
        if (isOwnReview) {
            binding.reviewEdit.visibility = View.VISIBLE
            binding.reviewEdit.setOnClickListener {
                startActivity(
                    Intent(this, ani.dantotsu.util.ActivityMarkdownCreator::class.java).apply {
                        putExtra("type", "review")
                        putExtra("edit", review.id)
                        putExtra("mediaId", review.mediaId)
                        putExtra("summary", review.summary)
                        putExtra("score", review.score)
                        putExtra("private", review.private)
                        putExtra("other", review.body)
                    }
                )
                finish()
            }

            binding.reviewDelete.visibility = View.VISIBLE
            binding.reviewDelete.setOnClickListener {
                customAlertDialog().apply {
                    setTitle(R.string.delete)
                    setMessage(getString(R.string.delete_review_confirm))
                    setPosButton(R.string.delete) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            val success = Anilist.mutation.deleteReview(review.id)
                            withContext(Dispatchers.Main) {
                                if (success) {
                                    toast("Review deleted")
                                    finish()
                                } else {
                                    toast(getString(R.string.delete_fail))
                                }
                            }
                        }
                    }
                    setNegButton(R.string.cancel)
                    show()
                }
            }
        }

        binding.userContainer.setOnClickListener {
            startActivity(
                Intent(this, ProfileActivity::class.java)
                    .putExtra("userId", review.user?.id)
            )
        }
        binding.userAvatar.openImage(
            binding.root.context.getString(R.string.avatar, review.user?.name),
            review.user?.avatar?.medium ?: ""
        )
        binding.userAvatar.setOnClickListener {
            startActivity(
                Intent(this, ProfileActivity::class.java)
                    .putExtra("userId", review.user?.id)
            )
        }

        val markwon = buildMarkwon(this, userInputContent = false, anilist = true)
        binding.reviewBody.movementMethod = LinkMovementMethod.getInstance()
        markwon.setMarkdown(binding.reviewBody, review.body)

        userVote(review.userRating)
        enableVote()
        binding.voteCount.text = review.rating.toString()
        binding.voteText.text = getString(
            R.string.vote_out_of_total,
            review.rating.toString(),
            review.ratingAmount.toString()
        )
    }

    private fun userVote(type: String) {
        val selectedTint = ColorStateList.valueOf(getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        val unselectedTint = ColorStateList.valueOf(
            getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
        when (type) {
            "UP_VOTE" -> {
                binding.upvote.setIconResource(R.drawable.ic_round_upvote_active_24)
                binding.downvote.setIconResource(R.drawable.ic_round_upvote_inactive_24)
                binding.upvote.iconTint = selectedTint
                binding.downvote.iconTint = unselectedTint
            }

            "DOWN_VOTE" -> {
                binding.upvote.setIconResource(R.drawable.ic_round_upvote_inactive_24)
                binding.downvote.setIconResource(R.drawable.ic_round_upvote_active_24)
                binding.upvote.iconTint = unselectedTint
                binding.downvote.iconTint = selectedTint
            }

            else -> {
                binding.upvote.setIconResource(R.drawable.ic_round_upvote_inactive_24)
                binding.downvote.setIconResource(R.drawable.ic_round_upvote_inactive_24)
                binding.upvote.iconTint = unselectedTint
                binding.downvote.iconTint = unselectedTint
            }
        }
    }

    private fun rateReview(rating: String) {
        disableVote()
        lifecycleScope.launch {
            val result = Anilist.mutation.rateReview(review.id, rating)
            if (result != null) {
                withContext(Dispatchers.Main) {
                    val res = result.data.rateReview
                    review.rating = res.rating
                    review.ratingAmount = res.ratingAmount
                    review.userRating = res.userRating
                    userVote(review.userRating)
                    binding.voteCount.text = review.rating.toString()
                    binding.voteText.text = getString(
                        R.string.vote_out_of_total,
                        review.rating.toString(),
                        review.ratingAmount.toString()
                    )
                    enableVote()
                }
            } else {
                withContext(Dispatchers.Main) {
                    toast(
                        getString(R.string.error_message, "response is null")
                    )
                    enableVote()
                }
            }
        }
    }

    private fun disableVote() {
        binding.upvote.setOnClickListener(null)
        binding.downvote.setOnClickListener(null)
        binding.upvote.isEnabled = false
        binding.downvote.isEnabled = false
    }

    private fun enableVote() {
        binding.upvote.setOnClickListener {
            if (review.userRating == "UP_VOTE") {
                rateReview("NO_VOTE")
            } else {
                rateReview("UP_VOTE")
            }
            disableVote()
        }
        binding.downvote.setOnClickListener {
            if (review.userRating == "DOWN_VOTE") {
                rateReview("NO_VOTE")
            } else {
                rateReview("DOWN_VOTE")
            }
            disableVote()
        }
        binding.upvote.isEnabled = true
        binding.downvote.isEnabled = true
    }
}
