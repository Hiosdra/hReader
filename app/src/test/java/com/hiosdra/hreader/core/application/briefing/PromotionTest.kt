package com.hiosdra.hreader.core.application.briefing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PromotionTest {
    @Test
    fun offersAreRecognizedFromTheTitle() {
        val offers = listOf(
            "Nothing Headphone 1 is a great travel companion with $130 off",
            "TCL's paper-like phone is 28% off",
            "Save $92 on Sony's flagship noise-canceling earbuds",
            "Today's Android app deals and freebies: Exit Interview, Lumino City, more",
            "Five-pocket golf pants falls to $20 Prime shipped (Reg. $30)",
            "Promocja: słuchawki Sony",
            "Zestawy Parkside w promocji nawet 50% taniej"
        )
        assertEquals(emptyList<String>(), offers.filterNot { isPromotion(it) })
    }

    @Test
    fun priceTalkNeedsAShopInThePreview() {
        val title = "Google Pixel 10 drops to a record-low $499"
        assertTrue(isPromotion(title, "The phone is now $499 on Amazon."))
        assertFalse(isPromotion(title))
        assertFalse(isPromotion("Unemployment hits a record low", "The rate fell to 3.1%."))
        assertFalse(isPromotion("Bitcoin drops to $50,000", "Traders sold after the decision."))
    }

    @Test
    fun ordinaryNewsIsNotAPromotion() {
        val news = listOf(
            "Government to save £5bn on procurement",
            "Tesla stock is 25% off its peak",
            "Christmas sales slump for the third year",
            "The best trade deals of the decade",
            "Democrats want to expose terms of shady deals buying stakes in tech firms",
            "Verizon confirms price hikes of up to $5 per line",
            "Share Energy set to increase electricity prices by 21%",
            "Edycja pierścienia z okazji premiery Diuny",
            "RAM jest drogi jak nigdy"
        )
        assertEquals(emptyList<String>(), news.filter { isPromotion(it) })
    }

    @Test
    fun oneDislikeOutweighsReadPromotions() {
        val reads = (1..3).map { Signal(ItemKey("f", "$it"), "Item $it is 20% off", Instant.EPOCH) }
        assertTrue(reads.welcomePromotions())
        assertFalse((reads + reads.first().copy(response = Response.LESS)).welcomePromotions())
    }
}
