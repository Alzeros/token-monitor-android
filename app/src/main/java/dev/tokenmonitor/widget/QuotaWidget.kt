package dev.tokenmonitor.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight

class QuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = QuotaWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        SyncWorker.schedule(context)
        if (MonitorStore(context).isConfigured) SyncWorker.refresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        SyncWorker.stopPeriodicIfUnused(context)
    }
}

class QuotaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = MonitorStore(context)
        val uiPrefs = UiPrefs(context)
        provideContent {
            val storeState by remember { store.storeChanges() }.collectAsState(initial = store.readStoreSnapshot())
            val uiState by remember { uiPrefs.changes() }.collectAsState(initial = uiPrefs.readSnapshot())
            val dashboard = remember(storeState.dashboardJson) {
                storeState.dashboardJson?.let { runCatching { Dashboard.parse(it) }.getOrNull() }
            }
            val snap = buildQuotaWidgetSnapshot(
                isConfigured = storeState.isConfigured,
                dashboard = dashboard,
                updatedMillis = storeState.legacy.updated,
                errorMessage = storeState.legacy.message,
                refreshingSince = storeState.refreshingSince
            )
            val palette = WidgetThemes.of(uiState.resolvedWidgetTheme, uiState.widgetTranslucent)
            val size = LocalSize.current
            val tier = quotaSizeTier(size.height.value)
            val inset = if (tier == QuotaSizeTier.STRIP_4X1) {
                singleRowWidgetInsetDp(UsageSizeTier.STRIP_4X1, uiState.widgetAlignSingleRow)
            } else {
                WidgetInset()
            }
            val openAction = actionStartActivity(
                WidgetUpdater.openTargetIntent(context, tabIndex = 3, isConfigured = snap.isConfigured)
            )

            Box(
                modifier = GlanceModifier.fillMaxSize().padding(
                    start = inset.startDp.dp,
                    top = inset.topDp.dp,
                    end = inset.endDp.dp,
                    bottom = inset.bottomDp.dp
                )
            ) {
                Box(
                    modifier = GlanceModifier.fillMaxSize()
                        .background(ImageProvider(palette.outerBgRes))
                        .clickable(openAction)
                ) {
                    when {
                        !snap.isConfigured -> UnconfiguredQuota(tier, palette)
                        snap.activeAccounts.isEmpty() -> EmptyQuota(context, snap, tier, palette)
                        tier == QuotaSizeTier.STRIP_4X1 -> Strip4x1(context, snap, size.width.value, palette)
                        else -> CardsList(context, snap, tier, size.width.value, palette)
                    }
                }
            }
        }
    }

    @Composable
    private fun UnconfiguredQuota(tier: QuotaSizeTier, p: WidgetPalette) {
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (tier == QuotaSizeTier.STRIP_4X1) {
                Label("账号额度 · 尚未连接 Hub，点此配置", 11, p.textMuted)
            } else {
                Label("账号额度", 12, p.textPrimary, FontWeight.Bold)
                Spacer(GlanceModifier.height(4.dp))
                Label("尚未连接 Hub · 点此前往设置", 11, p.textMuted)
            }
        }
    }

    @Composable
    private fun EmptyQuota(
        context: Context,
        snap: QuotaWidgetSnapshot,
        tier: QuotaSizeTier,
        p: WidgetPalette
    ) {
        val subtitle = if (snap.inactiveCount > 0) {
            "已收纳 ${snap.inactiveCount} 个未启用账号 · 点此查看"
        } else {
            "等待桌面端上报额度窗口"
        }
        if (tier == QuotaSizeTier.STRIP_4X1) {
            Row(
                modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Label("暂无有效额度", 12, p.textPrimary, FontWeight.Bold)
                    Spacer(GlanceModifier.height(2.dp))
                    Label(subtitle, 10, p.textMuted)
                }
                Spacer(GlanceModifier.width(8.dp))
                RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 26, iconDp = 13)
            }
            return
        }

        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            QuotaHeader(context, snap, p)
            Spacer(GlanceModifier.height(8.dp))
            Column(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight()
                    .background(ImageProvider(p.subCardBgRes))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Label("暂无有效额度窗口", 12, p.textPrimary, FontWeight.Bold)
                Spacer(GlanceModifier.height(4.dp))
                Label(subtitle, 11, p.textMuted)
            }
        }
    }

    @Composable
    private fun Strip4x1(
        context: Context,
        snap: QuotaWidgetSnapshot,
        widgetWidthDp: Float,
        p: WidgetPalette
    ) {
        val account = selectQuotaCards(snap.activeAccounts, QuotaSizeTier.STRIP_4X1).firstOrNull() ?: return
        val window = account.windows.firstOrNull() ?: return
        val barColor = p.levelColor(window.level)
        val badgeBmp = WidgetGraphics.brandBadgeBitmap(context, account.brand, p, sizeDp = 26, iconDp = 15, radiusDp = 7)
        val barWidthDp = (widgetWidthDp - 96f).toInt().coerceIn(80, 320)

        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(badgeBmp),
                contentDescription = account.title,
                modifier = GlanceModifier.size(26.dp)
            )
            Spacer(GlanceModifier.width(9.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(
                        "${account.title} · ${window.label}",
                        11,
                        p.textPrimary,
                        FontWeight.Bold,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Label(window.remainingText, 11, barColor, FontWeight.Bold)
                }
                if (window.ratio != null) {
                    Spacer(GlanceModifier.height(4.dp))
                    val barBmp = WidgetGraphics.progressBarBitmap(context, window.ratio, barColor, p.track, barWidthDp, 5)
                    Image(
                        provider = ImageProvider(barBmp),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier.fillMaxWidth().height(5.dp)
                    )
                }
                val bottomHint = window.compactReset ?: if (snap.isRefreshing) "刷新中…" else formatWidgetClock(snap.updatedMillis)
                if (bottomHint.isNotEmpty()) {
                    Spacer(GlanceModifier.height(3.dp))
                    Label(bottomHint, 10, p.textMuted)
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 26, iconDp = 13)
        }
    }

    @Composable
    private fun CardsList(
        context: Context,
        snap: QuotaWidgetSnapshot,
        tier: QuotaSizeTier,
        widgetWidthDp: Float,
        p: WidgetPalette
    ) {
        val cards = selectQuotaCards(snap.activeAccounts, tier)
        val barWidthDp = (widgetWidthDp - 44f).toInt().coerceIn(100, 340)

        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 10.dp)
        ) {
            QuotaHeader(context, snap, p)
            Spacer(GlanceModifier.height(7.dp))
            cards.forEachIndexed { idx, acc ->
                if (idx > 0) Spacer(GlanceModifier.height(6.dp))
                AccountSubCard(context, acc, barWidthDp, p)
            }
        }
    }

    @Composable
    private fun QuotaHeader(context: Context, snap: QuotaWidgetSnapshot, p: WidgetPalette) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val countSuffix = if (snap.activeAccounts.isNotEmpty()) " · ${snap.activeAccounts.size} 有效" else ""
            Label("账号额度$countSuffix", 12, p.textPrimary, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
            val meta = when {
                snap.isRefreshing -> "刷新中…"
                snap.errorMessage.isNotBlank() && snap.updatedMillis > 0L -> "异常 · ${formatWidgetClock(snap.updatedMillis)}"
                snap.errorMessage.isNotBlank() -> "同步异常"
                snap.updatedMillis > 0L -> formatWidgetClock(snap.updatedMillis)
                else -> ""
            }
            if (meta.isNotEmpty()) {
                Label(meta, 10, if (snap.errorMessage.isNotBlank() && !snap.isRefreshing) p.warnColor else p.textMuted)
                Spacer(GlanceModifier.width(6.dp))
            }
            RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 22, iconDp = 12)
        }
    }

    @Composable
    private fun AccountSubCard(
        context: Context,
        acc: QuotaAccountCard,
        barWidthDp: Int,
        p: WidgetPalette
    ) {
        val badgeBmp = WidgetGraphics.brandBadgeBitmap(context, acc.brand, p, sizeDp = 20, iconDp = 12, radiusDp = 6)
        Column(
            modifier = GlanceModifier.fillMaxWidth()
                .background(ImageProvider(p.subCardBgRes))
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(badgeBmp),
                    contentDescription = acc.title,
                    modifier = GlanceModifier.size(20.dp)
                )
                Spacer(GlanceModifier.width(6.dp))
                Label(acc.title, 11, p.textPrimary, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                if (acc.stale) {
                    Spacer(GlanceModifier.width(6.dp))
                    PillChip("延迟", p.warnChipBgRes, p.warnColor)
                } else if (!acc.planLabel.isNullOrBlank()) {
                    Spacer(GlanceModifier.width(6.dp))
                    PillChip(acc.planLabel, p.chipBgRes, p.chipText)
                }
            }

            acc.windows.forEach { win ->
                val barColor = p.levelColor(win.level)
                Spacer(GlanceModifier.height(5.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val leftLabel = listOfNotNull(win.label, win.compactReset).joinToString(" · ")
                    Label(leftLabel, 10, p.textMuted, modifier = GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    Label(win.remainingText, 10, barColor, FontWeight.Bold)
                }
                if (win.ratio != null) {
                    Spacer(GlanceModifier.height(3.dp))
                    val barBmp = WidgetGraphics.progressBarBitmap(context, win.ratio, barColor, p.track, barWidthDp, 5)
                    Image(
                        provider = ImageProvider(barBmp),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier.fillMaxWidth().height(5.dp)
                    )
                }
            }
        }
    }
}
