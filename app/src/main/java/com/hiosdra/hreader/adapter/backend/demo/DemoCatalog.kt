package com.hiosdra.hreader.adapter.backend.demo

import com.hiosdra.hreader.core.domain.model.ArticleStatus
import com.hiosdra.hreader.core.domain.model.Entry
import com.hiosdra.hreader.core.domain.model.Feed
import com.hiosdra.hreader.core.domain.model.FeedContentMode
import java.time.Instant

internal val demoFeeds = listOf(
    "Lantern Walks", "The Night Shift", "Pocket Circuits", "Platform Nine", "Salt & Soil",
    "Sunday Panels", "Quiet Kitchens", "Field Recordings", "Harbour Times", "Coastal Review"
).mapIndexed { index, title ->
    val site = "https://demo.invalid/${index + 1}"
    Feed(index + 1L, title, site, "$site/feed.xml", contentMode = FeedContentMode.FEED_ONLY)
}

private val ports = listOf(
    "Ash Bay", "Little Sound", "Windward", "Reed Island", "North Quay",
    "Pine Reach", "Seal Point", "Glasswater", "Copper Inlet", "Moon Harbour"
)

private val landmarks = listOf(
    "the old rope factory", "a blue watchtower", "the dry dock", "a floating garden", "the customs house",
    "a cliff railway", "the winter market", "a tidal pool", "an abandoned mill", "the last lighthouse"
)

internal fun demoEntry(index: Int, feed: Feed, published: Instant, read: Boolean): Entry {
    val chapter = (index - 1) / 10
    val port = ports[chapter]
    val place = landmarks[chapter]
    val hour = 6 + chapter
    val (title, lead) = when (feed.id) {
        1L -> "A footpath to $place" to
            "In $port, follow the green tiles from the ferry gate. The shortest route is underwater twice a day."
        2L -> "Where to see the stars in $port" to
            "At midnight the lamps beside $place go dark. Give your eyes a few minutes and the whole bay fills with stars."
        3L -> "Building a tide clock for $port" to
            "Our first prototype at $place ran backwards. We kept it. Visitors loved counting down to the next crossing."
        4L -> "The $hour:15 to $port" to
            "The platform beside $place is shorter than the train. Only the first two carriages open their doors."
        5L -> "A garden in the salt wind of $port" to
            "Behind $place, low willow screens catch the spray. Inside the shelter we counted ${12 + chapter} varieties of bean."
        6L -> "Two moons over $port" to
            "“Which one is the real moon?” asked the young gull at $place. “The one you cannot land on.”"
        7L -> "Breakfast before the boats leave $port" to
            "By $hour in the morning the oven near $place is cooling. The last loaf goes to the first crew out."
        8L -> "The sound of $port at low tide" to
            "I left a recorder facing $place. Under the bell and the gulls I heard a steady beat from the loose boards of the pier."
        9L -> "$port reopens its waterfront walk" to
            "The gates at $place opened at $hour today. The first person through was the carpenter who laid the final plank."
        else -> "Along the new waterfront path in $port" to
            "We walked the reopened path past $place this morning. It cuts ${10 + chapter} minutes off the trip to the ferry."
    }
    val detail = when (feed.id) {
        3L -> "<pre><code>val minutesLeft = (nextTide - now) / 60</code></pre>"
        4L -> "<table><tr><th>Departure</th><th>Arrival</th></tr><tr><td>$hour:15</td><td>${hour + 1}:40</td></tr></table>"
        6L -> landscape(chapter + 2)
        else -> "<blockquote>At $hour:30 the water reached the first step of the quay.</blockquote>"
    }
    val notes = when (feed.id) {
        1L -> "Keep the sea on your left until the tiled trail crosses the lane. The path forks at a red bench. Take the upper branch for a view of $port, or the lower one to follow the old tram rails."
        2L -> "From the breakwater we traced a pale band of light between the roofs. Each time a boat passed, its mast swept a narrow black line through the reflection."
        3L -> "We mounted the dial in a biscuit tin and marked the hours in pencil. On the first wet morning the paper curled. A scrap of enamel from a street sign made a much better face."
        4L -> "Our conductor punched each ticket with a tiny anchor. She keeps a second punch for the return trip. Line up the two holes and the anchor sits in a small paper boat."
        5L -> "The gardeners save seed in envelopes made from old sailing charts. Each packet carries the date of the last storm and the distance from the sea wall."
        6L -> "The gull tried the lower moon first. A fish blinked up through the silver circle. “I was just about to ask you the same thing,” it said."
        7L -> "The baker showed me a small blue ledger. Each boat has its own page, each crossing a row of pencil marks for loaves, rolls and the occasional birthday cake."
        8L -> "On headphones a second rhythm emerged. It belonged to a bicycle wheel turning slowly in the wind, its spokes brushing a paper tag tied to the frame."
        9L -> "For six months the repair crew worked from a raft, lifting each board at high tide. They set the final brass screw flush with the timber so small wheels could pass."
        else -> "At the narrowest turn two neighbours stopped to exchange bags of apples. A cyclist waited behind them. It took less than a minute for the new path to become a meeting place."
    }
    val content = """
        <p>$lead</p>
        ${landscape(chapter)}
        <h2>Notes from $port</h2>
        <p>$notes</p>
        $detail
        <p>By the time the ferry sounded its horn, the light had shifted. From the deck, $place looked
        small enough to fit inside the little square of the ticket marked “$port”.</p>
    """.trimIndent()
    return Entry(
        id = index.toLong(), title = title, author = "Robin Vale", url = "${feed.siteUrl}/$index",
        publishedAt = published, content = content, preview = lead, feed = feed, readingTime = 1,
        status = if (read) ArticleStatus.READ else ArticleStatus.UNREAD
    )
}

private fun landscape(position: Int) = """
    <svg viewBox="0 0 360 150" role="img" aria-label="Moonlight over the harbour">
    <rect width="360" height="150" fill="#26354a"/>
    <circle cx="${46 + position * 23}" cy="42" r="22" fill="#ffda91"/>
    <path d="M0 92L85 51L173 94L287 64L360 94V150H0Z" fill="#61778a"/>
    <path d="M0 98H360V150H0Z" fill="#245866"/>
    <path d="M144 111H221L205 124H158Z" fill="#131d29"/>
    <path d="M182 107V54L152 107Z" fill="#fff1d2"/>
    </svg>
""".trimIndent()
