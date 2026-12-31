package com.hiosdra.hreader.entrypoint.worker

import androidx.work.ListenableWorker
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.domain.service.isWithinQuietHours
import java.time.Clock
import java.time.LocalTime

internal fun ListenableWorker.isSilencedByQuietHours(preferences: SyncPreferences, clock: Clock): Boolean {
    if (inputData.getBoolean(KEY_IGNORE_QUIET_HOURS, false)) return false
    if (!preferences.getQuietHoursEnabled()) return false
    return isWithinQuietHours(
        hour = LocalTime.now(clock).hour,
        startHour = preferences.getQuietHoursStartHour(),
        endHour = preferences.getQuietHoursEndHour()
    )
}
