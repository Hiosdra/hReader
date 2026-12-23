package com.hiosdra.hreader.core.application.story

import java.time.Duration
import kotlin.math.abs
import kotlin.math.sqrt

const val STORY_EMBEDDING_DIMENSIONS = 256
const val STORY_TEXT_MAX_CHARACTERS = 700
const val STORY_SIMILARITY_THRESHOLD = 0.80f
private const val STORY_MERGE_FLOOR = 0.72f
val STORY_TIME_WINDOW: Duration = Duration.ofHours(48)

fun truncateAndNormalize(vector: FloatArray, dimensions: Int = STORY_EMBEDDING_DIMENSIONS): FloatArray {
    val truncated = vector.copyOf(minOf(dimensions, vector.size))
    val norm = sqrt(truncated.fold(0.0) { sum, value -> sum + value * value }).toFloat()
    if (norm == 0f) return truncated
    return FloatArray(truncated.size) { index -> truncated[index] / norm }
}

fun cosineSimilarity(left: FloatArray, right: FloatArray): Float {
    val size = minOf(left.size, right.size)
    val unrolled = size - size % 4
    var first = 0f
    var second = 0f
    var third = 0f
    var fourth = 0f
    var index = 0
    while (index < unrolled) {
        first += left[index] * right[index]
        second += left[index + 1] * right[index + 1]
        third += left[index + 2] * right[index + 2]
        fourth += left[index + 3] * right[index + 3]
        index += 4
    }
    var dot = first + second + third + fourth
    while (index < size) {
        dot += left[index] * right[index]
        index++
    }
    return dot
}

fun storyText(title: String, preview: String?, maxCharacters: Int = STORY_TEXT_MAX_CHARACTERS): String {
    val body = preview?.trim().orEmpty()
    val text = if (body.isEmpty()) title.trim() else "${title.trim()}. $body"
    return text.take(maxCharacters)
}

fun groupStories(
    embeddings: List<StoryEmbedding>,
    threshold: Float = STORY_SIMILARITY_THRESHOLD,
    window: Duration = STORY_TIME_WINDOW
): List<StoryLink> {
    val pairs = candidatePairs(embeddings, threshold, window)
    val components = embeddings.associate { it.entryId to mutableSetOf(it.entryId) }.toMutableMap()
    val byId = embeddings.associateBy { it.entryId }
    pairs.forEach { pair ->
        val left = components.getValue(pair.left)
        val right = components.getValue(pair.right)
        if (left === right) return@forEach
        if (!canMerge(left, right, byId, window)) return@forEach
        left.addAll(right)
        right.forEach { components[it] = left }
    }
    return components.values
        .distinct()
        .filter { it.size > 1 }
        .flatMap { members ->
            val storyId = members.min()
            members.map { member ->
                val similarity = members.filter { it != member }
                    .maxOf { other -> cosineSimilarity(byId.getValue(member).vector, byId.getValue(other).vector) }
                StoryLink(member, storyId, similarity)
            }
        }
}

private data class CandidatePair(val left: Long, val right: Long, val similarity: Float)

private fun candidatePairs(
    embeddings: List<StoryEmbedding>,
    threshold: Float,
    window: Duration
): List<CandidatePair> {
    val pairs = mutableListOf<CandidatePair>()
    for (leftIndex in embeddings.indices) {
        val left = embeddings[leftIndex]
        for (rightIndex in leftIndex + 1 until embeddings.size) {
            val right = embeddings[rightIndex]
            if (left.feedUrl == right.feedUrl) continue
            if (!publishedWithin(left, right, window)) continue
            val similarity = cosineSimilarity(left.vector, right.vector)
            if (similarity >= threshold) pairs += CandidatePair(left.entryId, right.entryId, similarity)
        }
    }
    return pairs.sortedByDescending { it.similarity }
}

private fun canMerge(
    left: Set<Long>,
    right: Set<Long>,
    byId: Map<Long, StoryEmbedding>,
    window: Duration
): Boolean {
    val leftFeeds = left.map { byId.getValue(it).feedUrl }.toSet()
    if (right.any { byId.getValue(it).feedUrl in leftFeeds }) return false
    return left.all { leftId ->
        right.all { rightId ->
            val leftEmbedding = byId.getValue(leftId)
            val rightEmbedding = byId.getValue(rightId)
            publishedWithin(leftEmbedding, rightEmbedding, window) &&
                cosineSimilarity(leftEmbedding.vector, rightEmbedding.vector) >= STORY_MERGE_FLOOR
        }
    }
}

private fun publishedWithin(left: StoryEmbedding, right: StoryEmbedding, window: Duration): Boolean =
    abs(Duration.between(left.publishedAt, right.publishedAt).toMinutes()) <= window.toMinutes()
