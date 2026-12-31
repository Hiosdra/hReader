package com.hiosdra.hreader.adapter.tts.pronunciation

internal object FrenchSounds : LanguageSounds {
    private val replacements = listOf("tʃ" to "ʧ", "dʒ" to "ʤ", "ɥ" to "y", "r" to "ʁ")
    override val common = (
            "de=də la=la le=lə les=le et=e des=de du=dy à=a est=ɛ au=o aux=o en=ɑ\u0303 un=œ\u0303 une=yn se=sə " +
            "qui=ki pour=puʁ que=kə sur=syʁ il=il ils=il elle=ɛl elles=ɛl on=ɔ\u0303 ce=sə cet=sɛt cette=sɛt " +
            "ces=se son=sɔ\u0303 sa=sa ses=se mon=mɔ\u0303 ma=ma mes=me ton=tɔ\u0303 ta=ta tes=te leur=lœʁ " +
            "leurs=lœʁ notre=notʁ nos=no votre=votʁ vos=vo a=a ont=ɔ\u0303 sont=sɔ\u0303 plus=ply par=paʁ " +
            "dans=dɑ\u0303 avec=avɛk comme=kɔm ou=u où=u sous=su entre=ɑ\u0303tʁ dont=dɔ\u0303 mais=mɛ ne=nə " +
            "pas=pa y=i très=tʁɛ si=si je=ʒə tu=ty nous=nu vous=vu me=mə te=tə sans=sɑ\u0303 chez=ʃe vers=vɛʁ " +
            "ville=vˈil villes=vˈil mille=mˈil tranquille=tʁɑ\u0303kˈil nom=nˈɔ\u0303 noms=nˈɔ\u0303 femme=fˈam " +
            "femmes=fˈam fils=fˈis eu=ˈy sept=sˈɛt six=sˈis dix=dˈis huit=yˈit vingt=vˈɛ\u0303 deux=dˈø " +
            "trois=tʁwˈa cent=sˈɑ\u0303 temps=tˈɑ\u0303 corps=kˈɔʁ pays=peˈi monsieur=məsjˈø europe=øʁˈɔp " +
            "aujourd'hui=oʒuʁdyˈi tout=tˈu tous=tˈus"
        ).pronounced()
    override val elisions = "l=l d=d c=s s=s n=n m=m t=t j=ʒ qu=k jusqu=ʒysk lorsqu=lɔʁsk puisqu=pyisk".pronounced()
    private val linkedWithZ = "les des ces mes tes ses nos vos aux nous vous ils elles deux trois dans sans chez très plus"
        .split(' ').toSet()
    private val linkedWithN = setOf("un", "en", "on", "mon", "ton", "son", "aucun")
    private val linkedWithT = setOf("est", "sont", "ont", "petit", "grand", "tout")
    private const val VOWEL_LETTERS = "aeiouyàâæéèêëîïôœùûü"
    private val notLinkedBefore = setOf("et", "ou", "où", "un", "une", "oui", "onze", "à")

    override fun spoken(word: String, sounds: String): String {
        val symbols = sounds.replaceAll(replacements)
        return symbols.stressedFromEnd(if (symbols.endsWith('ə')) 2 else 1)
    }

    override fun linked(word: String, spoken: String, next: String): String {
        if (next.first() !in VOWEL_LETTERS || next in notLinkedBefore) return spoken
        return when (word) {
            in linkedWithZ -> "${spoken}z"
            in linkedWithN -> "${spoken}n"
            in linkedWithT -> "${spoken}t"
            else -> spoken
        }
    }
}
