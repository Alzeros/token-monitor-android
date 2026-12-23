package dev.tokenmonitor.widget

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal val periodKeys = listOf("today", "month", "allTime")
internal val periodNames = listOf("今日", "本月", "累计")

internal class DashboardPages(
    activity: Activity,
    palette: ThemePalette,
    var currency: CurrencyConfig = CurrencyConfig.USD_DEFAULT,
    var modelAliases: ModelAliasConfig = ModelAliasConfig.DEFAULT,
    var routeRuntime: ModelRouteRuntime = ModelRouteRuntime(),
    var pricingRuntime: ModelPricingRuntime = ModelPricingRuntime()
) : UiComponents(activity, palette) {

    private fun money(valueUsd: Double?): String = formatMoney(valueUsd, currency)

    private fun moneyLabel(valueUsd: Double?, estimated: Boolean): String =
        if (estimated && valueUsd != null) "~${money(valueUsd)}" else money(valueUsd)

    fun overview(
        body: LinearLayout,
        data: Dashboard?,
        history: History?,
        overviewPeriod: OverviewPeriod,
        enabledPeriods: List<OverviewPeriod>,
        enabledTabs: List<AppTab>,
        legacy: Usage?,
        compact: Boolean,
        referenceMillis: Long = System.currentTimeMillis(),
        selectedHeatmapDate: LocalDate? = null,
        savedHeatmapScrollX: Int? = null,
        heroBreakdownExpanded: Boolean = false,
        staleRouteBannerDays: Long? = null,
        staleRouteVerifiedText: String? = null,
        onRefreshRouteMap: (() -> Unit)? = null,
        onOpenRouteMapSettings: (() -> Unit)? = null,
        onDismissRouteBanner: (() -> Unit)? = null,
        availableUpdateTag: String? = null,
        currentVersionLabel: String? = null,
        onOpenAppUpdate: (() -> Unit)? = null,
        onIgnoreAppUpdate: (() -> Unit)? = null,
        onToggleHeroBreakdown: (Boolean) -> Unit = {},
        onHeatmapDateSelected: (LocalDate?) -> Unit = {},
        onHeatmapScrollChanged: (Int) -> Unit = {},
        onJumpRankingsWithPeriod: (OverviewPeriod) -> Unit = {},
        onJumpTrendsWithPeriod: (OverviewPeriod) -> Unit = {},
        onJumpTab: (Int) -> Unit
    ) {
        val enabledTabIndices = enabledTabs.map { it.index }.toSet()
        val canOpenRanking = AppTab.RANKING.index in enabledTabIndices
        val canOpenQuota = AppTab.QUOTA.index in enabledTabIndices
        val canOpenTrend = AppTab.TREND.index in enabledTabIndices
        val today = LocalDate.now()
        val current = resolveOverviewPeriod(
            period = overviewPeriod,
            data = data,
            history = history,
            legacy = legacy,
            today = today,
            modelAliases = modelAliases,
            routeRuntime = routeRuntime,
            pricingRuntime = pricingRuntime
        )
        val count = current.tokens
        val cost = current.costUsd
        val unpriced = current.unpricedTokens
        val heroBreakdown = history?.periodTokenBreakdown(overviewPeriod, today)

        // Optional lightweight banner when a newer app release is available
        if (availableUpdateTag != null) {
            val updateBanner = column().apply {
                background = shape(palette.accentSoft, 13, palette.accent, 1)
                pad(this, 13, 10)
            }
            val verSuffix = currentVersionLabel?.takeIf { it.isNotBlank() }?.let { "（当前 $it）" }.orEmpty()
            updateBanner.addView(
                label(
                    "发现新版本 $availableUpdateTag$verSuffix",
                    12.5f,
                    palette.accent,
                    bold = true
                )
            )
            gap(updateBanner, 7)
            val uActionRow = row()
            if (onOpenAppUpdate != null) {
                uActionRow.addView(
                    label("查看并更新", 11.5f, palette.accent, bold = true, singleLine = true).apply {
                        background = rippleShape(palette.surface, 7, palette.border, 1)
                        pad(this, 9, 4)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onOpenAppUpdate() }
                    }
                )
            }
            uActionRow.addView(View(activity), stretch())
            if (onIgnoreAppUpdate != null) {
                uActionRow.addView(
                    label("忽略此版本", 11.5f, palette.textSecondary, singleLine = true).apply {
                        pad(this, 6, 4)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onIgnoreAppUpdate() }
                    }
                )
            }
            updateBanner.addView(uActionRow)
            body.addView(
                updateBanner,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            gap(body, 10)
        }

        // Optional lightweight banner when route map verifiedThrough is stale
        if (staleRouteBannerDays != null && staleRouteVerifiedText != null) {
            val banner = column().apply {
                background = shape(palette.warnBg, 13, palette.warnColor, 1)
                pad(this, 13, 10)
            }
            val msgRow = row()
            msgRow.addView(
                label(
                    "路由映射表已 $staleRouteBannerDays 天未核对（截至 $staleRouteVerifiedText）",
                    12.5f,
                    palette.warnColor,
                    bold = true
                ),
                stretch()
            )
            banner.addView(msgRow)
            gap(banner, 7)
            val actionRow = row()
            if (onRefreshRouteMap != null) {
                actionRow.addView(
                    label("立即更新", 11.5f, palette.accent, bold = true, singleLine = true).apply {
                        background = rippleShape(palette.surface, 7, palette.border, 1)
                        pad(this, 9, 4)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onRefreshRouteMap() }
                    }
                )
                hGap(actionRow, 8)
            }
            if (onOpenRouteMapSettings != null) {
                actionRow.addView(
                    label("查看规则", 11.5f, palette.textPrimary, bold = true, singleLine = true).apply {
                        background = rippleShape(palette.surface, 7, palette.border, 1)
                        pad(this, 9, 4)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onOpenRouteMapSettings() }
                    }
                )
            }
            actionRow.addView(View(activity), stretch())
            if (onDismissRouteBanner != null) {
                actionRow.addView(
                    label("7 天内不再提示", 11.5f, palette.textSecondary, singleLine = true).apply {
                        pad(this, 6, 4)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { onDismissRouteBanner() }
                    }
                )
            }
            banner.addView(actionRow)
            body.addView(banner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            gap(body, 12)
        }

        // 1. Hero Metric Card (Option B: collapsible Token Composition inside Hero)
        val hero = heroCard(body)
        val kickerRow = row()
        kickerRow.addView(label(overviewPeriod.heroTitle, 13.5f, palette.heroMuted, bold = true, singleLine = true), stretch())
        var heroChevron: ImageView? = null
        if (heroBreakdown != null) {
            val hitPct = heroBreakdown.takeIf { it.cacheReadTokens > 0L }?.cacheHitRatio?.let { (it * 100f).roundToInt() }
            val cacheLabel = if (hitPct != null) "缓存 $hitPct%" else "构成"
            val cacheChip = row().apply {
                background = shape(palette.heroChipBg, 99)
                setPadding(dp(9), dp(4), dp(7), dp(4))
            }
            cacheChip.addView(label(cacheLabel, 11.5f, palette.heroChipText, bold = true, singleLine = true, tabular = true))
            hGap(cacheChip, 2)
            heroChevron = ImageView(activity).apply {
                setImageDrawable(
                    VectorIconDrawable(
                        if (heroBreakdownExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        palette.heroChipText,
                        2.0f
                    )
                )
            }
            cacheChip.addView(heroChevron, LinearLayout.LayoutParams(dp(12), dp(12)))
            kickerRow.addView(cacheChip)
            hGap(kickerRow, 6)
        }
        val costChip = label(moneyLabel(cost, current.costEstimated), 12.5f, palette.heroChipText, bold = true, singleLine = true, tabular = true).apply {
            background = shape(palette.heroChipBg, 99)
            pad(this, 10, 4)
        }
        kickerRow.addView(costChip)
        hero.addView(kickerRow)
        gap(hero, 10)
        hero.addView(
            autoSizeLabel(
                formatTokens(count, compact),
                24,
                38,
                palette.heroTitle,
                bold = true,
                tabular = true,
                gravity = Gravity.CENTER
            ),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        )
        gap(hero, 10)

        val devices = data?.devices.orEmpty()
        val deviceSummary = formatDeviceSummary(devices, referenceMillis)
        val recent7 = history?.recent(7, today).orEmpty()
        val history7Summary = summarizeHistory(recent7, byCost = false)
        val subRow = row()
        if (overviewPeriod.rollingDays != null) {
            val leftSub = if (current.hasHistoryData) {
                "活跃 ${current.activeDays} / ${overviewPeriod.rollingDays} 天"
            } else {
                "等待历史数据同步"
            }
            subRow.addView(label(leftSub, 12f, palette.heroMuted, singleLine = true, tabular = true), stretch())
            if (current.dailyAverageTokens != null) {
                subRow.addView(
                    label(
                        "日均 ${formatTokens(current.dailyAverageTokens.roundToLong(), compact = true)}",
                        12f,
                        palette.heroMuted,
                        singleLine = true,
                        tabular = true
                    )
                )
            }
        } else {
            subRow.addView(label(deviceSummary, 12f, palette.heroMuted, singleLine = true), stretch())
            if (history7Summary.dailyAverage != null) {
                subRow.addView(
                    label("7 日均 ${formatTokens(history7Summary.dailyAverage.roundToLong(), compact = true)}", 12f, palette.heroMuted, singleLine = true, tabular = true)
                )
            }
        }
        hero.addView(subRow)
        if (unpriced > 0) {
            gap(hero, 6)
            hero.addView(
                label("含 ${formatTokens(unpriced, compact)} 未计价 Token", 11.5f, palette.heroMuted, singleLine = true).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }
        if (heroBreakdown != null && heroChevron != null) {
            val isLightHero = !palette.isDark && palette.id == ThemeId.SWISS
            val compPanel = column().apply {
                visibility = if (heroBreakdownExpanded) View.VISIBLE else View.GONE
            }
            gap(compPanel, 12)
            compPanel.addView(
                View(activity).apply { setBackgroundColor(if (isLightHero) palette.border else 0x33FFFFFF) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))
            )
            gap(compPanel, 10)
            addHeroTokenCompositionBlock(compPanel, heroBreakdown, isLightHero)
            hero.addView(compPanel)

            var isOpen = heroBreakdownExpanded
            hero.isClickable = true
            hero.isFocusable = true
            hero.setOnClickListener {
                isOpen = !isOpen
                compPanel.visibility = if (isOpen) View.VISIBLE else View.GONE
                heroChevron.setImageDrawable(
                    VectorIconDrawable(
                        if (isOpen) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        palette.heroChipText,
                        2.0f
                    )
                )
                onToggleHeroBreakdown(isOpen)
            }
        }

        // 2. Full-Width Period-Aware Trend Card (clickable -> Trends tab synced to period)
        val overviewTrend = buildOverviewTrend(overviewPeriod, data, history, today)
        addOverviewTrendCard(
            body = body,
            trend = overviewTrend,
            onOpenTrends = if (canOpenTrend) ({ onJumpTrendsWithPeriod(overviewTrend.targetTrendPeriod) }) else null
        )

        // 3. 52-Week Activity Heatmap Card
        val heatmap = buildActivityHeatmap(
            history = history,
            endDate = today,
            weeks = 52,
            todayOverride = statsTodayHistoryDay(data, today)
        )
        addActivityHeatmapCard(
            body = body,
            heatmap = heatmap,
            compact = compact,
            selectedDate = selectedHeatmapDate,
            savedScrollX = savedHeatmapScrollX,
            onSelectDate = onHeatmapDateSelected,
            onScrollChanged = onHeatmapScrollChanged,
            onOpenTrends = if (canOpenTrend) ({ onJumpTrendsWithPeriod(overviewTrend.targetTrendPeriod) }) else null
        )

        // 4. Dual Stacked Distribution Card (Tools + Models, clickable -> Rankings tab when enabled)
        val topSources = resolveTopSourcesPeriod(overviewPeriod, data, history, today)
        sectionHeading(
            body,
            topSources.heading,
            trailing = if (canOpenRanking) "查看排行" else null,
            onTrailingClick = if (canOpenRanking) ({ onJumpRankingsWithPeriod(topSources.targetPeriod) }) else null
        )
        val sources = card(
            body,
            onClick = if (canOpenRanking) ({ onJumpRankingsWithPeriod(topSources.targetPeriod) }) else null
        )
        val toolRows = resolvePeriodRankings(
            overviewPeriod = topSources.targetPeriod,
            data = data,
            history = history,
            dimension = RankDimension.TOOLS,
            byCost = false,
            modelAliases = modelAliases,
            routeRuntime = routeRuntime,
            today = today
        )
        val modelRows = resolvePeriodRankings(
            overviewPeriod = topSources.targetPeriod,
            data = data,
            history = history,
            dimension = RankDimension.MODELS,
            byCost = false,
            modelAliases = modelAliases,
            routeRuntime = routeRuntime,
            today = today,
            pricingRuntime = pricingRuntime
        )
        addDistributionSection(
            parent = sources,
            title = "工具分布",
            unitLabel = "个工具",
            rows = toolRows,
            formatName = { BrandCatalog.formatClientName(it) },
            resolveBrand = { raw, _ -> BrandCatalog.forClient(raw) }
        )
        gap(sources, 13)
        divider(sources)
        gap(sources, 13)
        addDistributionSection(
            parent = sources,
            title = "模型分布",
            unitLabel = "个模型",
            rows = modelRows,
            formatName = { BrandCatalog.formatModelName(it, modelAliases) },
            resolveBrand = { raw, vendorId -> BrandCatalog.forModel(raw, modelAliases, vendorId) }
        )

        // 5. Conditional Tightest Active Quota Summary Card (clickable -> Quota tab when enabled)
        val activeAccounts = partitionAccounts(data?.accounts.orEmpty()).active
        val tightest = activeAccounts.firstOrNull()
        if (tightest != null) {
            val tightWindow = tightest.windows.minByOrNull { windowRemainingRatio(it) ?: Float.MAX_VALUE }
            if (tightWindow != null) {
                sectionHeading(
                    body,
                    "额度预警",
                    trailing = if (canOpenQuota) "全部额度" else null,
                    onTrailingClick = if (canOpenQuota) ({ onJumpTab(3) }) else null
                )
                val qCard = card(body, onClick = if (canOpenQuota) ({ onJumpTab(3) }) else null)
                val ratio = windowRemainingRatio(tightWindow)
                val qColor = metricColorForRatio(ratio)
                val topRow = row()
                val winName = tightWindow.label("label") ?: translateWindowKind(tightWindow.label("kind"))
                topRow.addView(brandBadge(BrandCatalog.forProvider(tightest.provider.ifBlank { tightest.title }), sizeDp = 24, iconDp = 14, radiusDp = 7))
                hGap(topRow, 8)
                topRow.addView(label("${tightest.title} · $winName", 13.5f, palette.textPrimary, bold = true, singleLine = true), stretch())
                hGap(topRow, 8)
                topRow.addView(label(formatWindowRemaining(tightWindow), 13.5f, qColor, bold = true, singleLine = true, tabular = true))
                qCard.addView(topRow)
                if (ratio != null) {
                    gap(qCard, 7)
                    qCard.addView(progressBar(ratio, qColor, heightDp = 6))
                }
                formatResetHint(tightWindow.label("resetsAt"))?.let { reset ->
                    gap(qCard, 5)
                    qCard.addView(label(reset, 11.5f, palette.textSecondary, singleLine = true))
                }
            }
        }
    }

    private fun addOverviewTrendCard(
        body: LinearLayout,
        trend: OverviewTrendModel,
        onOpenTrends: (() -> Unit)?
    ) {
        val box = card(body, hPadDp = 15, vPadDp = 13, onClick = onOpenTrends)
        val head = row()
        head.addView(label(trend.title, 14f, palette.textPrimary, bold = true, singleLine = true), stretch())
        trend.badgeText?.let { badge ->
            hGap(head, 8)
            if (trend.badgeAccent) {
                head.addView(
                    label(badge, 11.5f, palette.accent, bold = true, singleLine = true, tabular = true).apply {
                        background = shape(palette.accentSoft, 99)
                        pad(this, 8, 3)
                    }
                )
            } else {
                head.addView(label(badge, 12f, palette.textSecondary, singleLine = true, tabular = true))
            }
        }
        if (onOpenTrends != null) {
            hGap(head, 4)
            head.addView(
                ImageView(activity).apply {
                    setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, palette.textSecondary, 1.9f))
                },
                LinearLayout.LayoutParams(dp(14), dp(14))
            )
        }
        box.addView(head)
        gap(box, 10)
        if (trend.hasData) {
            box.addView(
                MiniSparkView(
                    context = activity,
                    values = trend.values,
                    palette = palette,
                    highlightIndex = trend.highlightIndex,
                    averageValue = trend.averageValue
                ),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
            )
            if (trend.startLabel != null || trend.centerSummary != null || trend.endLabel != null) {
                gap(box, 7)
                val axis = row()
                if (trend.startLabel != null) {
                    axis.addView(label(trend.startLabel, 11f, palette.textSecondary, singleLine = true, tabular = true))
                }
                axis.addView(
                    label(trend.centerSummary.orEmpty(), 11f, palette.textSecondary, singleLine = true, tabular = true).apply {
                        gravity = Gravity.CENTER
                    },
                    stretch()
                )
                if (trend.endLabel != null) {
                    axis.addView(label(trend.endLabel, 11f, palette.textSecondary, singleLine = true, tabular = true))
                }
                box.addView(axis)
            }
        } else {
            val emptyRow = row()
            emptyRow.addView(label("暂无历史趋势", 12.5f, palette.textSecondary, singleLine = true), stretch())
            if (onOpenTrends != null) {
                emptyRow.addView(label("点击查看历史", 12f, palette.accent, bold = true, singleLine = true))
            }
            box.addView(emptyRow)
        }
    }

    private fun addActivityHeatmapCard(
        body: LinearLayout,
        heatmap: ActivityHeatmap,
        compact: Boolean,
        selectedDate: LocalDate?,
        savedScrollX: Int?,
        onSelectDate: (LocalDate?) -> Unit,
        onScrollChanged: (Int) -> Unit,
        onOpenTrends: (() -> Unit)?
    ) {
        val box = card(body, hPadDp = 15, vPadDp = 13)
        val head = row()
        head.addView(label("活动", 15f, palette.textPrimary, bold = true, singleLine = true), stretch())
        head.addView(label("活跃 ${heatmap.activeDays} 天", 12.5f, palette.textSecondary, singleLine = true, tabular = true))
        if (onOpenTrends != null) {
            hGap(head, 6)
            val trendBtn = FrameLayout(activity).apply {
                background = rippleShape(Color.TRANSPARENT, 7)
                isClickable = true
                isFocusable = true
                contentDescription = "查看历史趋势"
                setOnClickListener { onOpenTrends() }
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(VectorIconDrawable(UiIcon.TREND, palette.textSecondary, 1.9f))
                    },
                    FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
                )
            }
            head.addView(trendBtn, LinearLayout.LayoutParams(dp(26), dp(26)))
        }
        box.addView(head)
        gap(box, 10)

        val detailView = label("", 11.5f, palette.textSecondary, singleLine = true, tabular = true)
        fun updateDetail(date: LocalDate?) {
            val cell = heatmap.findCell(date)
            if (cell == null) {
                detailView.text = if (heatmap.hasAnyHistory) "点击格子查看当日用量" else "等待历史数据同步"
                detailView.setTextColor(palette.textSecondary)
                detailView.typeface = Typeface.DEFAULT
            } else {
                val summary = if (cell.tokens == null || cell.tokens <= 0L) {
                    "${cell.date} · 无用量"
                } else {
                    listOfNotNull(
                        cell.date.toString(),
                        formatTokens(cell.tokens, compact),
                        cell.cost?.let { money(it) }
                    ).joinToString(" · ")
                }
                detailView.text = summary
                detailView.setTextColor(palette.textPrimary)
                detailView.typeface = Typeface.DEFAULT_BOLD
            }
        }
        updateDetail(selectedDate)

        val heatmapView = ActivityHeatmapView(
            context = activity,
            heatmap = heatmap,
            palette = palette,
            selectedDate = selectedDate
        ) { nextDate ->
            onSelectDate(nextDate)
            updateDetail(nextDate)
        }
        val hScroll = RestoringHorizontalScrollView(
            context = activity,
            initialScrollX = savedScrollX,
            onUserScrollChanged = onScrollChanged
        ).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            addView(
                heatmapView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        box.addView(
            hScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        gap(box, 8)
        val footer = row()
        footer.addView(detailView, stretch())
        hGap(footer, 8)
        val legend = row()
        legend.addView(label("少", 10.5f, palette.textSecondary, singleLine = true))
        hGap(legend, 4)
        palette.heatmapLevels.forEachIndexed { idx, color ->
            if (idx > 0) hGap(legend, 2)
            legend.addView(
                View(activity).apply { background = shape(color, 2) },
                LinearLayout.LayoutParams(dp(8), dp(8))
            )
        }
        hGap(legend, 4)
        legend.addView(label("多", 10.5f, palette.textSecondary, singleLine = true))
        footer.addView(legend)
        box.addView(footer)
    }

    private fun addDistributionSection(
        parent: LinearLayout,
        title: String,
        unitLabel: String,
        rows: List<RankRow>,
        formatName: (String) -> String,
        resolveBrand: (String, String?) -> BrandSpec
    ) {
        val positiveCount = rows.count { (it.tokens ?: 0L) > 0L }
        val header = row()
        header.addView(label(title, 13f, palette.textPrimary, bold = true, singleLine = true), stretch())
        header.addView(
            label(
                if (positiveCount > 0) "共 $positiveCount $unitLabel" else "暂无数据",
                11.5f,
                palette.textSecondary,
                singleLine = true,
                tabular = true
            )
        )
        parent.addView(header)

        val slices = buildDistributionSlices(rows, topLimit = 3, formatName = formatName)
        if (slices.isEmpty()) {
            gap(parent, 6)
            parent.addView(
                StackedSegmentBarView(activity, emptyList(), palette.surfaceSubtle),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(7))
            )
            return
        }

        val slotColors = listOf(
            palette.accent,
            palette.accentSecondary,
            palette.heatmapLevels.getOrElse(2) { palette.chartMutedBar },
            palette.chartAvgLine
        )
        val coloredSlices = slices.mapIndexed { idx, slice ->
            val color = if (slice.isOther) palette.chartAvgLine else slotColors.getOrElse(idx) { palette.chartAvgLine }
            slice to color
        }

        gap(parent, 8)
        parent.addView(
            StackedSegmentBarView(
                context = activity,
                segments = coloredSlices.map { (s, c) -> s.ratio to c },
                trackColor = palette.surfaceSubtle,
                gapPx = dp(2).toFloat()
            ),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
        )
        gap(parent, 9)

        coloredSlices.chunked(2).forEachIndexed { rIdx, pair ->
            if (rIdx > 0) gap(parent, 7)
            val gridRow = row()
            pair.forEachIndexed { cIdx, (slice, dotColor) ->
                if (cIdx > 0) hGap(gridRow, 12)
                val cell = row()
                val leadingBadge = if (!slice.isOther && slice.rawName != null) {
                    brandBadge(
                        spec = resolveBrand(slice.rawName, slice.vendorId),
                        sizeDp = 18,
                        iconDp = 11,
                        radiusDp = 5,
                        tintOverride = dotColor
                    )
                } else {
                    otherDotBadge(dotColor, sizeDp = 18, radiusDp = 5)
                }
                cell.addView(
                    leadingBadge,
                    LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
                )
                cell.addView(
                    label(
                        slice.label,
                        12f,
                        if (slice.isOther) palette.textSecondary else palette.textPrimary,
                        bold = !slice.isOther,
                        singleLine = true
                    ),
                    stretch()
                )
                hGap(cell, 4)
                val pct = (slice.ratio * 100f).roundToInt()
                val pctStr = if (pct == 0 && slice.ratio > 0f) "<1%" else "$pct%"
                cell.addView(label(pctStr, 11.5f, palette.textSecondary, singleLine = true, tabular = true))
                gridRow.addView(cell, stretchFixed(22, 1f))
            }
            if (pair.size == 1) {
                hGap(gridRow, 12)
                gridRow.addView(View(activity), stretchFixed(22, 1f))
            }
            parent.addView(gridRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    fun rankings(
        body: LinearLayout,
        data: Dashboard?,
        period: JSONObject?,
        history: History?,
        overviewPeriod: OverviewPeriod,
        dimension: RankDimension,
        byCost: Boolean,
        limit: Int,
        compact: Boolean,
        onSelectDimension: (RankDimension) -> Unit,
        onToggleSort: () -> Unit,
        onShowMore: () -> Unit
    ) {
        // Row 2 toolbar: left 3-segment (按工具 / 按模型 / 按厂商), right fixed sort toggle pill
        val toolbar = row()
        val dimBar = segmentedBar(
            labels = RankDimension.entries.map { it.label },
            selectedIndex = dimension.index,
            heightDp = 38,
            minSp = 9,
            maxSp = 12,
            itemPadDp = 4
        ) { idx ->
            onSelectDimension(RankDimension.fromIndex(idx))
        }
        toolbar.addView(dimBar, stretchFixed(38, 1f))
        hGap(toolbar, 8)
        toolbar.addView(compactActionPill(if (byCost) "按费用" else "按用量", UiIcon.SORT, heightDp = 38) { onToggleSort() })
        body.addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(body, 12)

        val records = resolvePeriodRankings(
            overviewPeriod = overviewPeriod,
            data = data,
            history = history,
            dimension = dimension,
            byCost = byCost,
            modelAliases = modelAliases,
            routeRuntime = routeRuntime,
            pricingRuntime = pricingRuntime
        )
        if (records.isEmpty()) {
            emptyCard(body, "此周期暂无排行数据", "切换到其他周期或刷新 Hub 数据试试")
            return
        }

        val totalMetric = if (byCost) {
            val sumCost = records.mapNotNull { it.cost }.sum().takeIf { it > 0.0 }
            if (records.any { it.costEstimated }) {
                sumCost ?: period.amount("costUsd")
            } else {
                period.amount("costUsd") ?: sumCost
            }
        } else {
            period.count("totalTokens")?.toDouble() ?: records.mapNotNull { it.tokens?.toDouble() }.sum().takeIf { it > 0 }
        }

        val table = card(body)
        val expandedPanels = mutableMapOf<Int, Triple<LinearLayout, ImageView, Int>>()
        var expandedRowIdx: Int? = null

        fun toggleMergeExpand(rowIdx: Int) {
            val next = if (expandedRowIdx == rowIdx) null else rowIdx
            expandedRowIdx = next
            expandedPanels.forEach { (idx, entry) ->
                val open = idx == next
                entry.first.visibility = if (open) View.VISIBLE else View.GONE
                entry.second.setImageDrawable(
                    VectorIconDrawable(
                        if (open) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        entry.third,
                        1.9f
                    )
                )
            }
        }

        records.take(limit).forEachIndexed { idx, item ->
            if (idx > 0) {
                gap(table, 10)
                divider(table)
                gap(table, 10)
            }
            val hasMembers = dimension != RankDimension.TOOLS && item.members.isNotEmpty()
            val hasBreakdown = item.breakdown != null
            val hasExpandable = hasMembers || hasBreakdown
            val rowBlock = column().apply {
                if (hasExpandable) {
                    background = rippleShape(Color.TRANSPARENT, 8)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { toggleMergeExpand(idx) }
                }
            }

            val top = row()
            val badgeBg = when (idx) {
                0 -> palette.accent
                1, 2 -> palette.accentSoft
                else -> palette.surfaceSubtle
            }
            val badgeFg = when (idx) {
                0 -> if (palette.isDark) 0xFF0A1414.toInt() else Color.WHITE
                1, 2 -> palette.accent
                else -> palette.textSecondary
            }
            val rankBadge = autoSizeLabel("${idx + 1}", 9, 11, badgeFg, bold = true, gravity = Gravity.CENTER).apply {
                background = shape(badgeBg, 6)
            }
            top.addView(rankBadge, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(6) })
            val itemBrand = when (dimension) {
                RankDimension.TOOLS -> BrandCatalog.forClient(item.name)
                RankDimension.MODELS -> BrandCatalog.forModel(item.name, modelAliases, item.vendorId)
                RankDimension.VENDORS -> BrandCatalog.forVendor(item.vendorId ?: item.name)
            }
            val itemDisplayName = when (dimension) {
                RankDimension.TOOLS -> BrandCatalog.formatClientName(item.name)
                RankDimension.MODELS -> BrandCatalog.formatModelName(item.name, modelAliases)
                RankDimension.VENDORS -> item.name
            }
            top.addView(brandBadge(itemBrand, sizeDp = 26, iconDp = 15, radiusDp = 7))
            hGap(top, 8)
            top.addView(label(itemDisplayName, 14.5f, palette.textPrimary, bold = true, singleLine = true), stretch())
            hGap(top, 8)
            val primaryText = if (byCost) moneyLabel(item.cost, item.costEstimated) else formatTokens(item.tokens, compact)
            top.addView(label(primaryText, 14.5f, palette.textPrimary, bold = true, singleLine = true, tabular = true))
            rowBlock.addView(top)

            val itemMetric = if (byCost) item.cost else item.tokens?.toDouble()
            val ratio = shareRatio(itemMetric, totalMetric)
            val share = formatShare(itemMetric, totalMetric)
            gap(rowBlock, 7)
            rowBlock.addView(progressBar(ratio, if (idx == 0) palette.accent else palette.accentSecondary, heightDp = 5))
            gap(rowBlock, 5)

            val sub = row()
            val shareLabel = share?.let { "占比 $it" } ?: "—"
            sub.addView(label(shareLabel, 12f, palette.textSecondary, singleLine = true, tabular = true))
            var chevron: ImageView? = null
            var badgePillFg = palette.accent
            if (hasExpandable) {
                hGap(sub, 6)
                val cacheHitPct = item.breakdown?.cacheHitRatio?.let { (it * 100f).roundToInt() }
                val foldBadgeText = rankingFoldBadgeLabel(
                    dimension = dimension,
                    memberCount = if (hasMembers) item.members.size else 0,
                    cacheHitPct = cacheHitPct
                )
                val highlightPill = (dimension == RankDimension.VENDORS && hasMembers) ||
                    (cacheHitPct != null && cacheHitPct > 0)
                badgePillFg = if (highlightPill) palette.accent else palette.textSecondary
                val pillBg = if (highlightPill) palette.accentSoft else palette.surfaceSubtle
                val mergeTag = row().apply {
                    background = shape(pillBg, 99)
                    setPadding(dp(6), dp(1), dp(5), dp(1))
                }
                mergeTag.addView(label(foldBadgeText, 10.5f, badgePillFg, bold = true, singleLine = true, tabular = true))
                hGap(mergeTag, 2)
                chevron = ImageView(activity).apply {
                    setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_DOWN, badgePillFg, 1.9f))
                }
                mergeTag.addView(chevron, LinearLayout.LayoutParams(dp(12), dp(12)))
                sub.addView(mergeTag)
            }
            sub.addView(View(activity), LinearLayout.LayoutParams(0, dp(1), 1f))
            val secondaryText = if (byCost) {
                "${formatTokens(item.tokens, compact)} Token"
            } else {
                moneyLabel(item.cost, item.costEstimated) + if ((item.unpriced ?: 0L) > 0L) "（部分未计价）" else ""
            }
            sub.addView(label(secondaryText, 12f, palette.textSecondary, singleLine = true, tabular = true))
            rowBlock.addView(sub)
            table.addView(rowBlock)

            if (hasExpandable && chevron != null) {
                val panel = column().apply {
                    background = shape(palette.surfaceSubtle, 10)
                    pad(this, 10, 9)
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8) }
                }
                item.breakdown?.let { b ->
                    addTokenCompositionBlock(panel, b)
                    if (hasMembers) {
                        gap(panel, 8)
                        divider(panel)
                        gap(panel, 8)
                    }
                }
                if (hasMembers) {
                    if (dimension == RankDimension.MODELS) {
                        val srcTitle = if (item.members.size >= 2) "合并来源（${item.members.size} 项）" else "原始来源"
                        panel.addView(label(srcTitle, 11f, palette.textSecondary, bold = true, singleLine = true))
                        gap(panel, 6)
                    }
                    val groupMetricTotal = if (byCost) {
                        item.cost ?: item.members.mapNotNull { it.cost }.sum().takeIf { it > 0.0 }
                    } else {
                        item.tokens?.toDouble() ?: item.members.mapNotNull { it.tokens?.toDouble() }.sum().takeIf { it > 0.0 }
                    }
                    item.members.forEachIndexed { mIdx, member ->
                        if (mIdx > 0) gap(panel, 7)
                        val mRow = row()
                        val memberLabel = if (dimension == RankDimension.VENDORS) {
                            BrandCatalog.formatModelName(member.name, modelAliases)
                        } else {
                            member.name
                        }
                        mRow.addView(label(memberLabel, 12f, palette.textPrimary, singleLine = true), stretch())
                        hGap(mRow, 6)
                        val mVal = if (byCost) money(member.cost) else formatTokens(member.tokens, compact)
                        val mSub = if (byCost) formatTokens(member.tokens, compact = true) else money(member.cost)
                        val mCache = if (dimension == RankDimension.VENDORS) {
                            member.breakdown?.takeIf { it.cacheReadTokens > 0L }?.cacheHitRatio?.let { "命中 ${(it * 100f).roundToInt()}%" }
                        } else {
                            null
                        }
                        val detailStr = listOfNotNull(mVal, mSub, mCache).joinToString(" · ")
                        mRow.addView(label(detailStr, 11.5f, palette.textSecondary, singleLine = true, tabular = true))
                        panel.addView(mRow)
                        gap(panel, 3)
                        val mRatio = shareRatio(if (byCost) member.cost else member.tokens?.toDouble(), groupMetricTotal)
                        panel.addView(progressBar(mRatio, if (mIdx == 0) palette.accent else palette.accentSecondary, heightDp = 3))
                    }
                }
                table.addView(panel)
                expandedPanels[idx] = Triple(panel, chevron, badgePillFg)
            }
        }

        if (records.size > limit) {
            body.addView(secondaryButton("显示更多（剩余 ${records.size - limit} 项）", onShowMore))
            gap(body, 12)
        }
    }

    fun devices(
        body: LinearLayout,
        data: Dashboard?,
        deviceHistory: DeviceHistory?,
        overviewPeriod: OverviewPeriod,
        compact: Boolean,
        referenceMillis: Long = System.currentTimeMillis(),
        selectedDeviceId: String? = null,
        pickerExpanded: Boolean = false,
        heroBreakdownExpanded: Boolean = false,
        selectedHeatmapDate: LocalDate? = null,
        savedHeatmapScrollX: Int? = null,
        rankDimension: RankDimension = RankDimension.TOOLS,
        rankByCost: Boolean = false,
        rankLimit: Int = 10,
        onTogglePicker: () -> Unit = {},
        onSelectDevice: (String?) -> Unit = {},
        onToggleHeroBreakdown: (Boolean) -> Unit = {},
        onHeatmapDateSelected: (LocalDate?) -> Unit = {},
        onHeatmapScrollChanged: (Int) -> Unit = {},
        onSelectRankDimension: (RankDimension) -> Unit = {},
        onToggleRankSort: () -> Unit = {},
        onShowMoreRankings: () -> Unit = {}
    ) {
        val rawDevices = data?.devices.orEmpty()
        if (rawDevices.isEmpty()) {
            emptyCard(body, "Hub 暂无设备记录", "请在桌面端「多设备同步」里连接到当前 Hub")
            return
        }
        val today = LocalDate.now()
        val devices = sortDevicesByStatus(rawDevices, referenceMillis)
        val deviceIds = devices.map { it.label("deviceId") ?: it.label("hostname") ?: "" }
        val metricsByDevice = devices.map {
            resolveDevicePeriodMetrics(it, overviewPeriod, deviceHistory, today, modelAliases, routeRuntime, pricingRuntime)
        }
        val nativeIdx = overviewPeriod.statsPeriodIndex
        val totalTokens = (if (nativeIdx != null) data?.period(periodKeys[nativeIdx]).count("totalTokens")?.toDouble() else null)
            ?: metricsByDevice.mapNotNull { it.tokens?.toDouble() }.sum().takeIf { it > 0.0 }

        val selectedIdx = selectedDeviceId?.let { target ->
            deviceIds.indexOfFirst { it.isNotEmpty() && it == target }
        }?.takeIf { it >= 0 }
        val selectedDevice = selectedIdx?.let { devices[it] }
        val onlineCount = devices.count { classifyDeviceStatus(it, referenceMillis) == DeviceStatus.ONLINE }

        // 1. Device Switcher Dropdown Bar (全部设备 / 单设备切换)
        val switcher = row().apply {
            background = rippleShape(palette.surface, 12, if (pickerExpanded) palette.accent else palette.border, 1)
            pad(this, 13, 10)
            isClickable = true
            isFocusable = true
            setOnClickListener { onTogglePicker() }
        }
        if (selectedDevice == null) {
            val iconBox = FrameLayout(activity).apply {
                background = shape(palette.accentSoft, 7)
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(VectorIconDrawable(UiIcon.DEVICES, palette.accent, 1.9f))
                    },
                    FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER)
                )
            }
            switcher.addView(iconBox, LinearLayout.LayoutParams(dp(24), dp(24)))
            hGap(switcher, 8)
            switcher.addView(
                label("全部设备（${devices.size} 台）", 14f, palette.textPrimary, bold = true, singleLine = true),
                stretch()
            )
            if (onlineCount > 0) {
                hGap(switcher, 8)
                switcher.addView(label("$onlineCount 在线", 12f, palette.okColor, bold = true, singleLine = true, tabular = true))
            }
        } else {
            val selName = selectedDevice.label("hostname") ?: selectedDevice.label("deviceId") ?: "未命名设备"
            BrandCatalog.forOs(selectedDevice.label("osName"), selectedDevice.label("platform"))?.let { osBrand ->
                switcher.addView(brandBadge(osBrand, sizeDp = 24, iconDp = 14, radiusDp = 6))
                hGap(switcher, 8)
            }
            switcher.addView(label(selName, 14f, palette.textPrimary, bold = true, singleLine = true), stretch())
            hGap(switcher, 6)
            when (classifyDeviceStatus(selectedDevice, referenceMillis)) {
                DeviceStatus.ONLINE -> switcher.addView(statusBadge("在线", palette.okColor, palette.okBg, palette.okColor))
                DeviceStatus.DELAYED -> switcher.addView(statusBadge("延迟", palette.warnColor, palette.warnBg, palette.warnColor))
                DeviceStatus.OFFLINE -> switcher.addView(statusBadge("离线", palette.textSecondary, palette.surfaceSubtle, palette.textSecondary))
                DeviceStatus.UNKNOWN -> Unit
            }
            hGap(switcher, 6)
            val allBtn = label("全部", 11.5f, palette.accent, bold = true, singleLine = true).apply {
                background = rippleShape(palette.accentSoft, 99)
                pad(this, 8, 3)
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelectDevice(null) }
            }
            switcher.addView(allBtn)
        }
        hGap(switcher, 6)
        switcher.addView(
            ImageView(activity).apply {
                setImageDrawable(
                    VectorIconDrawable(
                        if (pickerExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        if (pickerExpanded) palette.accent else palette.textSecondary,
                        1.9f
                    )
                )
            },
            LinearLayout.LayoutParams(dp(15), dp(15))
        )
        body.addView(switcher, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        if (pickerExpanded) {
            gap(body, 6)
            val menuCard = column().apply {
                background = shape(palette.surface, 13, palette.border, 1)
                pad(this, 8, 8)
            }

            fun addOptionRow(
                selected: Boolean,
                leading: View?,
                title: String,
                trailing: String?,
                statusDotColor: Int?,
                onClick: () -> Unit
            ) {
                val itemRow = row().apply {
                    background = rippleShape(if (selected) palette.accentSoft else Color.TRANSPARENT, 9)
                    pad(this, 10, 9)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onClick() }
                }
                if (leading != null) {
                    itemRow.addView(leading)
                    hGap(itemRow, 8)
                }
                itemRow.addView(
                    label(title, 13.5f, if (selected) palette.accent else palette.textPrimary, bold = selected, singleLine = true),
                    stretch()
                )
                if (statusDotColor != null) {
                    hGap(itemRow, 6)
                    itemRow.addView(
                        View(activity).apply { background = shape(statusDotColor, 99) },
                        LinearLayout.LayoutParams(dp(6), dp(6))
                    )
                }
                if (!trailing.isNullOrBlank()) {
                    hGap(itemRow, 6)
                    itemRow.addView(
                        label(trailing, 12f, if (selected) palette.accent else palette.textSecondary, bold = selected, singleLine = true, tabular = true)
                    )
                }
                if (selected) {
                    hGap(itemRow, 6)
                    itemRow.addView(label("✓", 13f, palette.accent, bold = true, singleLine = true))
                }
                menuCard.addView(itemRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }

            val allLeading = FrameLayout(activity).apply {
                background = shape(if (selectedDevice == null) palette.surface else palette.surfaceSubtle, 6)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(VectorIconDrawable(UiIcon.DEVICES, if (selectedDevice == null) palette.accent else palette.textSecondary, 1.9f))
                    },
                    FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER)
                )
            }
            addOptionRow(
                selected = selectedDevice == null,
                leading = allLeading,
                title = "全部设备（${devices.size} 台）",
                trailing = totalTokens?.roundToLong()?.let { formatTokens(it, compact = true) },
                statusDotColor = null
            ) { onSelectDevice(null) }

            gap(menuCard, 4)
            divider(menuCard)
            gap(menuCard, 4)

            devices.forEachIndexed { idx, dev ->
                val devId = deviceIds[idx].takeIf { it.isNotEmpty() }
                val devName = dev.label("hostname") ?: dev.label("deviceId") ?: "未命名设备"
                val isSel = selectedIdx == idx
                val dotColor = when (classifyDeviceStatus(dev, referenceMillis)) {
                    DeviceStatus.ONLINE -> palette.okColor
                    DeviceStatus.DELAYED -> palette.warnColor
                    DeviceStatus.OFFLINE -> palette.textSecondary
                    DeviceStatus.UNKNOWN -> null
                }
                val osBadge = BrandCatalog.forOs(dev.label("osName"), dev.label("platform"))?.let { osBrand ->
                    brandBadge(osBrand, sizeDp = 22, iconDp = 13, radiusDp = 6)
                }
                addOptionRow(
                    selected = isSel,
                    leading = osBadge,
                    title = devName,
                    trailing = formatTokens(metricsByDevice[idx].tokens, compact = true),
                    statusDotColor = dotColor
                ) { onSelectDevice(devId) }
            }

            body.addView(menuCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        gap(body, 12)

        // 2A. All Devices Comparison Cards (tap any card to drill into that device)
        if (selectedDevice == null) {
            devices.forEachIndexed { idx, device ->
                val metrics = metricsByDevice[idx]
                val devId = deviceIds[idx].takeIf { it.isNotEmpty() }
                val box = card(body, onClick = devId?.let { id -> { onSelectDevice(id) } })
                val name = device.label("hostname") ?: device.label("deviceId") ?: "未命名设备"
                val head = row()
                BrandCatalog.forOs(device.label("osName"), device.label("platform"))?.let { osBrand ->
                    head.addView(brandBadge(osBrand, sizeDp = 26, iconDp = 15, radiusDp = 7))
                    hGap(head, 8)
                }
                head.addView(label(name, 17f, palette.textPrimary, bold = true, singleLine = true), stretch())
                hGap(head, 8)
                when (classifyDeviceStatus(device, referenceMillis)) {
                    DeviceStatus.ONLINE -> head.addView(statusBadge("在线", palette.okColor, palette.okBg, palette.okColor))
                    DeviceStatus.DELAYED -> head.addView(statusBadge("上报延迟", palette.warnColor, palette.warnBg, palette.warnColor))
                    DeviceStatus.OFFLINE -> head.addView(statusBadge("已离线", palette.textSecondary, palette.surfaceSubtle, palette.textSecondary))
                    DeviceStatus.UNKNOWN -> Unit
                }
                box.addView(head)

                val devTokens = metrics.tokens
                val devCost = metrics.costUsd
                val system = listOfNotNull(device.label("osName"), device.label("osVersion")).joinToString(" ")
                    .ifBlank { device.label("platform").orEmpty() }
                val share = if (metrics.periodStale) {
                    "${overviewPeriod.label}未上报"
                } else {
                    formatShare(devTokens?.toDouble(), totalTokens)?.let { "占比 $it" }
                }
                val subtitle = listOfNotNull(system.takeIf { it.isNotEmpty() }, share).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    gap(box, 5)
                    box.addView(label(subtitle, 12.5f, palette.textSecondary, singleLine = true))
                }

                gap(box, 12)
                val metricsRow = row()
                val leftCell = column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = shape(palette.surfaceSubtle, 11)
                    pad(this, 10, 11)
                }
                leftCell.addView(
                    label("${overviewPeriod.label} Token", 11.5f, palette.textSecondary, singleLine = true).apply {
                        gravity = Gravity.CENTER
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                )
                gap(leftCell, 5)
                leftCell.addView(
                    autoSizeLabel(
                        formatTokens(devTokens, compact),
                        13,
                        18,
                        palette.textPrimary,
                        bold = true,
                        tabular = true,
                        gravity = Gravity.CENTER
                    ),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(25))
                )
                metricsRow.addView(leftCell, stretch(1f))
                hGap(metricsRow, 8)

                val rightCell = column().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = shape(palette.surfaceSubtle, 11)
                    pad(this, 10, 11)
                }
                rightCell.addView(
                    label("估算费用", 11.5f, palette.textSecondary, singleLine = true).apply {
                        gravity = Gravity.CENTER
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                )
                gap(rightCell, 5)
                rightCell.addView(
                    autoSizeLabel(
                        moneyLabel(devCost, metrics.costEstimated),
                        13,
                        18,
                        palette.accent,
                        bold = true,
                        tabular = true,
                        gravity = Gravity.CENTER
                    ),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(25))
                )
                metricsRow.addView(rightCell, stretch(1f))
                box.addView(metricsRow)

                if (metrics.unpricedTokens > 0L) {
                    gap(box, 7)
                    box.addView(label("含未计价用量", 11.5f, palette.textSecondary))
                }
                gap(box, 12)
                divider(box)
                gap(box, 9)
                val footer = row()
                val reported = formatIsoTime(device.label("receivedAt")) ?: "—"
                footer.addView(label("最后上报 $reported", 12f, palette.textSecondary, singleLine = true, tabular = true), stretch())
                if (devId != null) {
                    hGap(footer, 8)
                    footer.addView(label("查看详情", 12f, palette.accent, bold = true, singleLine = true))
                    hGap(footer, 2)
                    footer.addView(
                        ImageView(activity).apply {
                            setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, palette.accent, 1.9f))
                        },
                        LinearLayout.LayoutParams(dp(13), dp(13))
                    )
                }
                box.addView(footer)
            }
            return
        }

        // 2B. Single-Device Analytics View (Hero + Period Trend + 52-Week Heatmap + Rankings)
        val devId = deviceIds[selectedIdx].takeIf { it.isNotEmpty() }
        val devName = selectedDevice.label("hostname") ?: selectedDevice.label("deviceId") ?: "未命名设备"
        val devMetrics = metricsByDevice[selectedIdx]
        val devHistory = deviceHistory?.historyFor(devId)
        val devDashboard = DeviceHistory.dashboardFor(selectedDevice, deviceHistory, devId, today)
        val devBreakdown = devHistory?.periodTokenBreakdown(overviewPeriod, today)
        val system = listOfNotNull(selectedDevice.label("osName"), selectedDevice.label("osVersion")).joinToString(" ")
            .ifBlank { selectedDevice.label("platform").orEmpty() }
        val shareOfAll = if (devMetrics.periodStale) {
            "${overviewPeriod.label}未上报"
        } else {
            formatShare(devMetrics.tokens?.toDouble(), totalTokens)?.let { "占全部 $it" }
        }

        // Hero Metric Card
        val hero = heroCard(body)
        val kickerRow = row()
        kickerRow.addView(
            label("${overviewPeriod.label} Token 用量", 13.5f, palette.heroMuted, bold = true, singleLine = true),
            stretch()
        )
        var heroChevron: ImageView? = null
        if (devBreakdown != null) {
            val hitPct = devBreakdown.takeIf { it.cacheReadTokens > 0L }?.cacheHitRatio?.let { (it * 100f).roundToInt() }
            val cacheLabel = if (hitPct != null) "缓存 $hitPct%" else "构成"
            val cacheChip = row().apply {
                background = shape(palette.heroChipBg, 99)
                setPadding(dp(9), dp(4), dp(7), dp(4))
            }
            cacheChip.addView(label(cacheLabel, 11.5f, palette.heroChipText, bold = true, singleLine = true, tabular = true))
            hGap(cacheChip, 2)
            heroChevron = ImageView(activity).apply {
                setImageDrawable(
                    VectorIconDrawable(
                        if (heroBreakdownExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        palette.heroChipText,
                        2.0f
                    )
                )
            }
            cacheChip.addView(heroChevron, LinearLayout.LayoutParams(dp(12), dp(12)))
            kickerRow.addView(cacheChip)
            hGap(kickerRow, 6)
        }
        val costChip = label(moneyLabel(devMetrics.costUsd, devMetrics.costEstimated), 12.5f, palette.heroChipText, bold = true, singleLine = true, tabular = true).apply {
            background = shape(palette.heroChipBg, 99)
            pad(this, 10, 4)
        }
        kickerRow.addView(costChip)
        hero.addView(kickerRow)
        gap(hero, 10)
        hero.addView(
            autoSizeLabel(
                formatTokens(devMetrics.tokens, compact),
                24,
                38,
                palette.heroTitle,
                bold = true,
                tabular = true,
                gravity = Gravity.CENTER
            ),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        )
        gap(hero, 10)

        val subRow = row()
        val leftSub = listOfNotNull(system.takeIf { it.isNotEmpty() }, shareOfAll).joinToString(" · ")
            .ifEmpty { "单设备视角" }
        subRow.addView(label(leftSub, 12f, palette.heroMuted, singleLine = true), stretch())
        val reported = formatIsoTime(selectedDevice.label("receivedAt"))
        if (reported != null) {
            hGap(subRow, 8)
            subRow.addView(label("上报 $reported", 12f, palette.heroMuted, singleLine = true, tabular = true))
        }
        hero.addView(subRow)
        if (devMetrics.unpricedTokens > 0L) {
            gap(hero, 6)
            hero.addView(
                label("含 ${formatTokens(devMetrics.unpricedTokens, compact)} 未计价 Token", 11.5f, palette.heroMuted, singleLine = true).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }
        if (devBreakdown != null && heroChevron != null) {
            val isLightHero = !palette.isDark && palette.id == ThemeId.SWISS
            val compPanel = column().apply {
                visibility = if (heroBreakdownExpanded) View.VISIBLE else View.GONE
            }
            gap(compPanel, 12)
            compPanel.addView(
                View(activity).apply { setBackgroundColor(if (isLightHero) palette.border else 0x33FFFFFF) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))
            )
            gap(compPanel, 10)
            addHeroTokenCompositionBlock(compPanel, devBreakdown, isLightHero)
            hero.addView(compPanel)

            var isOpen = heroBreakdownExpanded
            hero.isClickable = true
            hero.isFocusable = true
            hero.setOnClickListener {
                isOpen = !isOpen
                compPanel.visibility = if (isOpen) View.VISIBLE else View.GONE
                heroChevron.setImageDrawable(
                    VectorIconDrawable(
                        if (isOpen) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        palette.heroChipText,
                        2.0f
                    )
                )
                onToggleHeroBreakdown(isOpen)
            }
        }

        // Period Trend Card for this device
        val devTrend = buildOverviewTrend(overviewPeriod, devDashboard, devHistory, today)
        addOverviewTrendCard(body = body, trend = devTrend, onOpenTrends = null)

        // 52-Week Activity Heatmap for this device
        val devHeatmap = buildActivityHeatmap(
            history = devHistory,
            endDate = today,
            weeks = 52,
            todayOverride = statsTodayHistoryDay(devDashboard, today)
        )
        addActivityHeatmapCard(
            body = body,
            heatmap = devHeatmap,
            compact = compact,
            selectedDate = selectedHeatmapDate,
            savedScrollX = savedHeatmapScrollX,
            onSelectDate = onHeatmapDateSelected,
            onScrollChanged = onHeatmapScrollChanged,
            onOpenTrends = null
        )

        // Full Tool / Model / Vendor Rankings for this device
        sectionHeading(body, "$devName 用量排行")
        rankings(
            body = body,
            data = devDashboard,
            period = resolveRankingPeriodJson(overviewPeriod, devDashboard, devHistory, today),
            history = devHistory,
            overviewPeriod = overviewPeriod,
            dimension = rankDimension,
            byCost = rankByCost,
            limit = rankLimit,
            compact = compact,
            onSelectDimension = onSelectRankDimension,
            onToggleSort = onToggleRankSort,
            onShowMore = onShowMoreRankings
        )
    }

    fun accounts(
        body: LinearLayout,
        data: Dashboard?,
        inactiveExpanded: Boolean,
        onToggleInactive: () -> Unit
    ) {
        val groups = partitionAccounts(data?.accounts.orEmpty())
        if (groups.active.isEmpty() && groups.inactive.isEmpty()) {
            emptyCard(body, "暂无账号额度", "等待桌面客户端上报账号与配额窗口")
            return
        }

        // Summary badge row
        val summaryRow = row()
        val summaryTitle = if (groups.active.isNotEmpty()) "可用额度" else "账号状态"
        summaryRow.addView(label(summaryTitle, 14.5f, palette.textPrimary, bold = true, singleLine = true), stretch())
        val badgeText = when {
            groups.active.isNotEmpty() && groups.inactive.isNotEmpty() -> "${groups.active.size} 有效 · ${groups.inactive.size} 未启用"
            groups.active.isNotEmpty() -> "${groups.active.size} 个有效"
            else -> "暂无有效 · ${groups.inactive.size} 未启用"
        }
        val (bgFg, bgFill) = if (groups.active.isNotEmpty()) palette.okColor to palette.okBg else palette.textSecondary to palette.surfaceSubtle
        summaryRow.addView(statusBadge(badgeText, bgFg, bgFill))
        body.addView(summaryRow)
        gap(body, 10)

        // Active accounts with progress bars
        for (account in groups.active) {
            val box = card(body)
            val head = row()
            head.addView(brandBadge(BrandCatalog.forProvider(account.provider.ifBlank { account.title }), sizeDp = 26, iconDp = 15, radiusDp = 7))
            hGap(head, 8)
            head.addView(label(account.title, 16f, palette.textPrimary, bold = true, singleLine = true), stretch())
            hGap(head, 8)
            val badgeLabel = listOfNotNull(
                account.planLabel,
                if (account.stale) "上报延迟" else account.statusText
            ).joinToString(" · ").ifEmpty { "已上报" }
            val (fg, bg) = severityColors(account.severity)
            head.addView(statusBadge(badgeLabel, fg, bg))
            box.addView(head)

            formatIsoTime(account.updatedAt)?.let { ts ->
                gap(box, 4)
                box.addView(label("上报于 $ts", 11.5f, palette.textSecondary, singleLine = true, tabular = true))
            }

            for (window in account.windows) {
                gap(box, 10)
                divider(box)
                gap(box, 10)
                val winLabel = window.label("label") ?: translateWindowKind(window.label("kind"))
                val ratio = windowRemainingRatio(window)
                val barColor = metricColorForRatio(ratio)

                val winHead = row()
                winHead.addView(label(winLabel, 14f, palette.textPrimary, bold = true, singleLine = true), stretch())
                hGap(winHead, 8)
                winHead.addView(label(formatWindowRemaining(window), 14f, barColor, bold = true, singleLine = true, tabular = true))
                box.addView(winHead)

                if (ratio != null) {
                    gap(box, 7)
                    box.addView(progressBar(ratio, barColor, heightDp = 6))
                }

                val usedText = window.amount("usedPercent")?.takeIf { it <= 100.0 }?.let { "已用 ${formatDecimal(it)}%" }
                    ?: window.amount("used")?.let { "已用 ${formatDecimal(it)}" }
                val resetText = formatResetHint(window.label("resetsAt"))
                if (usedText != null || resetText != null) {
                    gap(box, 6)
                    val meta = row()
                    meta.addView(label(usedText.orEmpty(), 12f, palette.textSecondary, singleLine = true, tabular = true), stretch())
                    if (resetText != null) {
                        hGap(meta, 8)
                        meta.addView(label(resetText, 12f, palette.textSecondary, singleLine = true, tabular = true))
                    }
                    box.addView(meta)
                }
            }
        }

        // Inactive accounts: drawer when active exists, auto-expanded compact table when active is empty
        if (groups.inactive.isNotEmpty()) {
            if (groups.active.isEmpty()) {
                val info = column().apply {
                    background = shape(palette.surfaceSubtle, 12, palette.border, 1)
                    pad(this, 14, 11)
                }
                info.addView(label("桌面端暂未上报可用额度窗口，已为你收纳以下账号：", 12.5f, palette.textSecondary))
                body.addView(info, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                gap(body, 10)
                renderCompactInactiveList(body, groups.inactive)
            } else {
                val drawerBar = row().apply {
                    background = rippleShape(palette.surfaceSubtle, 12, palette.border, 1)
                    pad(this, 14, 12)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onToggleInactive() }
                }
                drawerBar.addView(
                    label("未配置 / 暂不可用账号（${groups.inactive.size}）", 13.5f, palette.textSecondary, bold = true, singleLine = true),
                    stretch()
                )
                drawerBar.addView(
                    ImageView(activity).apply {
                        setImageDrawable(
                            VectorIconDrawable(
                                if (inactiveExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                                palette.textSecondary,
                                2.0f
                            )
                        )
                    },
                    LinearLayout.LayoutParams(dp(16), dp(16))
                )
                body.addView(drawerBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                gap(body, 10)
                if (inactiveExpanded) {
                    renderCompactInactiveList(body, groups.inactive)
                }
            }
        }
    }

    private fun renderCompactInactiveList(body: LinearLayout, inactive: List<AccountDisplay>) {
        val listCard = card(body, hPadDp = 14, vPadDp = 8)
        inactive.forEachIndexed { idx, acc ->
            if (idx > 0) divider(listCard)
            val rowView = row().apply { setPadding(0, dp(10), 0, dp(10)) }
            rowView.addView(brandBadge(BrandCatalog.forProvider(acc.provider.ifBlank { acc.title }), sizeDp = 26, iconDp = 15, radiusDp = 7))
            hGap(rowView, 10)
            val leftCol = column()
            leftCol.addView(label(acc.title, 14f, palette.textPrimary, bold = true, singleLine = true))
            val sub = listOfNotNull(
                acc.planLabel,
                formatIsoTime(acc.updatedAt)?.let { "同步于 $it" }
            ).joinToString(" · ")
            if (sub.isNotEmpty()) {
                gap(leftCol, 2)
                leftCol.addView(label(sub, 11.5f, palette.textSecondary, singleLine = true, tabular = true))
            }
            rowView.addView(leftCol, stretch())
            hGap(rowView, 10)
            val statusLabel = when {
                acc.stale -> "上报延迟"
                acc.statusText != null -> acc.statusText
                else -> "无额度窗口"
            }
            val (fg, bg) = severityColors(acc.severity)
            rowView.addView(statusBadge(statusLabel, fg, bg))
            listCard.addView(rowView)
        }
    }

    private fun formatWindowRemaining(window: JSONObject): String {
        window.amount("remainingPercent")?.takeIf { it <= 100.0 }?.let { return "剩 ${formatDecimal(it)}%" }
        window.amount("usedPercent")?.takeIf { it <= 100.0 }?.let { return "剩 ${formatDecimal((100.0 - it).coerceAtLeast(0.0))}%" }
        val unit = window.label("currency").orEmpty()
        window.amount("remaining")?.let { return "剩 ${formatDecimal(it)} $unit".trim() }
        return "—"
    }

    fun history(
        body: LinearLayout,
        history: History?,
        statsTodayTokens: Long?,
        trendPeriod: OverviewPeriod,
        availableTrendPeriods: List<OverviewPeriod>,
        byCost: Boolean,
        compact: Boolean,
        chartStyle: TrendChartStyle,
        selectedKey: String?,
        expandedKey: String?,
        onSelectTrendPeriod: (OverviewPeriod) -> Unit,
        onSelectMetric: (Boolean) -> Unit,
        onToggleChartStyle: () -> Unit,
        onSelectedKeyChanged: (String) -> Unit,
        onExpandedKeyChanged: (String?) -> Unit
    ) {
        val selectedPos = availableTrendPeriods.indexOf(trendPeriod).coerceAtLeast(0)
        if (availableTrendPeriods.size <= 2) {
            // Compact single-row dual toolbar when 1-2 time scales are active
            val toolbar = row()
            if (availableTrendPeriods.size == 2) {
                val lenBar = segmentedBar(availableTrendPeriods.map { it.label }, selectedPos, heightDp = 38) {
                    onSelectTrendPeriod(availableTrendPeriods[it])
                }
                toolbar.addView(lenBar, stretchFixed(38, 1f))
                hGap(toolbar, 8)
            }
            val metricBar = segmentedBar(listOf("Token", "费用"), if (byCost) 1 else 0, heightDp = 38) {
                onSelectMetric(it == 1)
            }
            toolbar.addView(metricBar, stretchFixed(38, 1f))
            body.addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            gap(body, 12)
        } else {
            // Full-width period bar on Row 1 + Metric bar on Row 2 when 3-4 scales are active
            body.addView(
                segmentedBar(
                    labels = availableTrendPeriods.map { it.label },
                    selectedIndex = selectedPos,
                    heightDp = 38,
                    minSp = 10,
                    maxSp = 12,
                    itemPadDp = 4
                ) { onSelectTrendPeriod(availableTrendPeriods[it]) }
            )
            gap(body, 8)
            body.addView(
                segmentedBar(listOf("Token", "费用"), if (byCost) 1 else 0, heightDp = 36) {
                    onSelectMetric(it == 1)
                }
            )
            gap(body, 12)
        }

        val today = LocalDate.now()
        val series = buildTrendSeries(trendPeriod, history, today, routeRuntime, modelAliases, pricingRuntime)
        val points = series.points
        val summary = summarizeTrendSeries(points, byCost)
        if (points.isEmpty() || summary.activeDays == 0) {
            emptyCard(body, "${trendPeriod.label}暂无${if (byCost) "费用" else "用量"}记录", "点击右上角刷新或下拉同步 Hub 历史数据")
            return
        }

        // Resolve selected index (sticky by key, fallback to most recent active point)
        var currentSelected = points.indexOfFirst { it.key == selectedKey }
        if (currentSelected < 0) currentSelected = summary.defaultSelectedIndex.coerceAtLeast(0)

        // Centered Dual KPI summary cards (50:50)
        val kpiRow = row()
        val leftHolder = column()
        val totalCard = card(leftHolder, hPadDp = 12, vPadDp = 12, addBottomGap = false).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            minimumHeight = dp(88)
        }
        totalCard.addView(
            label(series.totalLabel, 12f, palette.textSecondary, singleLine = true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        gap(totalCard, 5)
        val totalText = if (byCost) money(summary.total) else formatTokens(summary.total?.roundToLong(), compact = true)
        totalCard.addView(
            autoSizeLabel(totalText, 14, 21, palette.textPrimary, bold = true, tabular = true, gravity = Gravity.CENTER),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(27))
        )
        gap(totalCard, 4)
        val totalSub = if (!byCost && summary.totalCost != null) {
            "活跃 ${summary.activeDays} ${series.activeUnit} · ${money(summary.totalCost)}"
        } else {
            "活跃 ${summary.activeDays} ${series.activeUnit}"
        }
        totalCard.addView(
            autoSizeLabel(totalSub, 9, 11, palette.accent, bold = true, tabular = true, gravity = Gravity.CENTER),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16))
        )
        kpiRow.addView(leftHolder, stretch(1f))

        hGap(kpiRow, 10)

        val rightHolder = column()
        val avgCard = card(rightHolder, hPadDp = 12, vPadDp = 12, addBottomGap = false).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            minimumHeight = dp(88)
        }
        avgCard.addView(
            label(series.averageLabel, 12f, palette.textSecondary, singleLine = true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        gap(avgCard, 5)
        val avgText = if (byCost) money(summary.dailyAverage) else formatTokens(summary.dailyAverage?.roundToLong(), compact = true)
        avgCard.addView(
            autoSizeLabel(avgText, 14, 21, palette.textPrimary, bold = true, tabular = true, gravity = Gravity.CENTER),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(27))
        )
        gap(avgCard, 4)
        val peakLabel = if (summary.peakIndex in points.indices) {
            val peakPt = points[summary.peakIndex]
            val peakVal = if (byCost) money(peakPt.costUsd) else formatTokens(peakPt.tokens, compact = true)
            "峰值 ${peakPt.shortLabel} · $peakVal"
        } else {
            "—"
        }
        avgCard.addView(
            autoSizeLabel(peakLabel, 9, 11, palette.textSecondary, bold = false, tabular = true, gravity = Gravity.CENTER),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16))
        )
        kpiRow.addView(rightHolder, stretch(1f))
        body.addView(kpiRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(body, 12)

        // Interactive Chart Card with inline Bar / Line toggle
        sectionHeading(
            body,
            if (series.isMonthly) "月度走势" else "趋势走势",
            trailing = if (chartStyle == TrendChartStyle.BAR) "切折线图" else "切柱状图",
            onTrailingClick = onToggleChartStyle
        )
        val chartCard = card(body)
        val tipBar = row().apply {
            background = shape(palette.accentSoft, 10)
            pad(this, 11, 8)
        }
        val tipDate = label("", 12.5f, palette.accent, bold = true, singleLine = true, tabular = true)
        val tipMetrics = autoSizeLabel("", 10, 13, palette.textPrimary, bold = true, tabular = true, gravity = Gravity.END or Gravity.CENTER_VERTICAL)
        tipBar.addView(tipDate)
        hGap(tipBar, 8)
        tipBar.addView(tipMetrics, LinearLayout.LayoutParams(0, dp(20), 1f))
        chartCard.addView(tipBar)
        gap(chartCard, 12)

        // Keep references to rows so drag/click updates highlight smoothly at 60fps without rebuilding the view tree!
        val rowViews = mutableMapOf<Int, Triple<LinearLayout, TextView, TextView>>()
        val expandContainers = mutableMapOf<Int, Pair<LinearLayout, ImageView>>()
        var expandedIdx: Int? = points.indexOfFirst { it.key == expandedKey }.takeIf { it >= 0 }
        lateinit var chartView: TrendChartView

        fun applySelection(idx: Int, notifyHost: Boolean) {
            currentSelected = idx
            val pt = points[idx]
            tipDate.text = "选中 ${pt.shortLabel}"
            tipMetrics.text = if (pt.tokens == null && pt.costUsd == null) {
                if (series.isMonthly) "当月无上报数据" else "当日无上报数据"
            } else {
                listOfNotNull(
                    pt.tokens?.let { "${formatTokens(it, compact)} Token" },
                    pt.costUsd?.let { money(it) }
                ).joinToString(" · ")
            }
            rowViews.forEach { (rowIdx, views) ->
                val isSel = rowIdx == idx
                views.first.background = if (isSel) shape(palette.accentSoft, 8) else null
                views.second.setTextColor(if (isSel) palette.accent else palette.textSecondary)
                views.second.setTypeface(Typeface.DEFAULT, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                views.third.setTextColor(if (isSel) palette.accent else palette.textPrimary)
            }
            if (notifyHost) onSelectedKeyChanged(pt.key)
        }

        fun toggleExpand(idx: Int) {
            val next = if (expandedIdx == idx) null else idx
            expandedIdx = next
            expandContainers.forEach { (rowIdx, pair) ->
                val isExp = rowIdx == next
                pair.first.visibility = if (isExp) View.VISIBLE else View.GONE
                pair.second.setImageDrawable(
                    VectorIconDrawable(
                        if (isExp) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                        if (isExp) palette.accent else palette.textSecondary,
                        1.9f
                    )
                )
            }
            onExpandedKeyChanged(next?.let { points[it].key })
        }

        chartView = TrendChartView(
            context = activity,
            values = points.map { if (byCost) it.costUsd else it.tokens?.toDouble() },
            average = summary.dailyAverage,
            selectedIndex = currentSelected,
            palette = palette,
            style = chartStyle
        ) { newIdx ->
            applySelection(newIdx, notifyHost = true)
        }
        chartCard.addView(chartView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(136)))
        gap(chartCard, 6)

        val axis = row()
        axis.addView(label(points.first().shortLabel, 11f, palette.textSecondary, singleLine = true, tabular = true), stretch())
        axis.addView(
            label("均值 $avgText", 11f, palette.textSecondary, singleLine = true, tabular = true).apply { gravity = Gravity.CENTER },
            stretch()
        )
        axis.addView(
            label(points.last().shortLabel, 11f, palette.textSecondary, singleLine = true, tabular = true).apply { gravity = Gravity.END },
            stretch()
        )
        chartCard.addView(axis)

        // Daily / Monthly Breakdown Card with Accordion Model & Token Composition Expand
        val hasAnyDetail = points.any { it.perModel.isNotEmpty() || it.breakdown != null }
        sectionHeading(body, series.detailHeading, if (hasAnyDetail) "点击展开明细" else "点击切换高亮")
        val listCard = card(body, hPadDp = 10, vPadDp = 8)
        for (idx in points.indices.reversed()) {
            val pt = points[idx]
            val slices = summarizeModelsMap(pt.perModel, pt.tokens, pt.costUsd, byCost, topLimit = 3, modelAliases = modelAliases)
            val hasExpand = slices.isNotEmpty() || pt.breakdown != null
            val isExpanded = idx == expandedIdx && hasExpand

            val itemRow = row().apply {
                pad(this, 8, 9)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    chartView.setSelectedIndex(idx)
                    applySelection(idx, notifyHost = true)
                    if (hasExpand) toggleExpand(idx)
                }
            }
            val dateTv = label(pt.shortLabel, 13.5f, palette.textSecondary, singleLine = true, tabular = true)
            itemRow.addView(dateTv, stretch())

            val primary = if (byCost) {
                money(pt.costUsd) + if ((pt.unpriced ?: 0L) > 0L) " *" else ""
            } else {
                formatTokens(pt.tokens, compact)
            }
            val secondary = if (byCost) {
                pt.tokens?.let { formatTokens(it, compact = true) }
            } else {
                pt.costUsd?.let { money(it) }
            }
            val primaryTv = label(primary, 14f, palette.textPrimary, bold = true, singleLine = true, tabular = true)
            itemRow.addView(primaryTv)
            if (secondary != null) {
                hGap(itemRow, 8)
                itemRow.addView(label(secondary, 12f, palette.textSecondary, singleLine = true, tabular = true))
            }
            var chevronView: ImageView? = null
            if (hasExpand) {
                hGap(itemRow, 6)
                chevronView = ImageView(activity).apply {
                    setImageDrawable(
                        VectorIconDrawable(
                            if (isExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                            if (isExpanded) palette.accent else palette.textSecondary,
                            1.9f
                        )
                    )
                }
                itemRow.addView(chevronView, LinearLayout.LayoutParams(dp(14), dp(14)))
            }
            listCard.addView(itemRow)
            rowViews[idx] = Triple(itemRow, dateTv, primaryTv)

            if (hasExpand && chevronView != null) {
                val panel = column().apply {
                    background = shape(palette.surfaceSubtle, 10)
                    pad(this, 10, 9)
                    visibility = if (isExpanded) View.VISIBLE else View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(6))
                    }
                }
                pt.breakdown?.let { b ->
                    addTokenCompositionBlock(panel, b)
                    if (slices.isNotEmpty()) {
                        gap(panel, 8)
                        divider(panel)
                        gap(panel, 8)
                    }
                }
                slices.forEachIndexed { sIdx, slice ->
                    if (sIdx > 0) gap(panel, 8)
                    val sRow = row()
                    if (slice.isOther) {
                        val dotBox = FrameLayout(activity).apply {
                            background = shape(palette.border, 5)
                            addView(
                                View(activity).apply { background = shape(palette.textSecondary, 99) },
                                FrameLayout.LayoutParams(dp(5), dp(5), Gravity.CENTER)
                            )
                        }
                        sRow.addView(dotBox, LinearLayout.LayoutParams(dp(18), dp(18)))
                    } else {
                        sRow.addView(brandBadge(BrandCatalog.forModel(slice.name, modelAliases), sizeDp = 18, iconDp = 11, radiusDp = 5))
                    }
                    hGap(sRow, 7)
                    val sliceDisplayName = if (slice.isOther) slice.name else BrandCatalog.formatModelName(slice.name, modelAliases)
                    sRow.addView(
                        label(
                            sliceDisplayName,
                            12.5f,
                            if (slice.isOther) palette.textSecondary else palette.textPrimary,
                            bold = !slice.isOther,
                            singleLine = true
                        ),
                        stretch()
                    )
                    hGap(sRow, 6)
                    val valText = if (byCost) money(slice.costUsd) else formatTokens(slice.tokens, compact)
                    val pctText = formatShare(slice.ratio.toDouble(), 1.0)
                    val rightLabel = listOfNotNull(valText, pctText).joinToString(" · ")
                    sRow.addView(label(rightLabel, 11.5f, palette.textSecondary, singleLine = true, tabular = true))
                    panel.addView(sRow)
                    gap(panel, 4)
                    val barColor = when {
                        slice.isOther -> palette.textSecondary
                        sIdx == 0 -> palette.accent
                        else -> palette.accentSecondary
                    }
                    panel.addView(progressBar(slice.ratio, barColor, heightDp = 4))
                }
                listCard.addView(panel)
                expandContainers[idx] = panel to chevronView
            }
        }

        // Initialize selection display immediately
        applySelection(currentSelected, notifyHost = false)

        // If today's /api/history tokens differ from /api/stats today total, show subtle explanation note
        if (!series.isMonthly) {
            val todayHistoryTokens = points.lastOrNull { it.key == today.toString() }?.tokens
            if (todayHistoryTokens != null && statsTodayTokens != null && todayHistoryTokens != statsTodayTokens) {
                val note = label(
                    "注：历史日数据来自 Hub /api/history，口径与总览实时统计可能存在延迟或时区差异。",
                    11.5f,
                    palette.textSecondary
                ).apply {
                    setPadding(dp(4), 0, dp(4), dp(8))
                }
                body.addView(note)
            }
        }
    }

    private fun addTokenCompositionBlock(parent: LinearLayout, breakdown: TokenBreakdown) {
        val head = row()
        head.addView(label("Token 构成", 11.5f, palette.textSecondary, bold = true, singleLine = true), stretch())
        breakdown.cacheHitRatio?.let { ratio ->
            val pct = ratio * 100f
            val pctText = when {
                pct >= 99.95f -> "100%"
                pct > 0f && pct < 0.1f -> "<0.1%"
                else -> String.format(Locale.US, "%.1f%%", pct)
            }
            val hitLabel = if (breakdown.cacheReadTokens > 0L) "缓存命中 $pctText" else "缓存命中 0%"
            val hitColor = if (breakdown.cacheReadTokens > 0L) palette.accent else palette.textSecondary
            head.addView(label(hitLabel, 11.5f, hitColor, bold = true, singleLine = true, tabular = true))
        }
        parent.addView(head)
        gap(parent, 5)

        val total = breakdown.totalTokens.coerceAtLeast(1L).toDouble()
        val segments = buildList {
            if (breakdown.cacheReadTokens > 0L) add((breakdown.cacheReadTokens / total).toFloat() to palette.accent)
            if (breakdown.cacheWriteTokens > 0L) add((breakdown.cacheWriteTokens / total).toFloat() to palette.warnColor)
            if (breakdown.inputTokens > 0L) add((breakdown.inputTokens / total).toFloat() to palette.accentSecondary)
            if (breakdown.outputTokens > 0L) add((breakdown.outputTokens / total).toFloat() to palette.textSecondary)
        }
        parent.addView(
            StackedSegmentBarView(activity, segments, palette.border),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(5))
        )
        gap(parent, 7)

        val items = buildList {
            add(Triple("缓存读", formatTokens(breakdown.cacheReadTokens, compact = true), palette.accent))
            if (breakdown.cacheWriteTokens > 0L) {
                add(Triple("缓存写", formatTokens(breakdown.cacheWriteTokens, compact = true), palette.warnColor))
            }
            add(Triple("输入", formatTokens(breakdown.inputTokens, compact = true), palette.accentSecondary))
            add(Triple("输出", formatTokens(breakdown.outputTokens, compact = true), palette.textSecondary))
        }
        val grid = row()
        items.forEachIndexed { idx, (title, value, dotColor) ->
            if (idx > 0) hGap(grid, 6)
            val cell = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
            val titleRow = row().apply { gravity = Gravity.CENTER }
            titleRow.addView(
                View(activity).apply { background = shape(dotColor, 99) },
                LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(4) }
            )
            titleRow.addView(label(title, 10.5f, palette.textSecondary, singleLine = true))
            cell.addView(titleRow)
            gap(cell, 2)
            cell.addView(
                autoSizeLabel(value, 10, 12, palette.textPrimary, bold = true, tabular = true, gravity = Gravity.CENTER),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16))
            )
            grid.addView(cell, stretch(1f))
        }
        parent.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun addHeroTokenCompositionBlock(parent: LinearLayout, breakdown: TokenBreakdown, isLightHero: Boolean) {
        val segCache = if (isLightHero) palette.accent else when (palette.id) {
            ThemeId.JADE -> 0xFF5EEAD4.toInt()
            ThemeId.TERRACOTTA -> 0xFFFFAC8C.toInt()
            ThemeId.ROSE -> 0xFFFDA4AF.toInt()
            ThemeId.SKY -> 0xFF7DD3FC.toInt()
            ThemeId.OBSIDIAN -> 0xFF2DD4BF.toInt()
            ThemeId.AURORA -> 0xFFC4B5FD.toInt()
            ThemeId.OLED_GOLD -> 0xFFFCD34D.toInt()
            ThemeId.SWISS -> palette.accent
        }
        val segWrite = if (isLightHero) palette.warnColor else {
            if (palette.id == ThemeId.OLED_GOLD) 0xFFFB923C.toInt() else 0xFFFBBF24.toInt()
        }
        val segInput = if (isLightHero) 0xFF60A5FA.toInt() else when (palette.id) {
            ThemeId.AURORA -> 0xFFF472B6.toInt()
            ThemeId.OLED_GOLD -> 0xFFFB923C.toInt()
            ThemeId.TERRACOTTA, ThemeId.ROSE -> 0xFFFDE68A.toInt()
            else -> 0xFF93C5FD.toInt()
        }
        val segOutput = if (isLightHero) 0xFF94A3B8.toInt() else 0xFFCBD5E1.toInt()
        val trackColor = if (isLightHero) palette.border else 0x29FFFFFF

        val head = row()
        head.addView(label("Token 构成", 11.5f, palette.heroMuted, bold = true, singleLine = true), stretch())
        breakdown.cacheHitRatio?.let { ratio ->
            val pct = ratio * 100f
            val pctText = when {
                pct >= 99.95f -> "100%"
                pct > 0f && pct < 0.1f -> "<0.1%"
                else -> String.format(Locale.US, "%.1f%%", pct)
            }
            val hitLabel = if (breakdown.cacheReadTokens > 0L) "缓存命中 $pctText" else "缓存命中 0%"
            head.addView(label(hitLabel, 11.5f, if (breakdown.cacheReadTokens > 0L) segCache else palette.heroMuted, bold = true, singleLine = true, tabular = true))
        }
        parent.addView(head)
        gap(parent, 6)

        val total = breakdown.totalTokens.coerceAtLeast(1L).toDouble()
        val segments = buildList {
            if (breakdown.cacheReadTokens > 0L) add((breakdown.cacheReadTokens / total).toFloat() to segCache)
            if (breakdown.cacheWriteTokens > 0L) add((breakdown.cacheWriteTokens / total).toFloat() to segWrite)
            if (breakdown.inputTokens > 0L) add((breakdown.inputTokens / total).toFloat() to segInput)
            if (breakdown.outputTokens > 0L) add((breakdown.outputTokens / total).toFloat() to segOutput)
        }
        parent.addView(
            StackedSegmentBarView(activity, segments, trackColor),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(5))
        )
        gap(parent, 8)

        val items = buildList {
            add(Triple("缓存读", formatTokens(breakdown.cacheReadTokens, compact = true), segCache))
            if (breakdown.cacheWriteTokens > 0L) {
                add(Triple("缓存写", formatTokens(breakdown.cacheWriteTokens, compact = true), segWrite))
            }
            add(Triple("输入", formatTokens(breakdown.inputTokens, compact = true), segInput))
            add(Triple("输出", formatTokens(breakdown.outputTokens, compact = true), segOutput))
        }
        val grid = row()
        items.forEachIndexed { idx, (title, value, dotColor) ->
            if (idx > 0) hGap(grid, 6)
            val cell = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
            val titleRow = row().apply { gravity = Gravity.CENTER }
            titleRow.addView(
                View(activity).apply { background = shape(dotColor, 99) },
                LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(4) }
            )
            titleRow.addView(label(title, 10.5f, palette.heroMuted, singleLine = true))
            cell.addView(titleRow)
            gap(cell, 2)
            cell.addView(
                autoSizeLabel(value, 10, 12, palette.heroTitle, bold = true, tabular = true, gravity = Gravity.CENTER),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16))
            )
            grid.addView(cell, stretch(1f))
        }
        parent.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
}

private class StackedSegmentBarView(
    context: android.content.Context,
    private val segments: List<Pair<Float, Int>>,
    private val trackColor: Int,
    private val gapPx: Float = 0f
) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val clipPath = android.graphics.Path()
    private val rect = android.graphics.RectF()

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipPath(clipPath)
        paint.color = trackColor
        canvas.drawRect(rect, paint)
        val nonZero = segments.filter { it.first > 0f }
        val totalGap = if (nonZero.size > 1) gapPx * (nonZero.size - 1) else 0f
        val usableW = (w - totalGap).coerceAtLeast(0f)
        var x = 0f
        nonZero.forEachIndexed { idx, (ratio, color) ->
            val segW = if (idx == nonZero.lastIndex && x + usableW * ratio >= w - 1f) {
                (w - x).coerceAtLeast(0f)
            } else {
                (usableW * ratio).coerceAtLeast(h * 0.5f)
            }
            if (segW > 0f && x < w) {
                paint.color = color
                canvas.drawRect(x, 0f, (x + segW).coerceAtMost(w), h, paint)
                x += segW + gapPx
            }
        }
        canvas.restoreToCount(saved)
    }
}

private class RestoringHorizontalScrollView(
    context: android.content.Context,
    private val initialScrollX: Int?,
    private val onUserScrollChanged: (Int) -> Unit
) : HorizontalScrollView(context) {
    private var initialized = false

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (!initialized && childCount > 0) {
            val child = getChildAt(0)
            val viewportWidth = width - paddingLeft - paddingRight
            if (viewportWidth > 0 && child.width > 0) {
                val maxScroll = (child.width - viewportWidth).coerceAtLeast(0)
                val targetX = initialScrollX?.coerceIn(0, maxScroll) ?: maxScroll
                initialized = true
                if (scrollX != targetX) {
                    scrollTo(targetX, 0)
                }
            }
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (initialized) {
            onUserScrollChanged(l)
        }
    }
}
