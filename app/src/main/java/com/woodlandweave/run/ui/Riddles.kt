package com.woodlandweave.run.ui

import kotlin.random.Random

/**
 * The riddles under the menu (bottom left, faint): the exact name of a real phenomenon, a colon, and half a sentence to a sentence
 * of puzzle in the voice of the game, in the manner of the one-line mode descriptions. The name is never repeated in the riddle.
 * The same list is in README.md ("What the forest whispers"): keep the two in step.
 */
object Riddles {
    val all: List<Pair<String, String>> = listOf(
        "Déjà vu" to "You swear you have stood on this very spot, yet the memory will not come, however hard you reach for it.",
        "Claustrophobia" to "The sky is still up there somewhere, but the walls lean closer and every way out is the same wall.",
        "Paradox" to "You can see it standing right there, and it could not possibly be.",
        "Fugue state" to "You arrived running, and no one can tell you from where.",
        "Pareidolia" to "The trunks have eyes tonight, and the forest looks back.",
        "Apophenia" to "A message in the fog, a pattern in the bark, and not one of them meant for you.",
        "Liminal space" to "A place made for passing through, that has quietly forgotten where it was going.",
        "Jamais vu" to "Every tree is familiar, every word is known, and still none of it is yours.",
        "Uncanny valley" to "Almost right is the worst kind of wrong.",
        "Ouroboros" to "Follow it far enough and you find it was following you.",
        "Nyctophobia" to "The dark is only the absence of light, so why does it feel like it is breathing?",
        "Hypnagogia" to "Between waking and sleep, the trunks lean in and whisper in your own voice.",
        "Will-o'-the-wisp" to "A small light that leads travellers on, and never once says where.",
        "Vertigo" to "The ground is exactly where it always was; only you have forgotten how to trust it.",
        "Mirage" to "It shines brightest exactly where nothing is.",
        "Anemoia" to "You miss a forest you have never walked.",
        "Doppelgänger" to "Something behind you keeps your pace, and perhaps your face.",
        "Chronostasis" to "One heartbeat lasts too long, in a world that has not noticed.",
    )

    fun line(r: Pair<String, String>): String = r.first + ": " + r.second
}

/**
 * Hands the riddles out in a shuffled order, none twice before all have been shown, and never the same one twice in a row across a reshuffle.
 * Lives as long as the app does, so every time the menu comes back (a new start, a fall) it is a different one.
 */
class RiddleDeck(private val rnd: Random = Random.Default, private val pool: List<Pair<String, String>> = Riddles.all) {
    private var order: List<Pair<String, String>> = emptyList()
    private var pos = 0
    private var lastShown: Pair<String, String>? = null

    fun next(): Pair<String, String> {
        if (pos >= order.size) {
            var fresh = pool.shuffled(rnd)
            if (pool.size > 1 && fresh.first() == lastShown) fresh = fresh.drop(1) + fresh.first()
            order = fresh; pos = 0
        }
        return order[pos++].also { lastShown = it }
    }

    companion object {
        val shared = RiddleDeck()
    }
}
