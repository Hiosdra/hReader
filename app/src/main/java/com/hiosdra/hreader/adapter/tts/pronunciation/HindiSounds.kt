package com.hiosdra.hreader.adapter.tts.pronunciation

internal object HindiSounds : LanguageSounds {
    private val replacements = listOf(
        "tʃ" to "c", "dʒ" to "ɟ", "ɦ" to "h", "ʱ" to "ʰ", "ɽ" to "r", "ᵊ" to "ə", "ʊ\u0303ː" to "ʊ\u0303", "o\u0303ː" to "o\u0303", "e\u0303ː" to "e\u0303"
    )
    override val common = (
            "का=kaː की=ki के=keː को=koː है=hɛː हैं=hɛ\u0303 में=me\u0303ː से=seː और=ɔːɾ यह=jəh ये=jeː वह=ʋəh " +
            "था=tʰaː थे=tʰeː थी=tʰi थीं=tʰi\u0303 तक=tək रहा=ɾəhaː रही=ɾəhi रहे=ɾəheː पर=pəɾ ने=neː भी=bʰi कि=kɪ " +
            "तो=toː ही=hi इस=ɪs उस=ʊs"
        ).pronounced()
    private val nasalBeforeNasal = Regex("\u0303(ː?)(?=[mnɳɲŋ])")
    private val finalLongI = Regex("iː$")
    private const val VOWELS = "aeiouɛɔəɪʊ"
    private const val LENGTH_AND_NASAL = "ː\u0303"

    override fun spoken(word: String, sounds: String): String {
        val symbols = finalLongI.replace(nasalBeforeNasal.replace(sounds.replaceAll(replacements), "$1"), "i")
        val position = stressedPosition(symbols) ?: return symbols
        val vowel = if (symbols[position] == 'ə') "ʌ" else symbols[position].toString()
        return symbols.replaceRange(position, position + 1, "$STRESS$vowel")
    }

    private fun stressedPosition(sounds: String): Int? {
        val vowels = sounds.indices.filter { sounds[it] in VOWELS }
        return vowels.filterIndexed { index, position -> isHeavy(sounds, position, vowels.getOrNull(index + 1)) }.lastOrNull()
            ?: vowels.firstOrNull()
    }

    private fun isHeavy(sounds: String, start: Int, next: Int?): Boolean {
        val rest = sounds.substring(start + 1, next ?: sounds.length)
        val isLong = 'ː' in rest || sounds[start] in "eo"
        val consonants = rest.count { it !in LENGTH_AND_NASAL && it != 'ʰ' }
        return if (next == null) consonants > 1 || isLong && consonants == 1 else isLong || consonants > 1
    }
}
