package com.hiosdra.hreader.adapter.ai.common

internal fun jsonObjectCandidates(raw: String, maxCandidates: Int): List<String> {
    val candidates = mutableListOf<String>()
    var searchFrom = 0
    while (candidates.size < maxCandidates) {
        val start = raw.indexOf('{', searchFrom)
        if (start < 0) break
        val end = matchingBraceIndex(raw, start)
        if (end < 0) break
        candidates.add(raw.substring(start, end + 1))
        searchFrom = end + 1
    }
    return candidates
}

internal fun nestedJsonObjects(raw: String, maxObjects: Int): List<String> {
    val objects = mutableListOf<String>()
    var start = raw.indexOf('{')
    while (start >= 0 && objects.size < maxObjects) {
        val end = matchingBraceIndex(raw, start)
        if (end >= 0) objects.add(raw.substring(start, end + 1))
        start = raw.indexOf('{', start + 1)
    }
    return objects
}

private fun matchingBraceIndex(raw: String, start: Int): Int {
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until raw.length) {
        val character = raw[i]
        when {
            escaped -> escaped = false
            character == '\\' && inString -> escaped = true
            character == '"' -> inString = !inString
            inString -> Unit
            character == '{' -> depth++
            character == '}' -> {
                depth--
                if (depth == 0) return i
            }
        }
    }
    return -1
}
