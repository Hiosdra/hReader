package com.hiosdra.hreader.presentation.theme

import androidx.compose.ui.graphics.Color
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class LauncherIconTest {
    @Test
    fun `background uses the dark tan gradient and a soft highlight`() {
        val (base, highlight) = elements("background", "gradient")

        assertEquals("linear", base.getAttribute("android:type"))
        assertEquals(Tan10, base.color("startColor"))
        assertEquals(Tan30, base.color("endColor"))
        assertEquals("radial", highlight.getAttribute("android:type"))
        assertEquals(NeutralOn90.copy(alpha = 0.16f), highlight.color("startColor"))
        assertEquals(NeutralOn90.copy(alpha = 0f), highlight.color("endColor"))
    }

    @Test
    fun `foreground pairs a muted outer arc with a primary tan dot`() {
        val (arc, mark, dot) = elements("foreground", "path")

        assertEquals(NeutralOn90, arc.color("strokeColor"))
        assertEquals(0.6f, arc.getAttribute("android:strokeAlpha").toFloat(), 0.001f)
        assertEquals(NeutralOn90, mark.color("strokeColor"))
        assertEquals(Tan80, dot.color("fillColor"))
    }

    private fun elements(layer: String, tag: String): List<Element> {
        val path = "src/main/res/drawable/ic_launcher_$layer.xml"
        val file = listOf(File(path), File("app", path)).first(File::isFile)
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun Element.color(attribute: String): Color {
        val hex = getAttribute("android:$attribute").removePrefix("#")
        return Color(hex.padStart(8, 'F').toLong(16))
    }
}
