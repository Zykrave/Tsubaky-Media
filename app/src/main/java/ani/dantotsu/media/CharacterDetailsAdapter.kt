package ani.dantotsu.media

import android.app.Activity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemCharacterDetailsBinding

class CharacterDetailsAdapter(private val character: Character, private val activity: Activity) :
    RecyclerView.Adapter<CharacterDetailsAdapter.GenreViewHolder>() {

    private var descExpanded = false

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GenreViewHolder {
        val binding =
            ItemCharacterDetailsBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return GenreViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GenreViewHolder, position: Int) {
        val binding = holder.binding
        val ctx = binding.root.context

        val structuredFacts = buildList {
            character.age?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let {
                add(BioFact(ctx.getString(R.string.age), it))
            }
            character.dateOfBirth?.toStringOrEmpty()?.takeIf { it.isNotBlank() && it != "??" }?.let {
                add(BioFact(ctx.getString(R.string.birthday), it))
            }
            character.gender?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let { gender ->
                val localized = when (gender) {
                    ctx.getString(R.string.male) -> ctx.getString(R.string.male)
                    ctx.getString(R.string.female) -> ctx.getString(R.string.female)
                    else -> gender
                }
                add(BioFact(ctx.getString(R.string.gender), localized))
            }
            character.bloodType?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let {
                add(BioFact(ctx.getString(R.string.blood_type), it))
            }
            character.height?.takeIf { it.isNotBlank() }?.let {
                add(BioFact(ctx.getString(R.string.height), it))
            }
        }

        val parsed = AnilistBioParser.parse(structuredFacts, character.description)
        val bodyWithEasterEgg = if (character.id == 4004) {
            val gif = "![za wardo](https://media1.tenor.com/m/_z1tmCJnL2wAAAAd/za-warudo.gif)"
            if (parsed.body.isNotBlank()) "$gif\n\n${parsed.body}" else gif
        } else {
            parsed.body
        }

        AnilistBioBinder.bind(
            activity = activity,
            factsContainer = binding.characterFactsContainer,
            descHeading = binding.characterDescTitle,
            descView = binding.characterDesc,
            toggleView = binding.characterDescToggle,
            bio = parsed.copy(body = bodyWithEasterEgg),
            initialExpanded = descExpanded,
            onExpandedChanged = { descExpanded = it },
        )

        val voiceActors = character.voiceActor ?: arrayListOf()
        binding.voiceActorContainer.isVisible = voiceActors.isNotEmpty()
        if (voiceActors.isNotEmpty()) {
            binding.voiceActorRecycler.adapter = AuthorAdapter(voiceActors)
            binding.voiceActorRecycler.layoutManager = LinearLayoutManager(
                activity, LinearLayoutManager.HORIZONTAL, false
            )
        }

        binding.characterRolesTitle.isVisible = !character.roles.isNullOrEmpty()
    }

    override fun getItemCount(): Int = 1

    inner class GenreViewHolder(val binding: ItemCharacterDetailsBinding) :
        RecyclerView.ViewHolder(binding.root)
}
