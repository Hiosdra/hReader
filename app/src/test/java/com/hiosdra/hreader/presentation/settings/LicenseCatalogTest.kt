package com.hiosdra.hreader.presentation.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class LicenseCatalogTest {
    @Test
    fun `every bundled document can be opened from the screen`() {
        val assets = File("src/main/assets")
        val bundled = listOf("licenses", "tts").flatMap { folder ->
            File(assets, folder).walk().filter(File::isFile).map { it.relativeTo(assets).invariantSeparatorsPath }
        }
        assertEquals(bundled.toSet(), LICENSED_COMPONENTS.flatMap { it.documents }.map { it.path }.toSet())
    }
}
