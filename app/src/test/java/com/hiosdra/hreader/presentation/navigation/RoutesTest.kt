package com.hiosdra.hreader.presentation.navigation

import android.app.Application
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = RoutesTestApplication::class, sdk = [35])
class RoutesTest {

    @Test
    fun `feed route encodes a shared url as one navigation argument`() {
        assertEquals(
            "add_feed?url=https%3A%2F%2Fexample.com%2Ffeed%3Fsource%3Dshare%26kind%3Drss",
            Routes.addFeed("https://example.com/feed?source=share&kind=rss")
        )
    }

    @Test
    fun `empty feed url uses the url-less route`() {
        assertEquals("add_feed", Routes.addFeed())
        assertEquals("add_feed", Routes.addFeed("  "))
    }

    @Test
    fun `article route preserves reader session arguments`() {
        assertEquals(
            "article?feedId=-1&startId=42&includeRead=true&session=1234",
            Routes.article(
                feedId = null,
                startArticleId = 42L,
                includeRead = true,
                sessionStartMillis = 1234L
            )
        )
    }

    @Test
    fun `article arguments parse into a typed route contract`() {
        val arguments = Bundle().apply {
            putLong("feedId", Routes.FEED_ID_NONE)
            putLong("startId", 42L)
            putBoolean("includeRead", true)
            putLong("session", 1234L)
        }

        assertEquals(
            ArticleRouteArguments(
                feedId = null,
                startArticleId = 42L,
                includeRead = true,
                sessionStartMillis = 1234L
            ),
            arguments.toArticleRouteArguments()
        )
    }

    @Test
    fun `article route carries the list it was opened from`() {
        val route = Routes.article(
            feedId = null,
            startArticleId = 42L,
            includeRead = true,
            sessionStartMillis = 1234L,
            searchQuery = "a & b",
            articleIds = listOf(7L, 42L)
        )
        assertTrue(route.endsWith("&search=a%20%26%20b&ids=7_42"))

        val parsed = Bundle().apply {
            putLong("startId", 42L)
            putString("search", "a & b")
            putString("ids", "7_42")
        }.toArticleRouteArguments()
        assertEquals("a & b", parsed?.searchQuery)
        assertEquals(listOf(7L, 42L), parsed?.articleIds)
        assertEquals(false, parsed?.followsChronology)
    }

    @Test
    fun `article arguments reject a missing or invalid start article`() {
        assertEquals(null, Bundle().toArticleRouteArguments())
        assertEquals(
            null,
            Bundle().apply { putLong("startId", 0L) }.toArticleRouteArguments()
        )
    }

    @Test
    fun `article arguments reject incorrectly typed values without throwing`() {
        assertEquals(
            null,
            Bundle().apply {
                putString("startId", "42")
            }.toArticleRouteArguments()
        )
        assertEquals(
            null,
            Bundle().apply {
                putLong("startId", 42L)
                putString("includeRead", "true")
            }.toArticleRouteArguments()
        )
    }

    @Test
    fun `feed route contains the feed id`() {
        assertEquals("feed/17", Routes.feed(17L))
    }
}

internal class RoutesTestApplication : Application()
