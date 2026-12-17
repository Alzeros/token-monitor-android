package dev.tokenmonitor.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

class TokenWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TokenWidget()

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

class TokenWidget : GlanceAppWidget() {
    // Exact lets the launcher resize freely and recomposes with the real bounds on ColorOS.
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
            val history = remember(storeState.historyJson) {
                storeState.historyJson?.let { runCatching { History.parse(it) }.getOrNull() }
            }
            val snap = buildUsageWidgetSnapshot(
                isConfigured = storeState.isConfigured,
                dashboard = dashboard,
                legacy = storeState.legacy,
                refreshingSince = storeState.refreshingSince,
                history = history,
                selectedPeriods = uiState.widgetPeriods
            )
            val palette = WidgetThemes.of(uiState.resolvedWidgetTheme, uiState.widgetTranslucent)
            val currency = uiState.currency
            val alignSingleRow = uiState.widgetAlignSingleRow
            val size = LocalSize.current
            val tier = usageSizeTier(size.width.value, size.height.value)
            val inset = singleRowWidgetInsetDp(tier, alignSingleRow)
            val openAction = actionStartActivity(
                WidgetUpdater.openTargetIntent(context, tabIndex = 0, isConfigured = snap.isConfigured)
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
                    if (!snap.isConfigured) {
                        UnconfiguredUsage(tier, palette)
                    } else if (snap.items.size <= 1) {
                        val single = snap.items.first()
                        when (tier) {
                            UsageSizeTier.MINI_1X1 -> Mini1x1(context, snap, single, currency, palette, alignSingleRow)
                            UsageSizeTier.COMPACT_2X1, UsageSizeTier.STRIP_4X1 ->
                                SingleStrip(context, snap, single, uiState.compactNumbers, currency, palette, wide = tier == UsageSizeTier.STRIP_4X1, aligned = alignSingleRow)
                            else ->
                                SingleCard(context, snap, single, uiState.compactNumbers, currency, palette, compact = tier == UsageSizeTier.STACKED_1X2)
                        }
                    } else {
                        when (tier) {
                            UsageSizeTier.MINI_1X1 -> Mini1x1(context, snap, snap.items[0], currency, palette, alignSingleRow)
                            UsageSizeTier.STACKED_1X2 -> Stacked1x2(context, snap, snap.items[0], snap.items[1], currency, palette)
                            UsageSizeTier.COMPACT_2X1 -> Compact2x1(context, snap, snap.items[0], snap.items[1], currency, palette, alignSingleRow)
                            UsageSizeTier.STACKED_2X2 -> Stacked2x2(context, snap, snap.items, size.height.value, currency, palette)
                            UsageSizeTier.STRIP_4X1 -> Strip4x1(context, snap, snap.items[0], snap.items[1], uiState.compactNumbers, currency, palette, alignSingleRow)
                            UsageSizeTier.CARD_4X2 -> Card4x2(context, snap, snap.items, uiState.compactNumbers, currency, palette, showThird = false)
                            UsageSizeTier.TALL_4X3 -> Card4x2(context, snap, snap.items, uiState.compactNumbers, currency, palette, showThird = snap.items.size >= 3)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun UnconfiguredUsage(tier: UsageSizeTier, p: WidgetPalette) {
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (tier == UsageSizeTier.MINI_1X1) {
                Label("未配置", 11, p.textPrimary, FontWeight.Bold)
                Spacer(GlanceModifier.height(2.dp))
                Label("点此设置", 10, p.accent, FontWeight.Medium)
            } else {
                Label("Token Monitor", 12, p.textPrimary, FontWeight.Bold)
                Spacer(GlanceModifier.height(4.dp))
                Label("尚未连接 Hub · 点此配置", 11, p.textMuted)
            }
        }
    }

    @Composable
    private fun Mini1x1(
        context: Context,
        snap: UsageWidgetSnapshot,
        item: WidgetPeriodItem,
        currency: CurrencyConfig,
        p: WidgetPalette,
        aligned: Boolean
    ) {
        val tokens = formatTokens(item.tokens, compact = true)
        val cost = formatCompactMoney(item.costUsd, narrow = true, currency = currency)
        val fontSize = usageTokenFontSizeSp(tokens, UsageSizeTier.MINI_1X1, alignedCompact = aligned)
        val metaSp = if (aligned) 9 else 10
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(
                horizontal = if (aligned) 5.dp else 7.dp,
                vertical = if (aligned) 4.dp else 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(context, dotColorFor(snap, p), if (aligned) 4 else 5)
                Spacer(GlanceModifier.width(3.dp))
                Label(item.label, metaSp, p.textMuted)
            }
            Spacer(GlanceModifier.height(if (aligned) 1.dp else 2.dp))
            Label(tokens, fontSize, p.textPrimary, FontWeight.Bold)
            Spacer(GlanceModifier.height(1.dp))
            Label(cost, metaSp, p.accent, FontWeight.Bold)
        }
    }

    @Composable
    private fun SingleStrip(
        context: Context,
        snap: UsageWidgetSnapshot,
        item: WidgetPeriodItem,
        compactNumbers: Boolean,
        currency: CurrencyConfig,
        p: WidgetPalette,
        wide: Boolean,
        aligned: Boolean
    ) {
        val tokens = formatTokens(item.tokens, compact = if (wide) compactNumbers else true)
        val cost = formatCompactMoney(item.costUsd, narrow = !wide, currency = currency)
        val fontSize = if (wide) {
            usageTokenFontSizeSp(tokens, UsageSizeTier.CARD_4X2) - if (aligned) 2 else 0
        } else {
            usageTokenFontSizeSp(tokens, UsageSizeTier.STRIP_4X1) - if (aligned) 2 else 0
        }
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(
                horizontal = if (wide) 14.dp else 10.dp,
                vertical = if (aligned) 5.dp else 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.height(if (aligned) 16.dp else 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDot(context, dotColorFor(snap, p), 5)
                    Spacer(GlanceModifier.width(5.dp))
                    Label("${item.label}用量", if (aligned) 10 else 11, p.textMuted)
                    Spacer(GlanceModifier.width(5.dp))
                    PillChip(cost, p.chipBgRes, p.chipText)
                }
                Spacer(GlanceModifier.height(if (aligned) 1.dp else 2.dp))
                Label(tokens, fontSize, p.textPrimary, FontWeight.Bold)
            }
            Spacer(GlanceModifier.width(8.dp))
            RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = if (wide) 26 else 22, iconDp = if (wide) 13 else 11)
        }
    }

    @Composable
    private fun SingleCard(
        context: Context,
        snap: UsageWidgetSnapshot,
        item: WidgetPeriodItem,
        compactNumbers: Boolean,
        currency: CurrencyConfig,
        p: WidgetPalette,
        compact: Boolean
    ) {
        val tokens = formatTokens(item.tokens, compact = if (compact) true else compactNumbers)
        val cost = formatCompactMoney(item.costUsd, narrow = compact, currency = currency)
        val tokenSp = if (compact) {
            usageTokenFontSizeSp(tokens, UsageSizeTier.STACKED_1X2)
        } else {
            usageTokenFontSizeSp(tokens, UsageSizeTier.CARD_4X2) + 2
        }
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(context, dotColorFor(snap, p), 6)
                Spacer(GlanceModifier.width(5.dp))
                Label(if (compact) item.label else "Token Monitor", 12, p.textPrimary, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                val statusLabel = if (compact) "" else fullMetaLabel(snap)
                if (statusLabel.isNotEmpty()) {
                    Label(
                        statusLabel,
                        10,
                        if (snap.errorMessage.isNotBlank() && !snap.isRefreshing) p.warnColor else p.textMuted
                    )
                    Spacer(GlanceModifier.width(6.dp))
                }
                RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 22, iconDp = 12)
            }
            Spacer(GlanceModifier.height(8.dp))
            PeriodSubCard(
                title = "${item.label} Token",
                tokens = tokens,
                tokenSizeSp = tokenSp,
                cost = cost,
                showUnit = !compact,
                p = p,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight()
            )
        }
    }

    @Composable
    private fun Stacked1x2(
        context: Context,
        snap: UsageWidgetSnapshot,
        first: WidgetPeriodItem,
        second: WidgetPeriodItem,
        currency: CurrencyConfig,
        p: WidgetPalette
    ) {
        val firstTokens = formatTokens(first.tokens, compact = true)
        val secondTokens = formatTokens(second.tokens, compact = true)
        val firstCost = formatCompactMoney(first.costUsd, narrow = true, currency = currency)
        val secondCost = formatCompactMoney(second.costUsd, narrow = true, currency = currency)
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(context, dotColorFor(snap, p), 5)
                    Spacer(GlanceModifier.width(4.dp))
                    Label(first.label, 10, p.textMuted)
                }
                Spacer(GlanceModifier.height(2.dp))
                Label(firstTokens, usageTokenFontSizeSp(firstTokens, UsageSizeTier.STACKED_1X2), p.textPrimary, FontWeight.Bold)
                Label(firstCost, 10, p.accent, FontWeight.Bold)
            }
            Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(Color(p.divider))) {}
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Label(second.label, 10, p.textMuted)
                Spacer(GlanceModifier.height(2.dp))
                Label(secondTokens, usageTokenFontSizeSp(secondTokens, UsageSizeTier.STACKED_1X2), p.textPrimary, FontWeight.Bold)
                Label(secondCost, 10, p.textMuted, FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun Compact2x1(
        context: Context,
        snap: UsageWidgetSnapshot,
        first: WidgetPeriodItem,
        second: WidgetPeriodItem,
        currency: CurrencyConfig,
        p: WidgetPalette,
        aligned: Boolean
    ) {
        val firstTokens = formatTokens(first.tokens, compact = true)
        val secondTokens = formatTokens(second.tokens, compact = true)
        val firstCost = formatCompactMoney(first.costUsd, narrow = true, currency = currency)
        val secondCost = formatCompactMoney(second.costUsd, narrow = true, currency = currency)
        val tokenSp = minOf(
            usageTokenFontSizeSp(firstTokens, UsageSizeTier.COMPACT_2X1, alignedCompact = aligned),
            usageTokenFontSizeSp(secondTokens, UsageSizeTier.COMPACT_2X1, alignedCompact = aligned)
        )
        val metaSp = if (aligned) 9 else 10
        val headHeight = if (aligned) 15.dp else 18.dp
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(
                horizontal = 8.dp,
                vertical = if (aligned) 4.dp else 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.height(headHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDot(context, dotColorFor(snap, p), 5)
                    Spacer(GlanceModifier.width(4.dp))
                    Label(first.label, metaSp, p.textMuted)
                }
                Spacer(GlanceModifier.height(1.dp))
                Label(firstTokens, tokenSp, p.textPrimary, FontWeight.Bold)
                Label(firstCost, metaSp, p.accent, FontWeight.Bold)
            }
            Spacer(GlanceModifier.width(4.dp))
            Box(modifier = GlanceModifier.width(1.dp).height(if (aligned) 28.dp else 34.dp).background(Color(p.divider))) {}
            Spacer(GlanceModifier.width(6.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().height(headHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(second.label, metaSp, p.textMuted, modifier = GlanceModifier.defaultWeight())
                    RefreshButton(
                        context = context,
                        bgColor = 0,
                        iconColor = if (snap.isRefreshing) p.accent else p.textMuted,
                        sizeDp = if (aligned) 15 else 18,
                        iconDp = if (aligned) 10 else 11
                    )
                }
                Spacer(GlanceModifier.height(1.dp))
                Label(secondTokens, tokenSp, p.textPrimary, FontWeight.Bold)
                Label(secondCost, metaSp, p.textMuted, FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun Stacked2x2(
        context: Context,
        snap: UsageWidgetSnapshot,
        items: List<WidgetPeriodItem>,
        heightDp: Float,
        currency: CurrencyConfig,
        p: WidgetPalette
    ) {
        val isTall = heightDp >= 200f
        val visibleItems = if (isTall) items.take(3) else items.take(2)
        val tokenTexts = visibleItems.map { formatTokens(it.tokens, compact = true) }
        val baseSp = tokenTexts.minOf {
            if (isTall) {
                usageTokenFontSizeSp(it, UsageSizeTier.CARD_4X2)
            } else {
                minOf(usageTokenFontSizeSp(it, UsageSizeTier.STACKED_2X2), 16)
            }
        }
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(
                horizontal = 9.dp,
                vertical = if (isTall) 10.dp else 6.dp
            )
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(context, dotColorFor(snap, p), if (isTall) 6 else 5)
                Spacer(GlanceModifier.width(5.dp))
                Label("Token", if (isTall) 12 else 11, p.textPrimary, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                val statusLabel = compactMetaLabel(snap)
                if (statusLabel.isNotEmpty()) {
                    Label(
                        statusLabel,
                        if (isTall) 10 else 9,
                        if (snap.errorMessage.isNotBlank() && !snap.isRefreshing) p.warnColor else p.textMuted
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
                RefreshButton(
                    context,
                    p.refreshBtnBg,
                    p.accent,
                    sizeDp = if (isTall) 22 else 18,
                    iconDp = if (isTall) 12 else 10
                )
            }
            Spacer(GlanceModifier.height(if (isTall) 8.dp else 4.dp))
            visibleItems.forEachIndexed { idx, item ->
                if (idx > 0) Spacer(GlanceModifier.height(if (isTall) 7.dp else 4.dp))
                PeriodSubCard(
                    title = item.label,
                    tokens = tokenTexts[idx],
                    tokenSizeSp = baseSp,
                    cost = formatCompactMoney(item.costUsd, narrow = true, currency = currency),
                    showUnit = isTall && visibleItems.size <= 2,
                    compactVertical = !isTall,
                    centerValue = true,
                    p = p,
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight()
                )
            }
        }
    }

    @Composable
    private fun Strip4x1(
        context: Context,
        snap: UsageWidgetSnapshot,
        first: WidgetPeriodItem,
        second: WidgetPeriodItem,
        compactNumbers: Boolean,
        currency: CurrencyConfig,
        p: WidgetPalette,
        aligned: Boolean
    ) {
        val firstTokens = formatTokens(first.tokens, compact = compactNumbers)
        val secondTokens = formatTokens(second.tokens, compact = compactNumbers)
        val firstCost = formatCompactMoney(first.costUsd, narrow = false, currency = currency)
        val secondCost = formatCompactMoney(second.costUsd, narrow = false, currency = currency)
        val tokenSp = minOf(
            usageTokenFontSizeSp(firstTokens, UsageSizeTier.STRIP_4X1),
            usageTokenFontSizeSp(secondTokens, UsageSizeTier.STRIP_4X1)
        ) - if (aligned) 2 else 0
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(
                horizontal = 12.dp,
                vertical = if (aligned) 5.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.height(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDot(context, dotColorFor(snap, p), 6)
                    Spacer(GlanceModifier.width(5.dp))
                    Label(first.label, 10, p.textMuted)
                    Spacer(GlanceModifier.width(5.dp))
                    PillChip(firstCost, p.chipBgRes, p.chipText)
                }
                Spacer(GlanceModifier.height(2.dp))
                Label(firstTokens, tokenSp, p.textPrimary, FontWeight.Bold)
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(modifier = GlanceModifier.width(1.dp).height(34.dp).background(Color(p.divider))) {}
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(
                    modifier = GlanceModifier.height(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(second.label, 10, p.textMuted)
                    Spacer(GlanceModifier.width(5.dp))
                    Label(secondCost, 10, p.textMuted, FontWeight.Medium)
                }
                Spacer(GlanceModifier.height(2.dp))
                Label(secondTokens, tokenSp, p.textPrimary, FontWeight.Bold)
            }
            Spacer(GlanceModifier.width(8.dp))
            RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 28, iconDp = 14)
        }
    }

    @Composable
    private fun Card4x2(
        context: Context,
        snap: UsageWidgetSnapshot,
        items: List<WidgetPeriodItem>,
        compactNumbers: Boolean,
        currency: CurrencyConfig,
        p: WidgetPalette,
        showThird: Boolean
    ) {
        val first = items[0]
        val second = items[1]
        val tier = if (showThird) UsageSizeTier.TALL_4X3 else UsageSizeTier.CARD_4X2
        val firstTokens = formatTokens(first.tokens, compact = compactNumbers)
        val secondTokens = formatTokens(second.tokens, compact = compactNumbers)
        val firstCost = formatCompactMoney(first.costUsd, narrow = false, currency = currency)
        val secondCost = formatCompactMoney(second.costUsd, narrow = false, currency = currency)
        val tokenSp = minOf(
            usageTokenFontSizeSp(firstTokens, tier),
            usageTokenFontSizeSp(secondTokens, tier)
        )

        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(context, dotColorFor(snap, p), 7)
                Spacer(GlanceModifier.width(6.dp))
                Label("Token Monitor", 12, p.textPrimary, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                val statusLabel = fullMetaLabel(snap)
                if (statusLabel.isNotEmpty()) {
                    Label(
                        statusLabel,
                        10,
                        if (snap.errorMessage.isNotBlank() && !snap.isRefreshing) p.warnColor else p.textMuted
                    )
                    Spacer(GlanceModifier.width(7.dp))
                }
                RefreshButton(context, p.refreshBtnBg, p.accent, sizeDp = 24, iconDp = 13)
            }
            Spacer(GlanceModifier.height(9.dp))
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                PeriodSubCard(
                    title = first.label,
                    tokens = firstTokens,
                    tokenSizeSp = tokenSp,
                    cost = firstCost,
                    showUnit = true,
                    p = p,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                )
                Spacer(GlanceModifier.width(8.dp))
                PeriodSubCard(
                    title = second.label,
                    tokens = secondTokens,
                    tokenSizeSp = tokenSp,
                    cost = secondCost,
                    showUnit = true,
                    p = p,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                )
            }
            if (showThird && items.size >= 3) {
                val third = items[2]
                Spacer(GlanceModifier.height(8.dp))
                val thirdTokens = formatTokens(third.tokens, compact = compactNumbers)
                val thirdCost = formatCompactMoney(third.costUsd, narrow = false, currency = currency)
                Row(
                    modifier = GlanceModifier.fillMaxWidth()
                        .background(ImageProvider(p.subCardBgRes))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(third.label, 11, p.textMuted, modifier = GlanceModifier.defaultWeight())
                    Label(thirdTokens, 14, p.textPrimary, FontWeight.Bold)
                    Spacer(GlanceModifier.width(7.dp))
                    PillChip(thirdCost, p.chipBgRes, p.chipText)
                }
            }
        }
    }

    @Composable
    private fun PeriodSubCard(
        title: String,
        tokens: String,
        tokenSizeSp: Int,
        cost: String,
        showUnit: Boolean,
        p: WidgetPalette,
        modifier: GlanceModifier,
        compactVertical: Boolean = false,
        centerValue: Boolean = true
    ) {
        Column(
            modifier = modifier
                .background(ImageProvider(p.subCardBgRes))
                .padding(
                    horizontal = if (compactVertical) 8.dp else 10.dp,
                    vertical = if (compactVertical) 3.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Label(title, if (compactVertical) 10 else 11, p.textMuted, modifier = GlanceModifier.defaultWeight())
                PillChip(cost, p.chipBgRes, p.chipText)
            }
            Spacer(GlanceModifier.height(if (showUnit) 5.dp else if (compactVertical) 1.dp else 2.dp))
            if (centerValue) {
                Box(
                    modifier = GlanceModifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Label(tokens, tokenSizeSp, p.textPrimary, FontWeight.Bold)
                }
                if (showUnit) {
                    Spacer(GlanceModifier.height(2.dp))
                    Box(
                        modifier = GlanceModifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Label("Tokens", 10, p.textMuted)
                    }
                }
            } else {
                Label(tokens, tokenSizeSp, p.textPrimary, FontWeight.Bold)
                if (showUnit) {
                    Spacer(GlanceModifier.height(2.dp))
                    Label("Tokens", 10, p.textMuted)
                }
            }
        }
    }

    private fun dotColorFor(snap: UsageWidgetSnapshot, p: WidgetPalette): Int = when {
        snap.isRefreshing -> p.accent
        snap.errorMessage.isNotBlank() -> p.warnColor
        snap.updatedMillis > 0L -> p.okColor
        else -> p.textMuted
    }

    private fun compactMetaLabel(snap: UsageWidgetSnapshot): String = when {
        snap.isRefreshing -> "刷新中"
        snap.updatedMillis > 0L -> formatWidgetClock(snap.updatedMillis)
        else -> ""
    }

    private fun fullMetaLabel(snap: UsageWidgetSnapshot): String = when {
        snap.isRefreshing -> "刷新中…"
        snap.errorMessage.isNotBlank() && snap.updatedMillis > 0L -> "异常 · ${formatWidgetClock(snap.updatedMillis)}"
        snap.errorMessage.isNotBlank() -> "同步异常"
        snap.updatedMillis > 0L -> formatWidgetClock(snap.updatedMillis)
        else -> "等待同步"
    }
}

@Composable
internal fun Label(
    value: String,
    sizeSp: Int,
    color: Int,
    weight: FontWeight = FontWeight.Normal,
    modifier: GlanceModifier = GlanceModifier
) {
    Text(
        text = value,
        modifier = modifier,
        style = TextStyle(
            color = ColorProvider(Color(color)),
            fontSize = sizeSp.sp,
            fontWeight = weight
        ),
        maxLines = 1
    )
}

@Composable
internal fun PillChip(text: String, bgRes: Int, textColor: Int) {
    Box(
        modifier = GlanceModifier.background(ImageProvider(bgRes))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Label(text, 10, textColor, FontWeight.Bold)
    }
}

@Composable
internal fun StatusDot(context: Context, color: Int, sizeDp: Int) {
    val bmp = WidgetGraphics.statusDotBitmap(context, color, sizeDp)
    Image(
        provider = ImageProvider(bmp),
        contentDescription = null,
        modifier = GlanceModifier.size(sizeDp.dp)
    )
}

@Composable
internal fun RefreshButton(
    context: Context,
    bgColor: Int,
    iconColor: Int,
    sizeDp: Int,
    iconDp: Int
) {
    val bmp = WidgetGraphics.refreshButtonBitmap(context, bgColor, iconColor, sizeDp, iconDp)
    Box(
        modifier = GlanceModifier.size(sizeDp.dp)
            .clickable(actionRunCallback<RefreshWidgetsAction>()),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(bmp),
            contentDescription = "刷新",
            modifier = GlanceModifier.size(sizeDp.dp)
        )
    }
}
