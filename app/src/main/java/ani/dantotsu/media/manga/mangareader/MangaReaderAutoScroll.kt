package ani.dantotsu.media.manga.mangareader

import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.media.ReaderAutoScroll
import ani.dantotsu.settings.CurrentReaderSettings

class MangaReaderAutoScroll : ReaderAutoScroll() {
    fun attach(rv: RecyclerView, dir: CurrentReaderSettings.Directions) {
        attachConsumer { pixels ->
            when (dir) {
                CurrentReaderSettings.Directions.TOP_TO_BOTTOM -> rv.scrollBy(0, pixels)
                CurrentReaderSettings.Directions.BOTTOM_TO_TOP -> rv.scrollBy(0, -pixels)
                CurrentReaderSettings.Directions.LEFT_TO_RIGHT -> rv.scrollBy(pixels, 0)
                CurrentReaderSettings.Directions.RIGHT_TO_LEFT -> rv.scrollBy(-pixels, 0)
            }
        }
    }
}
