package com.hiosdra.hreader.adapter.tts.npu

import android.os.Build
import android.os.PowerManager
import android.os.Process
import com.hiosdra.hreader.core.application.tts.TtsModel
import java.util.EnumMap
import kotlin.math.abs

internal object GpuDevice {
    fun isCandidate(power: PowerManager): Boolean = isCandidate(
        Process.is64Bit(),
        Build.SUPPORTED_ABIS.firstOrNull(),
        power.currentThermalStatus
    )

    fun isCandidate(is64Bit: Boolean, abi: String?, thermalStatus: Int): Boolean =
        is64Bit && abi == "arm64-v8a" && thermalStatus < PowerManager.THERMAL_STATUS_MODERATE
}

internal object Snapdragon {
    private val platform = Regex("""(?:qualcomm|qti|qcom|snapdragon|(?:sm|sdm|msm|sc|qcs|qcm)\d)""", RegexOption.IGNORE_CASE)

    fun isCandidate(power: PowerManager): Boolean {
        val hasSocInfo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return isCandidate(
            Process.is64Bit(), Build.SUPPORTED_ABIS.firstOrNull(), power.currentThermalStatus,
            if (hasSocInfo) Build.SOC_MANUFACTURER else "",
            if (hasSocInfo) Build.SOC_MODEL else "",
            Build.HARDWARE
        )
    }

    fun isCandidate(
        is64Bit: Boolean,
        abi: String?,
        thermalStatus: Int,
        manufacturer: String,
        model: String,
        hardware: String
    ): Boolean = GpuDevice.isCandidate(is64Bit, abi, thermalStatus) &&
        listOf(manufacturer, model, hardware).any { platform.matchesAt(it.trimStart(), 0) }
}

internal object HtpProbe {
    private const val WIDTH = 32
    private const val TOLERANCE = 0.0001f

    fun input() = FloatArray(WIDTH, ::value)

    fun accepts(result: FloatArray): Boolean = result.size == WIDTH && result.indices.all {
        val x = value(it)
        abs(result[it] - (x * x + x)) <= TOLERANCE
    }

    private fun value(index: Int) = (index - WIDTH / 2) * 0.25f
}

internal class NpuAvailability {
    private val retryAfter = EnumMap<TtsModel, Long>(TtsModel::class.java)

    @Synchronized
    fun canTry(model: TtsModel, now: Long): Boolean =
        model != TtsModel.ANDROID && now >= (retryAfter[model] ?: 0L)

    @Synchronized
    fun failed(model: TtsModel, now: Long, deviceFailure: Boolean = false) {
        val retryAt = now + 10 * 60_000L
        if (deviceFailure) TtsModel.entries.forEach { retryAfter[it] = retryAt }
        else retryAfter[model] = retryAt
    }
}
