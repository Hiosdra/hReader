package com.hiosdra.hreader.adapter.tts.pronunciation

internal object ItalianSounds : LanguageSounds {
    private val replacements = listOf(
        "ttʃ" to "ʧː", "ddʒ" to "ʤː", "tts" to "ʦ", "ddz" to "ʣ", "tʃ" to "ʧ", "dʒ" to "ʤ", "ts" to "ʦ", "dz" to "ʣ",
        "ʎʎ" to "ʎ", "ɲɲ" to "ɲ", "ʃʃ" to "ʃ", "pp" to "pː", "tt" to "tː", "kk" to "kː", "ss" to "S", "ʐ" to "r"
    )
    override val common = (
            "di=dɪ e=e ed=ed il=il la=la i=i in=in è=ɛ del=del si=sɪ che=ke della=della dei=dA degli=deʎɪ " +
            "delle=delle dello=dello un=ʊn uno=ʊno una=ʊna con=kon a=a ad=ad le=le lo=lo gli=ʎɪ per=per da=da " +
            "dal=dal dai=dI dagli=daʎɪ dalla=dalla dalle=dalle al=al ai=I alla=alla alle=alle allo=allo agli=aʎɪ " +
            "nel=nel nei=nA nella=nella nelle=nelle nello=nello negli=neʎɪ sul=sʊl sui=sʊɪ sulla=sʊlla sulle=sʊlle " +
            "non=non o=o anche=anke tra=tra fra=fra su=sʊ come=kome ha=a hanno=anno ho=ɔ se=se questo=kwesto " +
            "questa=kwesta questi=kwestɪ queste=kweste ma=ma era=ɛra sono=sono loro=lɔro sua=sʊa suo=sʊo sue=sʊe " +
            "senza=sɛnʦa chi=kɪ ci=ʧɪ ne=ne mi=mɪ ti=tɪ vi=vɪ più=pjʊ monte=mˈonte ogni=ˈoɲɪ re=rˈɛ sette=sˈɛtːe " +
            "antico=antˈiko nucleo=nˈukleo legge=lˈeʤːe roma=rˈoma"
        ).pronounced()
    override val elisions = "l=l d=d c=ʧ dell=dell nell=nell sull=sʊll all=all dall=dall un=ʊn quest=kwest quell=kwell".pronounced()
    private val stressedThirdFromEnd = Regex(
        "(?:ic(?:o|a|i|he)|[aei]bil[ei]|[aei]til[ei]|issim[oaie]|log[oaie]|graf[oaie]|metr[oi]|evol[ei]|[bcdfgptv]ol[oaie]|" +
            "[aei]rono|[aei]vano|[aeou]ssero|[aeo]ngono|[aeiou]cono|[aei]dine|[aei]dini|[aei]gine|[aei]gini|[aeiou]mini|" +
            "[aeiou]mero|[aeiou]meri|empio|[aei]neo|[aei]nea|[aei]rea|terio|teri|gono|lono|vono|cano|tano|pera|pere)$"
    )
    private const val STRESSED_ENDINGS = "àèéìíòóùú"

    override fun spoken(word: String, sounds: String): String {
        return finish(sounds.stressedFromEnd(stressedVowel(word, sounds)))
    }

    private fun stressedVowel(word: String, sounds: String): Int {
        val vowels = sounds.vowelPositions()
        val open = vowels.indexOfLast { sounds[it] == 'ɔ' }.takeIf { it >= 0 && vowels.size - it <= LAST_STRESSED }
        return when {
            word.last() in STRESSED_ENDINGS -> 1
            vowels.size < LAST_STRESSED -> 2
            open != null && open < vowels.lastIndex -> vowels.size - open
            stressedThirdFromEnd.containsMatchIn(word) -> LAST_STRESSED
            sounds.last() !in "aeiouɛɔ" && word.last() !in "nlr" -> 1
            else -> 2
        }
    }

    private fun finish(sounds: String): String {
        val symbols = sounds.replaceAll(replacements).withDiphthongs()
        return symbols.mapIndexed { index, symbol ->
            when {
                symbol == 'i' && index == symbols.lastIndex && symbols.length > 1 -> 'ɪ'
                symbol == 'u' && symbols.getOrNull(index - 1) != STRESS -> 'ʊ'
                symbol == 'w' && symbols.getOrNull(index - 1) !in listOf('k', 'ɡ', null) -> 'ʊ'
                symbol == 'j' && symbols.getOrNull(index - 1).let { it != null && it in "ʦsSr" } -> 'i'
                else -> symbol
            }
        }.joinToString("")
    }

    private const val LAST_STRESSED = 3
}
