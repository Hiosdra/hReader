package com.hiosdra.hreader.adapter.tts.pronunciation

internal object PortugueseSounds : LanguageSounds {
    override val common = (
            "de=ʤy a=a e=i o=ʊ as=as os=ʊs da=da das=das do=dʊ dos=dʊs que=ky são=sɐ\u0303ʊ\u0303 é=ɛ para=paɾæ " +
            "uma=umæ um=u\u0303ŋ no=nʊ na=na nos=nʊs nas=nas em=Aŋ com=koŋ como=komʊ por=poɾ se=sy à=aː às=aːs " +
            "ao=W aos=Ws ser=seɾ foi=foɪ não=nɐ\u0303ʊ\u0303 ou=O este=esʧy esta=ɛstæ esse=esy essa=ɛsæ sua=suæ " +
            "suas=suæs seu=seʊ seus=seʊs era=ɛɾæ está=esta estão=estɐ\u0303ʊ\u0303 foram=foɾɐ\u0303ʊ\u0303 tem=tAŋ " +
            "têm=tAŋ onde=oŋʤy mas=mas até=atɛ pela=pelæ pelo=pelʊ num=nu\u0303ŋ numa=numæ me=my te=ʧy lhe=ʎy " +
            "também=tɐ\u0303mbˈAŋ muito=mwˈiŋtʊ muita=mwˈiŋtæ muitos=mwˈiŋtʊs muitas=mwˈiŋtæs dois=dˈoɪs " +
            "ruas=xˈuæs rua=xˈuæ"
        ).pronounced()
    private val stressedBeforeLast = Regex("(?:[aeo]s?|[ae]m|ens)$")
    private val replacements = listOf("tʃ" to "ʧ", "dʒ" to "ʤ")
    private val nasalVowels = listOf(
        "ɐ\u0303w\u0303" to "ɐ\u0303ʊ\u0303", "ɐ\u0303j\u0303" to "ɐ\u0303j", "o\u0303j\u0303" to "o\u0303ʝ", "e\u0303j\u0303" to "Aŋ",
        "e\u0303" to "Aŋ", "o\u0303ʝ" to "OJ", "o\u0303" to "oŋ", "OJ" to "o\u0303j", "i\u0303" to "iŋ", "u\u0303" to "u\u0303ŋ",
        "w\u0303" to "w", "j\u0303" to "j"
    )
    private val nasalA = Regex("ɐ\u0303(?![ʊjmnɲŋ])")
    private const val ACCENTED = "áéíóúâêô"
    private const val VOWEL_LETTERS = "aeiouáéíóúâêôãõàü"
    private const val VOWELS = "aeiouɛɔɐɪʊæAIWOYy"

    override fun spoken(word: String, sounds: String): String {
        val symbols = sounds.replaceAll(replacements)
        return finish(symbols.stressedFromEnd(stressedVowel(word)))
    }

    override fun linked(word: String, spoken: String, next: String): String =
        if (spoken.endsWith('s') && next.first() in VOWEL_LETTERS) "${spoken.dropLast(1)}z" else spoken

    private fun stressedVowel(word: String): Int {
        val accent = word.indexOfLast { it in ACCENTED }
        return when {
            accent >= 0 -> 1 + syllablesAfter(word, accent)
            word.any { it in "ãõ" } -> 1
            stressedBeforeLast.containsMatchIn(word) -> 2
            else -> 1
        }
    }

    private fun syllablesAfter(word: String, accent: Int): Int = (accent + 1..word.lastIndex).count { index ->
        val letter = word[index]
        val touchesVowel = word[index - 1] in VOWEL_LETTERS || word.getOrNull(index + 1)?.let { it in VOWEL_LETTERS } == true
        letter in VOWEL_LETTERS && !(letter in "iu" && touchesVowel)
    }

    private fun finish(sounds: String): String {
        val symbols = nasalA.replace(sounds.replaceAll(nasalVowels), "ɐ̃ŋ").withDiphthongs()
        return symbols.mapIndexed { index, symbol ->
            val previous = symbols.getOrNull(index - 1)
            val next = symbols.getOrNull(index + 1)
            val isLast = next == null || next == 's' && index + 1 == symbols.lastIndex
            when {
                symbol == 'ʁ' && index > 0 && next == null -> 'ɾ'
                symbol == 'ʁ' && index > 0 && next != null && next !in VOWELS && next != STRESS -> 'ɾ'
                symbol == 'ʁ' -> 'x'
                symbol == 'ɾ' && previous != null && previous !in VOWELS && previous != STRESS -> 'r'
                previous == STRESS || symbols.length == 1 -> if (symbol == 'ɐ' && next != NASAL) 'æ' else symbol
                symbol == 'ɐ' && next != NASAL -> 'æ'
                symbol == 'u' && isLast -> 'ʊ'
                symbol == 'i' && isLast -> 'y'
                else -> symbol
            }
        }.joinToString("")
    }

    private const val NASAL = '\u0303'
}
