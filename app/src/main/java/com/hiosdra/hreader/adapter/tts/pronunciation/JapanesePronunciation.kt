package com.hiosdra.hreader.adapter.tts.pronunciation

internal class JapanesePronunciation(private val readings: PronunciationLexicon) {
    fun of(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            val end = if (text[index].isKanji()) appendWord(text, index) else appendKana(text, index)
            index = end
        }
    }.let(::joined)

    private fun StringBuilder.appendWord(text: String, start: Int): Int {
        val known = readings.longestMatch(text, start)
        val kanji = start + text.substring(start).takeWhile { it.isKanji() }.length
        val inflected = if (known == null || start + known.length <= kanji) inflected(text, start, kanji) else null
        if (inflected != null && inflected.length >= (known?.length ?: 0)) {
            append(' ').append(inflected.sounds)
            return start + inflected.length
        }
        if (known == null) return start + 1
        val isCounter = start > 0 && text[start - 1] in NUMERALS
        if (!isCounter && (start == 0 || !text[start - 1].isKanji())) append(' ')
        append(COUNTERS[known]?.takeIf { isCounter } ?: reading(known))
        return start + known.length
    }

    private fun inflected(text: String, start: Int, kanji: Int): Inflected? {
        for (stemEnd in minOf(kanji + MAX_STEM_KANA, text.length - 1) downTo start + 1) {
            val next = text[stemEnd]
            if (next.isKanji()) continue
            val stem = text.substring(start, stemEnd)
            val ending = ENDINGS.entries.firstOrNull { (ending, following) -> next in following && "$stem$ending" in readings }
                ?: continue
            return Inflected(stem.length, reading("$stem${ending.key}").removeSuffix(KANA.getValue(ending.key)))
        }
        return null
    }

    private fun StringBuilder.appendKana(text: String, start: Int): Int {
        var end = start
        while (end < text.length && !text[end].isKanji()) end++
        val syllables = text.substring(start, end)
        if (syllables.first().isKatakana()) append(' ')
        syllables.forEachIndexed { offset, original ->
            val previous = text.getOrNull(start + offset - 1)
            val isAfterWord = when (previous) {
                null -> text.getOrNull(start + offset + 1)?.isKanji() ?: true
                else -> previous.isKanji() || previous.isKatakana() || previous in PARTICLES
            }
            when {
                original == 'は' && isAfterWord -> append("βa ")
                original == 'へ' && isAfterWord -> append("e ")
                else -> appendSyllable(if (original in 'ァ'..'ヶ') original - KATAKANA_OFFSET else original)
            }
        }
        return end
    }

    private fun StringBuilder.appendSyllable(kana: Char) {
        val small = SMALL[kana]
        when {
            small == null || length < 2 -> append(KANA[kana.toString()].orEmpty())
            kana in "ゃゅょ" -> {
                deleteCharAt(lastIndex)
                append(if (last() in "ʲɕʥʨɲç") if (small == "ɯ") "ɨ" else small else "j$small")
            }
            endsWith('ɯ') && getOrNull(lastIndex - 1).let { it == null || !it.isLetter() || it in SOUNDED_VOWELS } -> {
                deleteCharAt(lastIndex)
                append("β$small")
            }
            else -> {
                deleteCharAt(lastIndex)
                append(small)
            }
        }
    }

    private fun reading(word: String): String {
        COMMON[word]?.let { return buildString { it.forEach { kana -> appendSyllable(kana) } } }
        val sounds = readings[word].orEmpty().substringBefore(',').trim('/')
        val symbols = SYMBOLS.fold(sounds) { result, (from, to) -> result.replace(from, to) }
        val lengthened = if (word.all { it.isKanji() }) symbols.withLongVowels() else symbols
        return DOUBLED.replace(lengthened, "ʔ$1")
    }

    private fun joined(sounds: String): String {
        val lengthened = sounds.withLongVowels()
        return lengthened.mapIndexed { index, symbol ->
            if (symbol == 'ɴ') nasalBefore(lengthened.getOrNull(index + 1)) else symbol
        }.joinToString("").trim()
    }

    private fun nasalBefore(next: Char?): Char = when (next) {
        'm', 'p', 'b' -> 'm'
        'k', 'ɡ' -> 'ŋ'
        'ɲ', 'ʨ', 'ʥ' -> 'ɲ'
        'n', 't', 'd', 'ɾ', 'z' -> 'n'
        else -> 'ɴ'
    }

    private fun String.withLongVowels(): String = LONG_VOWELS.fold(this) { result, (from, to) -> result.replace(from, to) }

    private fun Char.isKanji(): Boolean = this in '\u4e00'..'\u9fff' || this == '々' || this == '〇'

    private fun Char.isKatakana(): Boolean = this in 'ァ'..'ヶ' || this == 'ー'

    private class Inflected(val length: Int, val sounds: String)

    private companion object {
        const val KATAKANA_OFFSET = 0x60
        const val MAX_STEM_KANA = 2
        const val SOUNDED_VOWELS = "aeioɯɨː"
        const val PARTICLES = "でにとのへてれらちこ"
        const val NUMERALS = "一二三四五六七八九十百千万億兆〇零数何"
        val SMALL = mapOf(
            'ゃ' to "a", 'ゅ' to "ɯ", 'ょ' to "o", 'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "ɯ", 'ぇ' to "e", 'ぉ' to "o"
        )
        val KANA = (
            "あ a い i う ɯ え e お o か ka が ɡa き kʲi ぎ ɡʲi く kɯ ぐ ɡɯ け ke げ ɡe こ ko ご ɡo さ sa ざ ʣa し ɕi じ ʥi " +
                "す sɨ ず zɨ せ se ぜ ʣe そ so ぞ ʣo た ta だ da ち ʨi ぢ ʥi つ ʦɨ づ zɨ て te で de と to ど do な na に ɲi " +
                "ぬ nɯ ね ne の no は ha ば ba ぱ pa ひ çi び bʲi ぴ pʲi ふ ɸɯ ぶ bɯ ぷ pɯ へ he べ be ぺ pe ほ ho ぼ bo ぽ po " +
                "ま ma み mʲi む mɯ め me も mo や ja ゆ jɯ よ jo ら ɾa り ɾʲi る ɾɯ れ ɾe ろ ɾo ゎ βa わ βa ゐ i ゑ e を o " +
                "ゔ vɯ ゕ ka ゖ ke ん ɴ っ ʔ ー ː ぁ a ぃ i ぅ ɯ ぇ e ぉ o ゃ ja ゅ jɯ ょ jo"
            ).split(' ').chunked(2).associate { (kana, sounds) -> kana to sounds }
        val ENDINGS = mapOf(
            "く" to "かきけこい", "ぐ" to "がぎげごい", "す" to "さしせそ", "う" to "わいえおっ", "つ" to "たちてとっ",
            "ぬ" to "なにねのん", "ぶ" to "ばびべぼん", "む" to "まみめもん", "い" to "かくけさ", "る" to "たてなまらりれろよっず"
        )
        val SYMBOLS = listOf(
            "tɕ" to "ʨ", "dʑ" to "ʥ", "ts" to "ʦ", "ɰᵝ" to "β", "g" to "ɡ", "nj" to "ɲ", "ni" to "ɲi", "hj" to "ç", "çj" to "ç", "hi" to "çi",
            "kj" to "kʲ", "ki" to "kʲi", "ɡj" to "ɡʲ", "ɡi" to "ɡʲi", "bj" to "bʲ", "bi" to "bʲi", "pj" to "pʲ", "pi" to "pʲi",
            "mj" to "mʲ", "mi" to "mʲi", "ɾj" to "ɾʲ", "ɾi" to "ɾʲi", "sɯ" to "sɨ", "zɯ" to "zɨ", "ʦɯ" to "ʦɨ",
            "za" to "ʣa", "ze" to "ʣe", "zo" to "ʣo", "ʲɯ" to "ʲɨ", "ɕɯ" to "ɕɨ", "ʥɯ" to "ʥɨ", "ʨɯ" to "ʨɨ", "ɲɯ" to "ɲɨ", "çɯ" to "çɨ"
        )
        val LONG_VOWELS = listOf("oɯ" to "oː", "oo" to "oː", "ei" to "eː", "ɯɯ" to "ɯː", "ɨɯ" to "ɨː")
        val DOUBLED = Regex("([^aeioɯɨɴʔ ]ʲ?)ː")
        val COUNTERS = mapOf("年" to "neɴ", "月" to "ɡaʦɨ", "日" to "ɲiʨi", "人" to "ɲiɴ", "本" to "hoɴ")
        val WORD = Regex("([一-鿿々]+)(\\p{InHiragana}+)")
        val COMMON = (
            "年ねん 量りょう 性せい 八はち 百ひゃく 四よん 五ご 六ろく 七なな 九きゅう 二に 生成せいせい 市し 型かた 大だい " +
                "万まん 語ご 十じゅう 側がわ 会かい 人間にんげん 日ひ 設置せっち 上うえ 県けん 内ない 国内こくない 数すう 点てん " +
                "市場しじょう 事業じぎょう 前まえ 保護ほご 見み 例れい 中なか 言語げんご 家いえ 施行しこう 様々さまざま 際さい " +
                "時とき 新しん 主おも 著作権ちょさくけん 人々ひとびと 氏し 得え 戦せん 後ご 目標もくひょう 各国かっこく 頃ころ " +
                "国くに 形かたち 元もと 研究所けんきゅうじょ 機関きかん 分ぶん 能力のうりょく 脳のう 面めん 地ち 次つぎ 審判しんぱん " +
                "出で 段階だんかい 昼間ひるま 依存いぞん 各かく 言葉ことば 身体しんたい 他ほか 名めい 一定いってい 金きん 女子じょし " +
                "力ちから 度ど 空間くうかん 一人ひとり 二人ふたり 十分じゅうぶん 電でん 件けん 音声おんせい 地方ちほう 大臣だいじん " +
                "比ひ 器き 値あたい 費ひ 末まつ 店みせ 国土こくど 別べつ 外そと 無む 黒人こくじん 人気にんき 街まち 状じょう " +
                "水みず 船ふね 条じょう 発足ほっそく 事故じこ 現げん 施工せこう 日本語にほんご 日本にほん 日本人にほんじん 下した " +
                "停止ていし 両りょう 氏名しめい 東ひがし 西にし 南みなみ 北きた 字じ 私わたし 人ひと 場ば 月つき 今日きょう " +
                "明日あした 昨日きのう 今年ことし 大人おとな 何なに 手て 目め 口くち 山やま 川かわ 海うみ 空そら 道みち 車くるま " +
                "駅えき 子こ 男おとこ 女おんな 母はは 父ちち 心こころ 声こえ 話はなし 本ほん 朝あさ 夜よる 町まち 村むら 春はる " +
                "夏なつ 秋あき 冬ふゆ 色いろ 彼かれ 彼女かのじょ 誰だれ 今いま 方ほう 物もの 事こと 所ところ 全ぜん " +
                "最さい 約やく 第だい 的てき 化か 等など 億おく 千せん 円えん 曲きょく 版はん 軍ぐん 社しゃ 部ぶ 代だい 州しゅう " +
                "党とう 法ほう 式しき 系けい 権けん 率りつ 局きょく 院いん 長ちょう 員いん 品ひん 機き 為ため " +
                "貨物かもつ 間かん 輸入ゆにゅう 輸出ゆしゅつ 乗客じょうきゃく 緩和かんわ 相そう 石炭せきたん 台だい 賃金ちんぎん 士し 路ろ " +
                "家電かでん 客きゃく 韓国かんこく 類るい 上下じょうげ 料りょう 復旧ふっきゅう 頭あたま 馬うま 体からだ 北東ほくとう " +
                "代替だいたい 質しつ 銀ぎん 肉にく 年々ねんねん 流行りゅうこう 紙かみ 鉄製てつせい 客車きゃくしゃ 天皇てんのう 一日いちにち " +
                "左側ひだりがわ 右側みぎがわ 左ひだり 右みぎ 後輪こうりん 画面がめん 兵へい"
            ).split(' ').mapNotNull(WORD::matchEntire).associate { it.groupValues[1] to it.groupValues[2] }
    }
}
