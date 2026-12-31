package com.hiosdra.hreader.adapter.tts.npu

import android.os.PowerManager
import com.hiosdra.hreader.core.application.tts.TtsModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NpuSupportTest {
    @Test
    fun `Qualcomm identifiers allow new chipsets and different OEM spellings to try HTP`() {
        for (vendor in listOf("QTI", "qcom", "  Qualcomm Technologies, Inc.", "QUALCOMM")) {
            assertTrue(vendor, candidate(manufacturer = vendor))
        }
        for (model in listOf("SM8350", "SM8650-AC", "sm8750", "SM8850", "SM7675", "SM6450", "Snapdragon 8 Elite")) {
            assertTrue(model, candidate(model = model))
        }
    }

    @Test
    fun `older Android devices can be identified by their hardware`() {
        assertTrue(candidate(hardware = "qcom"))
        assertTrue(candidate(hardware = "msm8998"))
        assertFalse(candidate(hardware = "exynos2400"))
        assertFalse(candidate(hardware = "mt6989"))
    }

    @Test
    fun `a phone model number does not identify a Snapdragon`() {
        assertFalse(candidate(manufacturer = "Samsung", model = "SM-S921B", hardware = "s5e9945"))
        assertFalse(candidate(manufacturer = "Google", model = "Tensor G4"))
        assertFalse(candidate(manufacturer = "MediaTek", model = "Dimensity"))
        assertFalse(candidate())
    }

    @Test
    fun `any cool arm64 device can try WebGPU`() {
        assertTrue(GpuDevice.isCandidate(is64Bit = true, abi = "arm64-v8a", thermalStatus = PowerManager.THERMAL_STATUS_NONE))
        assertTrue(GpuDevice.isCandidate(is64Bit = true, abi = "arm64-v8a", thermalStatus = PowerManager.THERMAL_STATUS_LIGHT))
        assertFalse(GpuDevice.isCandidate(is64Bit = true, abi = "arm64-v8a", thermalStatus = PowerManager.THERMAL_STATUS_MODERATE))
        assertFalse(GpuDevice.isCandidate(is64Bit = false, abi = "arm64-v8a", thermalStatus = PowerManager.THERMAL_STATUS_NONE))
        assertFalse(GpuDevice.isCandidate(is64Bit = true, abi = "x86_64", thermalStatus = PowerManager.THERMAL_STATUS_NONE))
        assertFalse(GpuDevice.isCandidate(is64Bit = true, abi = null, thermalStatus = PowerManager.THERMAL_STATUS_NONE))
    }

    @Test
    fun `only a cool arm64 process can start QNN`() {
        assertTrue(candidate(model = "SM8550", thermalStatus = PowerManager.THERMAL_STATUS_LIGHT))
        assertFalse(candidate(model = "SM8550", thermalStatus = PowerManager.THERMAL_STATUS_MODERATE))
        assertFalse(candidate(model = "SM8550", thermalStatus = PowerManager.THERMAL_STATUS_CRITICAL))
        assertFalse(candidate(model = "SM8550", is64Bit = false))
        assertFalse(candidate(model = "SM8550", abi = "armeabi-v7a"))
        assertFalse(candidate(model = "SM8550", abi = "x86_64"))
        assertFalse(candidate(model = "SM8550", abi = null))
    }

    @Test
    fun `HTP output allows device rounding but rejects a wrong shape or invalid arithmetic`() {
        val exact = HtpProbe.input().map { it * it + it }.toFloatArray()
        assertTrue(HtpProbe.accepts(exact))
        val rounded = exact.map { Math.nextUp(it) }.toFloatArray()
        assertTrue(HtpProbe.accepts(rounded))
        assertFalse(HtpProbe.accepts(rounded.copyOf(31)))
        assertFalse(HtpProbe.accepts(rounded.copyOf(33)))
        assertFalse(HtpProbe.accepts(FloatArray(32)))
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 12.01f)) {
            assertFalse(HtpProbe.accepts(exact.copyOf().apply { this[0] = invalid }))
        }
    }

    @Test
    fun `an unavailable HTP pauses all three voices without permanently disabling acceleration`() {
        val support = NpuAvailability()
        val models = listOf(TtsModel.COQUI_PL_MAI_FEMALE, TtsModel.SUPERTONIC, TtsModel.KOKORO)
        assertTrue(models.all { support.canTry(it, 0) })
        support.failed(TtsModel.KOKORO, 1000, deviceFailure = true)
        assertTrue(models.none { support.canTry(it, 600_999) })
        assertTrue(models.all { support.canTry(it, 601_000) })
        assertFalse(support.canTry(TtsModel.ANDROID, 601_000))
    }

    @Test
    fun `an unsupported graph does not block the other voices`() {
        val support = NpuAvailability()
        support.failed(TtsModel.SUPERTONIC, 1000)
        assertFalse(support.canTry(TtsModel.SUPERTONIC, 1001))
        assertTrue(support.canTry(TtsModel.COQUI_PL_MAI_FEMALE, 1001))
        assertTrue(support.canTry(TtsModel.KOKORO, 1001))
        assertTrue(support.canTry(TtsModel.SUPERTONIC, 601_000))
    }

    private fun candidate(
        manufacturer: String = "",
        model: String = "",
        hardware: String = "",
        abi: String? = "arm64-v8a",
        is64Bit: Boolean = true,
        thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE
    ) = Snapdragon.isCandidate(is64Bit, abi, thermalStatus, manufacturer, model, hardware)
}
