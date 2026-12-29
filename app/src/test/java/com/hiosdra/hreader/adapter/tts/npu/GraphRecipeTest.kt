package com.hiosdra.hreader.adapter.tts.npu

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

class GraphRecipeTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `graph transformations use offsets into the original tensors`() {
        val input = littleEndian(42)
            .put(byteArrayOf(-2, 3, 5, 1))
            .putFloat(0.5f).putFloat(2f)
            .put(byteArrayOf(1, -3))
            .putFloat(1f).putFloat(2f).putFloat(4f).putFloat(8f)
            .putFloat(16f).putFloat(32f).putFloat(64f).array()
        val expected = littleEndian(39).put(7).put(5).put(1)
            .putFloat(-1.5f).putFloat(1f).putFloat(16f).putFloat(8f)
            .putFloat(1f).putFloat(8f).putFloat(64f).putFloat(0.5f).putFloat(0.25f).array()
        val recipe = recipe(input, expected) {
            writeByte(2)
            writeInt(1)
            writeByte(7)
            operation(1, 2, 2)
            operation(3, 16, 0, 4, 12, 2)
            operation(4, 12, 14, 12)
            operation(5, 8, 18)
        }
        val model = folder.newFile().apply { writeBytes(input) }
        val output = folder.newFile()
        GraphSource(model).use { source ->
            repeat(2) {
                source.applyRecipe(recipe.inputStream(), output)
                assertArrayEquals(expected, output.readBytes())
                assertArrayEquals(input, model.readBytes())
            }
        }
    }

    @Test
    fun `both an unknown source and a wrong generated graph are refused`() {
        val model = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
        val output = folder.newFile()
        GraphSource(model).use { source ->
            for (input in listOf(byteArrayOf(1), byteArrayOf(2))) {
                val recipe = recipe(input, byteArrayOf(3)) { operation(1, 1, 0) }
                assertThrows(IllegalArgumentException::class.java) {
                    source.applyRecipe(recipe.inputStream(), output)
                }
            }
        }
    }

    private fun littleEndian(length: Int) = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)

    private fun DataOutputStream.operation(opcode: Int, vararg args: Int) {
        writeByte(opcode)
        args.forEach(::writeInt)
    }

    private fun recipe(input: ByteArray, expected: ByteArray, instructions: DataOutputStream.() -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        val digest = MessageDigest.getInstance("SHA-256")
        DataOutputStream(GZIPOutputStream(bytes)).use {
            it.writeInt(0x48525001)
            it.write(digest.digest(input))
            it.writeInt(expected.size)
            it.write(digest.digest(expected))
            it.instructions()
        }
        return bytes.toByteArray()
    }
}
