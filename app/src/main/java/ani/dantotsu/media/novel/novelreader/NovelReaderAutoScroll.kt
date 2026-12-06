package ani.dantotsu.media.novel.novelreader

import android.view.View
import ani.dantotsu.media.ReaderAutoScroll

class NovelReaderAutoScroll : ReaderAutoScroll() {
    override fun canStart(): Boolean = true

    fun attach(view: View?, customConsumer: ((Int) -> Unit)? = null) {
        attachConsumer { pixels ->
            customConsumer?.invoke(pixels) ?: view?.scrollBy(0, pixels)
        }
    }
}
