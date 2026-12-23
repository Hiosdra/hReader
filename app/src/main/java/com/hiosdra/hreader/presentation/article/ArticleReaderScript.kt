package com.hiosdra.hreader.presentation.article

import com.hiosdra.hreader.core.application.port.out.PLATED_IMAGE_SUFFIX

internal const val IMAGE_PLATE_CSS_COLOR = "#F4F1EA"
private const val URL_PUNCTUATION = ":/?#@!$&()*+,;=-._~%"
private val SCROLLING_BLOCKS = Regex("<(table|pre)\\b", RegexOption.IGNORE_CASE)

internal fun hasScrollingBlocks(html: String): Boolean = SCROLLING_BLOCKS.containsMatchIn(html)

internal fun platedImageUrls(localImagePaths: Map<String, String>): List<String> =
    localImagePaths.filterValues { it.endsWith(PLATED_IMAGE_SUFFIX) }.keys.toList()

internal fun readerLayoutScript(platedImageUrls: List<String>): String = """
    (function(plated){
      var images=document.images;
      for(var i=0;i<images.length;i++){
        if(plated.indexOf(images[i].getAttribute('src'))>=0)images[i].style.background='$IMAGE_PLATE_CSS_COLOR';
      }
      var ranges=[];
      var blocks=document.querySelectorAll('table,pre');
      for(var j=0;j<blocks.length;j++){
        if(blocks[j].scrollWidth<=blocks[j].clientWidth+1)continue;
        var box=blocks[j].getBoundingClientRect();
        ranges.push((box.top+window.scrollY)+','+(box.bottom+window.scrollY));
      }
      return ranges.join(';');
    })(${platedImageUrls.joinToString(",", "[", "]", transform = ::javascriptString)})
""".trimIndent()

private fun javascriptString(value: String): String = buildString {
    append('"')
    value.forEach { character ->
        if (character.isLetterOrDigit() || character in URL_PUNCTUATION) append(character)
        else append("\\u%04x".format(character.code))
    }
    append('"')
}

internal fun parseWideContentRanges(result: String?): List<ClosedFloatingPointRange<Float>> =
    decodeJavascriptString(result).orEmpty().split(';').mapNotNull { range ->
        val (top, bottom) = range.split(',').map { it.toFloatOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
        if (top == null || bottom == null) null else top..bottom
    }
