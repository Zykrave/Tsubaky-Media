package ani.dantotsu.media

import android.content.Intent
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.currActivity
import ani.dantotsu.databinding.ItemGenreBinding
import ani.dantotsu.loadImage
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class GenreAdapter(
    private val type: String,
    private val big: Boolean = false,
    // set when the tiles sit inside search: filter in place instead of opening another search
    var onPick: ((String) -> Unit)? = null,
) : RecyclerView.Adapter<GenreAdapter.GenreViewHolder>() {
    var genres = mutableMapOf<String, String>()
    var pos = arrayListOf<String>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GenreViewHolder {
        val binding = ItemGenreBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        if (big) {
            binding.genreCard.updateLayoutParams { height = 72f.px }
            binding.genreAccent.isVisible = true
            binding.genreTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        return GenreViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GenreViewHolder, position: Int) {
        val binding = holder.binding
        if (pos.size > position) {
            val genre = genres[pos[position]]
            binding.genreTitle.text = pos[position]
            binding.genreImage.loadImage(genre)
        }
    }

    override fun getItemCount(): Int = genres.size
    inner class GenreViewHolder(val binding: ItemGenreBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val picked = pos.getOrNull(bindingAdapterPosition) ?: return@setOnClickListener
                onPick?.let { return@setOnClickListener it(picked) }
                ContextCompat.startActivity(
                    itemView.context,
                    Intent(itemView.context, SearchActivity::class.java)
                        .putExtra("type", type)
                        .putExtra("genre", pos[bindingAdapterPosition])
                        .putExtra("sortBy", Anilist.sortBy[2])
                        .putExtra("search", true)
                        .also {
                            if (pos[bindingAdapterPosition].lowercase() == "hentai") {
                                if (!PrefManager.getVal<Boolean>(PrefName.AdultOnly)) Toast.makeText(
                                    itemView.context,
                                    currActivity()?.getString(R.string.content_18),
                                    Toast.LENGTH_SHORT
                                ).show()
                                it.putExtra("hentai", true)
                            }
                        },
                    null
                )
            }
        }
    }

    fun addGenre(genre: Pair<String, String>) {
        genres[genre.first] = genre.second
        pos.add(genre.first)
        notifyItemInserted(pos.size - 1)
    }
}