package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.application.tts.TtsModelCatalog
import com.hiosdra.hreader.core.application.tts.TtsEngineFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TtsModelPackageCatalogTest {
    @Test
    fun `registers a package for every non bundled catalog model`() {
        TtsModelCatalog.models
            .filterNot(TtsModel::bundled)
            .forEach { model -> assertNotNull(model.name, TtsModelPackageCatalog.packageFor(model)) }
    }

    @Test
    fun `registers one package for every neural model`() {
        assertEquals("supertonic", TtsModelPackageCatalog.directoryName(TtsModel.SUPERTONIC))
        assertEquals("kokoro-v1_0", TtsModelPackageCatalog.directoryName(TtsModel.KOKORO))
        assertEquals(
            "vits-coqui-pl-mai_female",
            TtsModelPackageCatalog.directoryName(TtsModel.COQUI_PL_MAI_FEMALE)
        )
        assertNull(TtsModelPackageCatalog.packageFor(TtsModel.ANDROID))
    }

    @Test
    fun `keeps package engine family data typed`() {
        assertTrue(TtsModelPackageCatalog.packageFor(TtsModel.SUPERTONIC)?.engineFiles is SherpaModelFiles.Supertonic)
        val kokoro = checkNotNull(TtsModelPackageCatalog.packageFor(TtsModel.KOKORO))
        assertTrue(kokoro.engineFiles is SherpaModelFiles.Kokoro)
        assertEquals("kokoro-multi-lang-v1_0-2026-12-26.tar.bz2", kokoro.archive?.name)
        assertEquals(349_894_751L, kokoro.archive?.size)
        assertEquals(
            "554078e536e7f426be00f3bda601307dbc26b3baa3607af962abe61fe167c25c",
            kokoro.archive?.sha256
        )
        val coqui = TtsModelPackageCatalog.packageFor(TtsModel.COQUI_PL_MAI_FEMALE)
        assertTrue(coqui?.engineFiles is SherpaModelFiles.Vits)
        assertEquals(listOf("model.onnx", "tokens.txt"), coqui?.files?.map(RemoteFile::name))
        assertNull(coqui?.archive)
        TtsModelCatalog.models
            .filter { it.family == TtsEngineFamily.VITS }
            .forEach { model ->
                assertTrue(TtsModelPackageCatalog.packageFor(model)?.engineFiles is SherpaModelFiles.Vits)
            }
    }

    @Test
    fun `an installed voice stays usable while its supplemental file is missing`() {
        val root = Files.createTempDirectory("hreader-tts-package").toFile()
        try {
            val addition = RemoteFile("addition", "https://example.invalid/addition", "hash", 2)
            val packageDefinition = TtsModelPackage(
                directoryName = "test",
                engineFiles = SherpaModelFiles.Vits("model.onnx", "tokens.txt"),
                requiredFiles = listOf("model.onnx"),
                supplementalFiles = listOf(addition)
            )
            root.resolve("model.onnx").writeText("123")

            assertTrue(packageDefinition.isComplete(root))
            assertFalse(addition.isPresent(root))

            root.resolve("addition").writeText("12")
            assertTrue(addition.isPresent(root))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a language is read only with its own file`() {
        val root = Files.createTempDirectory("hreader-tts-package").toFile()
        try {
            val kokoro = checkNotNull(TtsModelPackageCatalog.packageFor(TtsModel.KOKORO))
            assertTrue(kokoro.canRead("en", root))
            assertTrue(kokoro.canRead("es", root))
            assertFalse(kokoro.canRead("fr", root))
            assertFalse(kokoro.canRead("ja", root))
            assertTrue(kokoro.supplementalFiles.containsAll(kokoro.languageFiles.values))

            val readings = kokoro.languageFiles.getValue("ja")
            java.io.RandomAccessFile(root.resolve(readings.name), "rw").use { it.setLength(readings.size) }
            assertTrue(kokoro.canRead("ja", root))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `preflight includes model bytes and staging headroom`() {
        val packageDefinition =
            checkNotNull(TtsModelPackageCatalog.packageFor(TtsModel.SUPERTONIC))
        val downloadBytes =
            (packageDefinition.archive?.size ?: 0L) +
                packageDefinition.files.sumOf(RemoteFile::size) +
                packageDefinition.supplementalFiles.sumOf(RemoteFile::size)
        val requiredBytes = packageDefinition.requiredStorageBytes()

        assertTrue(requiredBytes > downloadBytes)
        assertTrue(requiredBytes - downloadBytes >= 128L * 1024 * 1024)
        assertFalse(hasEnoughTtsModelStorage(downloadBytes, requiredBytes))
        assertTrue(hasEnoughTtsModelStorage(requiredBytes, requiredBytes))
    }

    @Test
    fun `installed package requires expected downloaded file sizes`() {
        val root = Files.createTempDirectory("hreader-tts-package").toFile()
        try {
            val packageDefinition = TtsModelPackage(
                directoryName = "test",
                engineFiles = SherpaModelFiles.Vits("model.onnx", "tokens.txt"),
                requiredFiles = listOf("model.onnx"),
                files = listOf(RemoteFile("model.onnx", "https://example.invalid/model", "hash", 3))
            )
            val model = root.resolve("model.onnx")

            model.writeText("12")
            assertFalse(packageDefinition.isComplete(root))

            model.writeText("123")
            assertTrue(packageDefinition.isComplete(root))
        } finally {
            root.deleteRecursively()
        }
    }
}
