package com.hiosdra.hreader.core.domain.model

data class Enclosure(
    val url: String,
    val mimeType: String?
) {
    val isImage: Boolean get() = mimeType == "image" || mimeType?.startsWith("image/") == true
}
