package com.hiosdra.hreader.core.application.briefing

private const val PROMOTION_READS_TO_KEEP = 3

private val offer = listOf(
    """\d+\s?% (?:off|discount)\b(?! (?:its|their|the|all-time|recent))""",
    """[$€£]\s?\d[\d,.]*\s?(?:off|discount)\b""",
    """\bsave (?:up to |over )?(?:[$€£]\s?\d[\d,.]*(?![\d,.]*\s?(?:m|bn|k|million|billion|trillion)\b)|\d+\s?%) (?:on|off)\b""",
    """\b(?:promo|coupon|discount|exclusive) codes?\b""",
    """\bkod\w* (?:rabatow|promocyjn|zniżkow)""",
    """\d+\s?(?:%|zł|proc\.) taniej\b""",
    """\btaniej o (?:\d+|połowę)""",
    """\b(?:best|today['’]s|early|hottest|last-minute|christmas|black friday|cyber monday|prime day) """ +
        """(?:(?!trade|peace|nuclear|arms)[\w'’&+-]+ ){0,4}deals\b""",
    """\bdeals and freebies\b""",
    """\bdeals of the (?:day|week)\b""",
    """^(?:deals?|promocj[ae]|okazj[ae]|wyprzedaż)\s?:""",
    """\bszalona promocja\b""",
    """\bw promocji\b""",
    """\(reg\. [$€£]\d"""
).joinToString("|").toRegex(RegexOption.IGNORE_CASE)

private val priceTalk = listOf(
    """\b(?:deals?|bargains?|steal|on sale|discount\w*|cheapest price|lowest price|low price|half price|half off)\b""",
    """\b(?:record|all-time|new|yearly|historic)[- ]lows?\b""",
    """\bprice (?:drop|cut|slash)""",
    """\b(?:just|only|under|at|to|now) (?:just |only |its |an? )?(?:record-low )?[$€£]\d""",
    """\b(?:promocj|okazj|wyprzedaż|rabat|zniżk|przecen|taniej|najniższ\w+ cen)"""
).joinToString("|").toRegex(RegexOption.IGNORE_CASE)

private val shopping = listOf(
    """\d+\s?%\)? (?:off|discount|taniej)""",
    """[$€£]\d[\d,.]* (?:off|on amazon|at (?:amazon|best buy|walmart|target)|shipped|list price)\b""",
    """\b(?:list price|promo code|coupon|lowest price|see the deal|at checkout|free shipping|all-time low)\b""",
    """\b(?:kod rabatowy|kodem|cen\w+ regularn|zamiast \d+ ?zł|najniższ\w+ cen)"""
).joinToString("|").toRegex(RegexOption.IGNORE_CASE)

internal fun isPromotion(title: String, preview: String = ""): Boolean =
    offer.containsMatchIn(title) || (priceTalk.containsMatchIn(title) && shopping.containsMatchIn(preview))

internal fun List<Signal>.welcomePromotions(): Boolean {
    val promotions = filter { isPromotion(it.title) }
    if (promotions.any { it.response == Response.LESS }) return false
    return promotions.any { it.response == Response.MORE } ||
        promotions.count { it.response == null } >= PROMOTION_READS_TO_KEEP
}
