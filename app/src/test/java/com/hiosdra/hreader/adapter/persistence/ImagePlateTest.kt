package com.hiosdra.hreader.adapter.persistence

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImagePlateTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun drawing(ink: Int, background: Int = Color.TRANSPARENT): File {
        val bitmap = Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(background)
            drawLine(10f, 100f, 290f, 15f, Paint().apply { color = ink; strokeWidth = 6f })
        }
        return folder.newFile().also { bitmap.writePng(it) }
    }

    @Test
    fun darkDrawingOnTransparencyGetsALightPlate() {
        val file = drawing(Color.BLACK)
        assertTrue(plateDarkTransparentImage(file, "image/png"))
        val plated = BitmapFactory.decodeFile(file.path)
        assertEquals(IMAGE_PLATE_COLOR, plated.getPixel(5, 5))
        assertEquals(300, plated.width)
    }

    @Test
    fun lightDrawingsAndOpaquePicturesStayAsTheyWere() {
        listOf(drawing(Color.WHITE), drawing(Color.BLACK, Color.WHITE)).forEach { file ->
            val before = file.readBytes()
            assertFalse(plateDarkTransparentImage(file, "image/png"))
            assertTrue(before.contentEquals(file.readBytes()))
        }
    }

    @Test
    fun animationsAreLeftAlone() {
        assertFalse(plateDarkTransparentImage(drawing(Color.BLACK), "image/gif"))
    }
}
