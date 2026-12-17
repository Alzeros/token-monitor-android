package dev.tokenmonitor.widget

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal object WidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        runCatching { TokenWidget().updateAll(app) }
        runCatching { QuotaWidget().updateAll(app) }
    }

    fun scheduleUpdateAll(context: Context) {
        val app = context.applicationContext
        scope.launch { updateAll(app) }
    }

    fun openTargetIntent(context: Context, tabIndex: Int, isConfigured: Boolean): Intent {
        if (!isConfigured) {
            return Intent(context, SettingsActivity::class.java).apply {
                action = "dev.tokenmonitor.widget.OPEN_SETTINGS"
                putExtra(SettingsActivity.EXTRA_INITIAL_SECTION, SettingsActivity.SECTION_HUB)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
        return Intent(context, DashboardActivity::class.java).apply {
            action = "dev.tokenmonitor.widget.OPEN_TAB_$tabIndex"
            putExtra(DashboardActivity.EXTRA_INITIAL_TAB, tabIndex)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
    }
}

class RefreshWidgetsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext
        val store = MonitorStore(app)
        if (!store.isConfigured) {
            store.clearWidgetRefreshing()
            WidgetUpdater.updateAll(app)
            return
        }
        store.markWidgetRefreshing()
        WidgetUpdater.updateAll(app)
        SyncWorker.refresh(app, history = false, replace = true)
    }
}
