package dev.tokenmonitor.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.*
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val mode = inputData.getString("mode") ?: if (inputData.getBoolean("history", false)) MODE_HISTORY else MODE_STATS
        val lock = when (mode) {
            MODE_HISTORY -> historyLock
            MODE_DEVICES -> devicesLock
            else -> statsLock
        }
        return lock.withLock { sync(mode) }
    }

    private suspend fun sync(mode: String): Result {
        val store = MonitorStore(applicationContext)
        val revision = store.revision
        if (revision == null) {
            if (mode == MODE_STATS) {
                store.clearWidgetRefreshing()
                WidgetUpdater.updateAll(applicationContext)
            }
            return Result.success()
        }
        var retry = false
        withContext(Dispatchers.IO) {
            val error = try {
                val credentials = store.credentialsFor(revision)
                if (credentials == null) {
                    if (mode == MODE_STATS) store.clearWidgetRefreshing()
                    return@withContext
                }
                val hub = HubClient.forBaseUrl(credentials.baseUrl)
                when (mode) {
                    MODE_HISTORY -> store.recordHistory(revision, hub.history(credentials.secret), "")
                    MODE_DEVICES -> store.recordDeviceHistory(revision, hub.deviceHistory(credentials.secret), "")
                    else -> {
                        store.record(revision, hub.fetch(credentials.secret), "")
                        if (widgetNeedsHistory(UiPrefs(applicationContext).widgetPeriods)) {
                            runCatching { hub.history(credentials.secret) }.getOrNull()?.let { hist ->
                                store.recordHistory(revision, hist, "")
                            }
                        }
                    }
                }
                return@withContext
            } catch (e: HubResponseException) {
                retry = e.status == 429 || e.status in 500..599
                when (e.status) {
                    401, 403 -> "密钥被拒绝，请重新设置"
                    404 -> when (mode) {
                        MODE_HISTORY -> "此 Hub 未提供历史接口"
                        MODE_DEVICES -> "此 Hub 未提供设备历史接口"
                        else -> "找不到统计接口，请检查 Hub 地址"
                    }
                    else -> "Hub 返回 HTTP ${e.status}"
                }
            } catch (_: IOException) {
                retry = true
                "连接 Hub 失败，请检查地址或网络"
            } catch (_: GeneralSecurityException) {
                "请重新保存 Hub 密钥"
            } catch (_: IllegalArgumentException) {
                "Hub 地址或返回数据异常"
            }
            when (mode) {
                MODE_HISTORY -> store.recordHistory(revision, null, error)
                MODE_DEVICES -> store.recordDeviceHistory(revision, null, error)
                else -> store.record(revision, null, error)
            }
        }
        if (mode == MODE_STATS || (mode == MODE_HISTORY && widgetNeedsHistory(UiPrefs(applicationContext).widgetPeriods))) {
            WidgetUpdater.updateAll(applicationContext)
        }
        return if (retry && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private val statsLock = Mutex()
        private val historyLock = Mutex()
        private val devicesLock = Mutex()
        private const val PERIODIC = "token-monitor-periodic"
        private const val MODE_STATS = "stats"
        private const val MODE_HISTORY = "history"
        private const val MODE_DEVICES = "devices"
        const val IMMEDIATE = "token-monitor-now"
        const val HISTORY = "token-monitor-history"
        const val DEVICES = "token-monitor-devices"

        fun hasAnyWidgets(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val usageIds = manager.getAppWidgetIds(ComponentName(context, TokenWidgetReceiver::class.java))
            val quotaIds = manager.getAppWidgetIds(ComponentName(context, QuotaWidgetReceiver::class.java))
            return usageIds.isNotEmpty() || quotaIds.isNotEmpty()
        }

        fun refresh(context: Context, history: Boolean = false, replace: Boolean = true) {
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            val mode = if (history) MODE_HISTORY else MODE_STATS
            WorkManager.getInstance(context).enqueueUniqueWork(
                if (history) HISTORY else IMMEDIATE,
                policy,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setInputData(workDataOf("history" to history, "mode" to mode))
                    .build()
            )
        }

        fun refreshDevices(context: Context, replace: Boolean = false) {
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork(
                DEVICES,
                policy,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setInputData(workDataOf("mode" to MODE_DEVICES))
                    .build()
            )
        }

        fun schedule(context: Context) {
            if (!hasAnyWidgets(context)) return
            val request = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                .setInitialDelay(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun stopPeriodicIfUnused(context: Context) {
            if (!hasAnyWidgets(context)) stopPeriodic(context)
        }

        fun stopPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}
