package com.hiosdra.hreader.core.application.content

import com.hiosdra.hreader.core.domain.model.FeedContentAssessment
import com.hiosdra.hreader.core.domain.model.FeedContentFinding
import org.jsoup.Jsoup
import kotlin.math.roundToInt

private const val MIN_SAMPLES = 3
private const val MIN_AGREEMENT = 2.0 / 3
private const val COMPLETE_SHARE = 0.8
private const val TEASER_SHARE = 0.5
private const val MIN_FULL_ARTICLE_TEXT = 1000

data class FeedContentSample(val feedHtml: String, val pageHtml: String)

fun assessFeedContent(samples: List<FeedContentSample>): FeedContentAssessment? {
    if (samples.size < MIN_SAMPLES) return null
    val measured = samples.map(::measure)
    val required = samples.size * MIN_AGREEMENT
    val teasers = measured.count { it.finding == FeedContentFinding.TEASER }
    val pictures = measured.count { it.finding == FeedContentFinding.PICTURES }
    val complete = measured.count { it.finding == FeedContentFinding.COMPLETE }
    val finding = when {
        teasers >= required -> FeedContentFinding.TEASER
        pictures >= required -> FeedContentFinding.PICTURES
        complete + pictures >= required -> FeedContentFinding.COMPLETE
        else -> return null
    }
    val shares = measured.filter { it.finding == finding }.map { it.feedShare }.sorted()
    return FeedContentAssessment(
        finding = finding,
        sampleCount = samples.size,
        feedSharePercent = (shares[shares.size / 2] * 100).roundToInt()
    )
}

private data class MeasuredSample(val finding: FeedContentFinding?, val feedShare: Double)

private fun measure(sample: FeedContentSample): MeasuredSample {
    val feedLength = Jsoup.parseBodyFragment(sample.feedHtml).body().text().length
    val pageLength = Jsoup.parseBodyFragment(sample.pageHtml).body().text().length
    val share = if (pageLength == 0) 1.0 else (feedLength.toDouble() / pageLength).coerceAtMost(1.0)
    val finding = when {
        isPicturePost(sample, share) -> FeedContentFinding.PICTURES
        isCompleteFeed(feedLength, pageLength) -> FeedContentFinding.COMPLETE
        pageLength >= MIN_FULL_ARTICLE_TEXT && share <= TEASER_SHARE -> FeedContentFinding.TEASER
        else -> null
    }
    return MeasuredSample(finding, share)
}

private fun isCompleteFeed(feedLength: Int, pageLength: Int): Boolean {
    if (feedLength == 0 || feedLength < pageLength * COMPLETE_SHARE) return false
    val pageLooksTruncated = pageLength < feedLength * COMPLETE_SHARE
    return !pageLooksTruncated || feedLength >= MIN_FULL_ARTICLE_TEXT
}

private fun isPicturePost(sample: FeedContentSample, share: Double): Boolean =
    picturePostOrNull(sample.feedHtml) != null &&
        (share >= COMPLETE_SHARE || isMostlyPageNavigation(sample.pageHtml))
