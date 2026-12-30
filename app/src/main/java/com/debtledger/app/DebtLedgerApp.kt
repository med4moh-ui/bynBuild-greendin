package com.debtledger.app

import android.app.Application
import android.util.Log
import com.debtledger.app.data.prefs.PrefsStore
import com.debtledger.app.data.repository.SettingsRepository
import com.debtledger.app.data.usecase.SeedDefaultsUseCase
import com.debtledger.app.util.CrashReporter
import com.debtledger.app.work.Notifier
import com.debtledger.app.work.Scheduler
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class DebtLedgerApp : Application() {
    @Inject lateinit var seedDefaults: SeedDefaultsUseCase
    @Inject lateinit var settingsRepo: SettingsRepository
    @Inject lateinit var prefs: PrefsStore

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        runCatching { Notifier.createChannels(this) }.onFailure { Log.e("DebtLedger", "channels", it) }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                cleanTemporaryFiles()
                seedDefaults()
                Scheduler.syncBackup(this@DebtLedgerApp, settingsRepo.getBackup())
                Scheduler.syncNotifications(this@DebtLedgerApp, prefs.notif.first())
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("DebtLedger", "startup task failed", e)
            }
        }
    }

    /** يحذف ملفات التصدير والتصوير المؤقتة الأقدم من 24 ساعة. */
    private fun cleanTemporaryFiles() {
        val limit = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        listOf("exports", "captures", "restore", "restore_db").forEach { name ->
            File(cacheDir, name).listFiles()?.forEach { f -> if (f.lastModified() < limit) f.deleteRecursively() }
        }
    }
}
