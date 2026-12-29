package com.hiosdra.hreader.adapter.tts.npu

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

internal class GraphSource(file: File) : AutoCloseable {
    private val source = RandomAccessFile(file, "r")
    private val data by lazy {
        source.channel.map(FileChannel.MapMode.READ_ONLY, 0, source.length())
            .order(ByteOrder.LITTLE_ENDIAN)
    }
    private val hash by lazy {
        MessageDigest.getInstance("SHA-256").apply { update(data.duplicate()) }.digest()
    }

    fun applyRecipe(recipe: InputStream, target: File) {
        DataInputStream(GZIPInputStream(recipe.buffered())).use { input ->
            require(input.readInt() == FORMAT)
            require(hash.contentEquals(input.readHash()))
            val size = input.readInt()
            val expected = input.readHash()
            val digest = MessageDigest.getInstance("SHA-256")
            DigestOutputStream(target.outputStream().buffered(BLOCK), digest).use { output ->
                expand(input, output, size)
            }
            require(target.length() == size.toLong() && digest.digest().contentEquals(expected))
        }
    }

    private fun expand(input: DataInputStream, output: OutputStream, size: Int) {
        val buffer = ByteArray(BLOCK)
        val floats = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        var remaining = size
        while (remaining > 0) {
            val kind = input.readUnsignedByte()
            val length = input.readInt()
            require(length in 1..remaining)
            remaining -= length
            when (kind) {
                COPY, LITERAL -> {
                    if (kind == COPY) data.position(input.readInt())
                    var left = length
                    while (left > 0) {
                        val count = minOf(left, buffer.size)
                        if (kind == COPY) data.get(buffer, 0, count) else input.readFully(buffer, 0, count)
                        output.write(buffer, 0, count)
                        left -= count
                    }
                }
                DEQUANTIZE -> {
                    val weights = input.readInt()
                    val scales = input.readInt()
                    val zeros = input.readInt()
                    val channels = input.readInt()
                    val width = length / Float.SIZE_BYTES / channels
                    require(width in 1..floats.capacity() && width * channels * Float.SIZE_BYTES == length)
                    repeat(channels) { channel ->
                        val scale = data.getFloat(scales + channel * Float.SIZE_BYTES)
                        val zero = data.get(zeros + channel).toInt()
                        val offset = weights + channel * width
                        for (i in 0 until width) {
                            floats.put(i, (data.get(offset + i) - zero) * scale)
                        }
                        output.write(buffer, 0, width * Float.SIZE_BYTES)
                    }
                }
                STRIDE, RECIPROCAL -> {
                    val offset = input.readInt()
                    val stride = if (kind == STRIDE) input.readInt() else Float.SIZE_BYTES
                    require(length <= buffer.size && length % Float.SIZE_BYTES == 0)
                    repeat(length / Float.SIZE_BYTES) { i ->
                        val value = data.getFloat(offset + i * stride)
                        floats.put(i, if (kind == RECIPROCAL) 1f / value else value)
                    }
                    output.write(buffer, 0, length)
                }
                else -> error("Unsupported graph operation")
            }
        }
        check(input.read() == -1)
    }

    override fun close() = source.close()

    private fun DataInputStream.readHash() = ByteArray(32).also { readFully(it) }

    private companion object {
        const val BLOCK = 64 * 1024
        const val FORMAT = 0x48525001
        const val COPY = 1
        const val LITERAL = 2
        const val DEQUANTIZE = 3
        const val STRIDE = 4
        const val RECIPROCAL = 5
    }
}
