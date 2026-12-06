package ani.dantotsu.media.manga.mangareader

import android.animation.ObjectAnimator
import android.content.res.Resources.getSystem
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChapterTransitionBinding
import ani.dantotsu.databinding.ItemImageBinding
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Directions.LEFT_TO_RIGHT
import ani.dantotsu.settings.CurrentReaderSettings.Directions.RIGHT_TO_LEFT
import ani.dantotsu.settings.CurrentReaderSettings.Layouts.PAGED
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

open class ImageAdapter(
    activity: MangaReaderActivity,
    chapter: MangaChapter,
    nextChapter: MangaChapter? = null,
    prevChapter: MangaChapter? = null
) : BaseImageAdapter(activity, chapter) {

    init {
        buildInitialItems(chapter, nextChapter, prevChapter)
    }

    protected open fun buildChapterItems(chap: MangaChapter, allowReverse: Boolean = false): List<ReaderItem> {
        val chapImages = if (allowReverse && settings.layout == PAGED &&
            settings.direction == CurrentReaderSettings.Directions.BOTTOM_TO_TOP
        ) {
            chap.images().reversed()
        } else {
            chap.images()
        }
        val totalPages = chapImages.size
        return chapImages.mapIndexed { index, image ->
            ReaderItem.Page(image, chap, index + 1, totalPages)
        }
    }

    private fun pageItemChapter(item: ReaderItem?): MangaChapter? = when (item) {
        is ReaderItem.Page -> item.chapter
        is ReaderItem.DualPage -> item.chapter
        else -> null
    }

    protected open fun buildInitialItems(chap: MangaChapter, nextChap: MangaChapter?, prevChap: MangaChapter? = null) {
        items.clear()
        if (hasTransition() && settings.layout != PAGED) {
            items.add(ReaderItem.Transition(chap, prevChap, isLoading = false, isPrevious = true))
        }
        items.addAll(buildChapterItems(chap, allowReverse = true))

        if (hasTransition()) {
            val isLoading = nextChap != null && nextChap.images().isEmpty()
            items.add(ReaderItem.Transition(chap, nextChap, isLoading = isLoading, isPrevious = false))
            if (nextChap != null && nextChap.images().isNotEmpty()) {
                items.addAll(buildChapterItems(nextChap))
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_TRANSITION) {
            val binding = ItemChapterTransitionBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            TransitionViewHolder(binding)
        } else {
            val binding = ItemImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            ImageViewHolder(binding)
        }
    }

    inner class ImageViewHolder(binding: ItemImageBinding) : RecyclerView.ViewHolder(binding.root)

    open suspend fun loadBitmap(position: Int, parent: View): Bitmap? {
        val pageItem = items.getOrNull(position) as? ReaderItem.Page ?: return null
        val link = pageItem.image.url
        if (link.url.isEmpty()) return null

        val transforms = mutableListOf<BitmapTransformation>()
        val parserTransformation = activity.getTransformation(pageItem.image)

        if (parserTransformation != null) transforms.add(parserTransformation)
        if (settings.cropBorders) {
            transforms.add(RemoveBordersTransformation(true, settings.cropBorderThreshold))
            transforms.add(RemoveBordersTransformation(false, settings.cropBorderThreshold))
        }

        return activity.loadBitmap(link, transforms)
    }

    override suspend fun loadImage(position: Int, parent: View): Boolean {
        val imageView = parent.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
            ?: return false
        val progress = parent.findViewById<View>(R.id.imgProgProgress) ?: return false

        val error = parent.findViewById<View>(R.id.imgProgError)

        parent.setTag(R.id.imgProgImageNoGestures, null)
        imageView.recycle()
        imageView.visibility = View.GONE
        error?.visibility = View.GONE
        progress.visibility = View.VISIBLE

        var bitmap = loadBitmap(position, parent)
        if (bitmap == null) {
            delay(350)
            bitmap = loadBitmap(position, parent)
        }
        if (bitmap == null) {
            // Network error, unreadable format or out of memory: stop the
            // spinner and offer a retry instead of spinning forever.
            if (currentCoroutineContext().isActive && error != null) {
                progress.visibility = View.GONE
                error.visibility = View.VISIBLE
                // Rebinding goes through onBindViewHolder, which owns the load
                // job. Look the item up again: prepends shift positions.
                val failedItem = items.getOrNull(position)
                parent.findViewById<View>(R.id.imgProgRetry)?.setOnClickListener {
                    val current = items.indexOf(failedItem)
                    if (current >= 0) notifyItemChanged(current)
                }
            }
            return false
        }

        if (!currentCoroutineContext().isActive) {
            return false
        }

        parent.setTag(R.id.imgProgImageNoGestures, bitmap)

        var sWidth = getSystem().displayMetrics.widthPixels
        var sHeight = getSystem().displayMetrics.heightPixels

        if (settings.layout != PAGED)
            parent.updateLayoutParams {
                if (settings.direction != LEFT_TO_RIGHT && settings.direction != RIGHT_TO_LEFT) {
                    sHeight =
                        if (settings.wrapImages) bitmap.height else (sWidth * bitmap.height * 1f / bitmap.width).toInt()
                    height = sHeight
                } else {
                    sWidth =
                        if (settings.wrapImages) bitmap.width else (sHeight * bitmap.width * 1f / bitmap.height).toInt()
                    width = sWidth
                }
            }

        // Apply image quality scaling when the bitmap is larger than screen and quality mode requires it.
        // FAST: skip (SSIV's own GPU bilinear is fine). BALANCED/LANCZOS: pre-scale on IO thread.
        val quality = settings.imageQuality ?: CurrentReaderSettings.ImageQuality.FAST
        if (quality != CurrentReaderSettings.ImageQuality.FAST &&
            (bitmap.width > sWidth || bitmap.height > sHeight)
        ) {
            val targetW: Int
            val targetH: Int
            val bitmapRatio = bitmap.width.toFloat() / bitmap.height
            val screenRatio = sWidth.toFloat() / sHeight
            if (bitmapRatio > screenRatio) {
                targetW = sWidth
                targetH = (sWidth / bitmapRatio).toInt().coerceAtLeast(1)
            } else {
                targetH = sHeight
                targetW = (sHeight * bitmapRatio).toInt().coerceAtLeast(1)
            }
            val scaled = withContext(Dispatchers.IO) {
                scaleBitmap(bitmap, targetW, targetH, quality)
            }
            bitmap = scaled
            if (!currentCoroutineContext().isActive) {
                return false
            }
            parent.setTag(R.id.imgProgImageNoGestures, bitmap)
        }

        imageView.visibility = View.VISIBLE
        imageView.setImage(ImageSource.cachedBitmap(bitmap))

        val parentArea = sWidth * sHeight * 1f
        val bitmapArea = bitmap.width * bitmap.height * 1f
        val scale =
            if (parentArea < bitmapArea) (bitmapArea / parentArea) else (parentArea / bitmapArea)

        imageView.maxScale = scale * 1.1f
        imageView.minScale = scale

        ObjectAnimator.ofFloat(parent, "alpha", 0f, 1f)
            .setDuration((400 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong())
            .start()
        progress.visibility = View.GONE

        return true
    }

    override fun appendChapter(nextChap: MangaChapter, afterNextChap: MangaChapter?) {
        val alreadyHas = items.any { pageItemChapter(it)?.uniqueNumber() == nextChap.uniqueNumber() }
        if (alreadyHas) return

        val chapterItems = buildChapterItems(nextChap)
        if (chapterItems.isEmpty()) return

        val transitionIndex = items.indexOfLast {
            it is ReaderItem.Transition && it.toChapter?.uniqueNumber() == nextChap.uniqueNumber()
        }

        if (transitionIndex != -1) {
            val trans = items[transitionIndex] as ReaderItem.Transition
            trans.isLoading = false
            notifyItemChanged(transitionIndex)

            val insertPos = transitionIndex + 1
            val newItems = chapterItems.toMutableList()
            if (hasTransition()) {
                val nextLoading = afterNextChap != null && afterNextChap.images().isEmpty()
                newItems.add(ReaderItem.Transition(nextChap, afterNextChap, isLoading = nextLoading))
            }
            items.addAll(insertPos, newItems)
            notifyItemRangeInserted(insertPos, newItems.size)
        } else {
            val start = items.size
            val newItems = mutableListOf<ReaderItem>()
            if (hasTransition()) {
                val prevChap = pageItemChapter(items.lastOrNull()) ?: initialChapter
                newItems.add(ReaderItem.Transition(prevChap, nextChap, isLoading = false))
            }
            newItems.addAll(chapterItems)
            if (hasTransition()) {
                val nextLoading = afterNextChap != null && afterNextChap.images().isEmpty()
                newItems.add(ReaderItem.Transition(nextChap, afterNextChap, isLoading = nextLoading))
            }
            items.addAll(newItems)
            notifyItemRangeInserted(start, newItems.size)
        }
    }

    override fun prependChapter(prevChap: MangaChapter, beforePrevChap: MangaChapter?): Int {
        val alreadyHas = items.any { pageItemChapter(it)?.uniqueNumber() == prevChap.uniqueNumber() }
        if (alreadyHas) return 0

        val chapterItems = buildChapterItems(prevChap)
        if (chapterItems.isEmpty()) return 0

        val newItems = mutableListOf<ReaderItem>()
        if (hasTransition()) {
            val prevLoading = beforePrevChap != null && beforePrevChap.images().isEmpty()
            newItems.add(ReaderItem.Transition(prevChap, beforePrevChap, isLoading = prevLoading, isPrevious = true))
        }
        newItems.addAll(chapterItems)

        val transitionIndex = items.indexOfFirst {
            it is ReaderItem.Transition && it.isPrevious && it.toChapter?.uniqueNumber() == prevChap.uniqueNumber()
        }

        return if (transitionIndex != -1) {
            val oldTrans = items[transitionIndex] as ReaderItem.Transition
            items[transitionIndex] = ReaderItem.Transition(prevChap, oldTrans.fromChapter, isLoading = false, isPrevious = false)
            items.addAll(transitionIndex, newItems)
            notifyItemRangeInserted(transitionIndex, newItems.size)
            notifyItemChanged(transitionIndex + newItems.size)
            newItems.size
        } else {
            if (hasTransition()) {
                val nextChap = pageItemChapter(items.firstOrNull()) ?: initialChapter
                newItems.add(ReaderItem.Transition(prevChap, nextChap, isLoading = false, isPrevious = false))
            }
            items.addAll(0, newItems)
            notifyItemRangeInserted(0, newItems.size)
            newItems.size
        }
    }

    open fun hasTransition(): Boolean {
        return settings.layout != PAGED || settings.alwaysShowChapterTransition
    }

    override fun isZoomed(): Boolean {
        val imageView =
            activity.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures) ?: return false
        return imageView.scale > imageView.minScale
    }

    override fun setZoom(zoom: Float) {
        val imageView =
            activity.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures) ?: return
        imageView.setScaleAndCenter(zoom, imageView.center)
    }
}
