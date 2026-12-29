package com.hiosdra.hreader.bootstrap

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.hiosdra.hreader.BuildConfig
import com.hiosdra.hreader.adapter.observability.ErrorReportingManager
import com.hiosdra.hreader.bootstrap.di.appModule
import com.hiosdra.hreader.bootstrap.di.networkModule
import com.hiosdra.hreader.core.application.port.out.PreferenceWriteBarrier
import com.hiosdra.hreader.core.application.usecase.settings.SmartFeaturesUseCase
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.entrypoint.notification.NotificationChannels
import com.hiosdra.hreader.entrypoint.worker.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

private const val TAG = "MyApplication"

class MyApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        if (getProcessName() == "$packageName:tts_npu") return

        val koin = startKoin {
            if (BuildConfig.DEBUG) {
                androidLogger()
            }
            androidContext(this@MyApplication)
            workManagerFactory()
            modules(appModule, networkModule)
        }.koin
        val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                startupScope.launch {
                    val result = runCatchingCancellable {
                        koin.get<PreferenceWriteBarrier>().awaitWrites()
                    }
                    result.exceptionOrNull()?.let { error ->
                        Log.e(TAG, "Could not flush preference writes on app stop", error)
                    }
                }
                val syncScheduler = koin.get<SyncScheduler>()
                syncScheduler.uploadReadStatuses()
                syncScheduler.enqueueBackgroundSyncChain()
            }
        })
        startupScope.launch {
            koin.get<PreferenceWriteBarrier>().awaitReady()
            NotificationChannels.ensure(this@MyApplication)
            koin.get<SmartFeaturesUseCase>().restoreDisabledState()
            koin.get<ErrorReportingManager>().initialize()
            val syncScheduler = koin.get<SyncScheduler>()
            syncScheduler.schedulePeriodicSync()
            syncScheduler.start()
        }
    }
}
