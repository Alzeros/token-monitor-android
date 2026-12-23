package dev.tokenmonitor.widget

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate

class DashboardActivity : Activity() {
    private val store by lazy { MonitorStore(this) }
    private val uiPrefs by lazy { UiPrefs(this) }
    private lateinit var pages: DashboardPages

    private val tabLabels = listOf("总览", "排行", "设备", "额度", "趋势")
    private val tabIcons = listOf(UiIcon.OVERVIEW, UiIcon.RANKING, UiIcon.DEVICES, UiIcon.QUOTA, UiIcon.TREND)
    private val pageTitles = listOf("Token Monitor", "用量排行", "设备明细", "账号额度", "历史趋势")

    private var appliedTheme: ThemeId? = null
    private var appliedTabs: List<AppTab> = emptyList()
    private var tab = 0
    private var period = 0
    private var overviewPeriod = OverviewPeriod.TODAY
    private var trendPeriod = OverviewPeriod.LAST_7D
    private var selectedHeatmapDate: LocalDate? = null
    private var heatmapScrollX: Int? = null
    private var rankDimension = RankDimension.TOOLS
    private var byCost = false
    private var trendCost = false
    private var limit = 20
    private var selectedTrendDate: String? = null
    private var expandedTrendDate: String? = null
    private var heroBreakdownExpanded = false
    private var inactiveExpanded = false
    private var selectedDeviceId: String? = null
    private var devicePickerExpanded = false
    private var deviceHeroBreakdownExpanded = false
    private var selectedDeviceHeatmapDate: LocalDate? = null
    private var deviceHeatmapScrollX: Int? = null
    private var deviceRankDimension = RankDimension.TOOLS
    private var deviceRankByCost = false
    private var deviceRankLimit = 10

    private lateinit var root: LinearLayout
    private lateinit var header: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var refreshBtn: FrameLayout
    private lateinit var refreshIcon: ImageView
    private lateinit var settingsBtn: FrameLayout
    private lateinit var topDivider: View
    private lateinit var bottomDivider: View
    private lateinit var pullRefresh: PullRefreshLayout
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private lateinit var navigation: LinearLayout

    private var refreshAnimator: ObjectAnimator? = null
    private var data: Dashboard? = null
    private var dataSource: String? = null
    private var history: History? = null
    private var historySource: String? = null
    private var deviceHistory: DeviceHistory? = null
    private var deviceHistorySource: String? = null
    private val activeWork = mutableSetOf<String>()
    private var observing: CoroutineScope? = null

    private val redraw = Runnable { render() }
    private val storeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "widgetRefreshingSince") return@OnSharedPreferenceChangeListener
        root.removeCallbacks(redraw)
        root.post(redraw)
    }
    private val uiListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        root.removeCallbacks(redraw)
        root.post {
            ensureThemeApplied()
            render()
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            tab = state.getInt("tab")
            period = state.getInt("period")
            overviewPeriod = OverviewPeriod.fromOrdinal(state.getInt("overviewPeriod", OverviewPeriod.TODAY.ordinal))
            trendPeriod = OverviewPeriod.fromOrdinal(state.getInt("trendPeriod", OverviewPeriod.LAST_7D.ordinal))
            selectedHeatmapDate = state.getString("selectedHeatmapDate")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            rankDimension = RankDimension.fromIndex(
                state.getInt("rankDimension", if (state.getBoolean("models")) RankDimension.MODELS.index else RankDimension.TOOLS.index)
            )
            byCost = state.getBoolean("byCost")
            trendCost = state.getBoolean("trendCost")
            limit = state.getInt("limit", 20)
            selectedTrendDate = state.getString("selectedTrendDate")
            expandedTrendDate = state.getString("expandedTrendDate")
            heroBreakdownExpanded = state.getBoolean("heroBreakdownExpanded")
            inactiveExpanded = state.getBoolean("inactiveExpanded")
            selectedDeviceId = state.getString("selectedDeviceId")
            deviceHeroBreakdownExpanded = state.getBoolean("deviceHeroBreakdownExpanded")
            selectedDeviceHeatmapDate = state.getString("selectedDeviceHeatmapDate")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            deviceRankDimension = RankDimension.fromIndex(state.getInt("deviceRankDimension", RankDimension.TOOLS.index))
            deviceRankByCost = state.getBoolean("deviceRankByCost")
            deviceRankLimit = state.getInt("deviceRankLimit", 10)
        } else {
            val requestedTab = intent.getIntExtra(EXTRA_INITIAL_TAB, -1)
            val enabledIds = uiPrefs.enabledTabs.map { it.index }.toSet()
            if (requestedTab in enabledIds) tab = requestedTab
        }

        val initialPalette = uiPrefs.palette
        appliedTheme = initialPalette.id
        pages = DashboardPages(
            this,
            initialPalette,
            uiPrefs.currencyConfig,
            uiPrefs.modelAliasConfig,
            uiPrefs.routeRuntime,
            uiPrefs.pricingRuntime
        )

        with(pages) {
            root = column()
            if (Build.VERSION.SDK_INT >= 35) {
                root.setOnApplyWindowInsetsListener { view, insets ->
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                    insets
                }
            }

            header = row().apply { pad(this, 16, 10) }
            titleView = label("Token Monitor", 20f, palette.textPrimary, bold = true, singleLine = true)
            header.addView(titleView, stretch())

            refreshBtn = iconButton(UiIcon.REFRESH, "刷新") { request(force = true) }
            refreshIcon = refreshBtn.getChildAt(0) as ImageView
            header.addView(refreshBtn)
            hGap(header, 8)
            settingsBtn = iconButton(UiIcon.SETTINGS, "设置") { openSettings() }
            header.addView(settingsBtn)
            root.addView(header)

            topDivider = View(this@DashboardActivity)
            root.addView(topDivider, LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))

            scroll = ScrollView(this@DashboardActivity).apply {
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            body = column().apply { pad(this, 16, 14) }
            scroll.addView(body)

            pullRefresh = PullRefreshLayout(this@DashboardActivity, scroll, initialPalette) {
                request(force = true)
            }
            root.addView(pullRefresh, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            bottomDivider = View(this@DashboardActivity)
            root.addView(bottomDivider, LinearLayout.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))

            navigation = row().apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(62))
            }
            root.addView(navigation)

            setContentView(root)
        }

        applyChromePalette(initialPalette)
        AppUpdateClient.cleanupOldUpdates(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedTab = intent.getIntExtra(EXTRA_INITIAL_TAB, -1)
        val enabledIds = uiPrefs.enabledTabs.map { it.index }.toSet()
        val resolvedTab = if (requestedTab in enabledIds) requestedTab else AppTab.OVERVIEW.index
        if (requestedTab in 0..4 && tab != resolvedTab) {
            tab = resolvedTab
            if (::navigation.isInitialized) {
                rebuildBottomNav()
                render()
                scroll.scrollTo(0, 0)
                request(force = false)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ensureThemeApplied()
        store.prefs.registerOnSharedPreferenceChangeListener(storeListener)
        uiPrefs.prefs.registerOnSharedPreferenceChangeListener(uiListener)
        observing = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope ->
            for (name in listOf(SyncWorker.IMMEDIATE, SyncWorker.HISTORY, SyncWorker.DEVICES)) scope.launch {
                WorkManager.getInstance(applicationContext).getWorkInfosForUniqueWorkFlow(name)
                    .map { work ->
                        work.any {
                            it.state == WorkInfo.State.RUNNING ||
                                (it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 0)
                        }
                    }
                    .distinctUntilChanged()
                    .collect { active ->
                        val wasBusy = isCurrentTabBusy()
                        if (active) activeWork.add(name) else activeWork.remove(name)
                        val nowBusy = isCurrentTabBusy()
                        updateRefreshChrome(store.isConfigured, nowBusy)
                        val hasTimestamp = store.prefs.getLong(if (tab == 4) "historyTime" else "time", 0L) > 0L
                        if (!hasTimestamp && wasBusy != nowBusy) {
                            render()
                        }
                    }
            }
        }
        render()
        request(force = false)
        if (uiPrefs.autoCheckUpdateEnabled) {
            AppUpdateClient.checkAsync(this, force = false)
        }
    }

    override fun onStop() {
        observing?.cancel()
        activeWork.clear()
        stopRefreshSpin()
        pullRefresh.setRefreshing(false)
        store.prefs.unregisterOnSharedPreferenceChangeListener(storeListener)
        uiPrefs.prefs.unregisterOnSharedPreferenceChangeListener(uiListener)
        root.removeCallbacks(redraw)
        super.onStop()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
        out.putInt("period", period)
        out.putInt("overviewPeriod", overviewPeriod.ordinal)
        out.putInt("trendPeriod", trendPeriod.ordinal)
        out.putString("selectedHeatmapDate", selectedHeatmapDate?.toString())
        out.putInt("limit", limit)
        out.putInt("rankDimension", rankDimension.index)
        out.putBoolean("byCost", byCost)
        out.putBoolean("trendCost", trendCost)
        out.putString("selectedTrendDate", selectedTrendDate)
        out.putString("expandedTrendDate", expandedTrendDate)
        out.putBoolean("heroBreakdownExpanded", heroBreakdownExpanded)
        out.putBoolean("inactiveExpanded", inactiveExpanded)
        out.putString("selectedDeviceId", selectedDeviceId)
        out.putBoolean("deviceHeroBreakdownExpanded", deviceHeroBreakdownExpanded)
        out.putString("selectedDeviceHeatmapDate", selectedDeviceHeatmapDate?.toString())
        out.putInt("deviceRankDimension", deviceRankDimension.index)
        out.putBoolean("deviceRankByCost", deviceRankByCost)
        out.putInt("deviceRankLimit", deviceRankLimit)
    }

    private fun ensureThemeApplied() {
        val current = uiPrefs.themeId
        if (current != appliedTheme) {
            appliedTheme = current
            val p = AppThemes.of(current)
            pages.palette = p
            applyChromePalette(p)
        }
        val currentTabs = uiPrefs.enabledTabs
        if (currentTabs != appliedTabs) {
            if (currentTabs.none { it.index == tab }) {
                tab = AppTab.OVERVIEW.index
            }
            rebuildBottomNav()
        }
    }

    private fun applyChromePalette(p: ThemePalette) {
        AppThemes.applySystemBars(window, p)
        root.setBackgroundColor(p.canvas)
        header.setBackgroundColor(p.canvas)
        titleView.setTextColor(p.textPrimary)
        topDivider.setBackgroundColor(p.border)
        bottomDivider.setBackgroundColor(p.border)
        pullRefresh.applyPalette(p)

        // Rebuild header icon buttons with updated theme tint/fill
        with(pages) {
            val strokeColor = if (p.isDark) p.border else android.graphics.Color.TRANSPARENT
            val strokeW = if (p.isDark) 1 else 0
            refreshBtn.background = rippleShape(p.surfaceSubtle, 10, strokeColor, strokeW)
            refreshIcon.setImageDrawable(VectorIconDrawable(UiIcon.REFRESH, p.accent, 2.0f))
            settingsBtn.background = rippleShape(p.surfaceSubtle, 10, strokeColor, strokeW)
            (settingsBtn.getChildAt(0) as ImageView).setImageDrawable(VectorIconDrawable(UiIcon.SETTINGS, p.accent, 2.0f))
        }
        rebuildBottomNav()
    }

    private fun rebuildBottomNav() {
        val tabs = uiPrefs.enabledTabs
        appliedTabs = tabs
        if (tabs.none { it.index == tab }) {
            tab = AppTab.OVERVIEW.index
        }
        if (tabs.size <= 1) {
            bottomDivider.visibility = View.GONE
            navigation.visibility = View.GONE
            navigation.removeAllViews()
            return
        }
        bottomDivider.visibility = View.VISIBLE
        navigation.visibility = View.VISIBLE
        val selectedPos = tabs.indexOfFirst { it.index == tab }.coerceAtLeast(0)
        pages.buildBottomNav(
            navigation,
            tabs.map { it.label },
            tabs.map { it.icon },
            selectedPos
        ) { pos ->
            val targetIdx = tabs[pos].index
            if (tab != targetIdx) {
                tab = targetIdx
                rebuildBottomNav()
                render()
                scroll.scrollTo(0, 0)
                request(force = false)
            }
        }
    }

    private fun openSettings(section: String? = null) {
        val intent = Intent(this, SettingsActivity::class.java).putExtra("fromDashboard", true)
        if (section != null) intent.putExtra(SettingsActivity.EXTRA_INITIAL_SECTION, section)
        startActivity(intent)
    }

    private fun request(force: Boolean) {
        if (!store.isConfigured) {
            pullRefresh.setRefreshing(false)
            return
        }
        val now = System.currentTimeMillis()
        if (uiPrefs.routeMapEnabled) {
            ModelRouteClient.refreshAsync(this, force = force)
        }
        if (uiPrefs.pricingFallbackEnabled) {
            ModelPricingClient.refreshAsync(this, force = force)
        }
        val needsHistoryUpgrade = history != null &&
            (!history!!.hasBreakdownSchema || !history!!.hasTokenComponentsSchema || !history!!.hasFullModelHistory)
        fun shouldSync(historyFlag: Boolean): Boolean {
            val last = store.prefs.getLong(if (historyFlag) "historyTime" else "time", 0L)
            val missing = !store.prefs.contains(if (historyFlag) "history" else "dashboard")
            val upgrade = historyFlag && needsHistoryUpgrade
            return force || missing || upgrade || (now - last) !in 0L until 300_000L
        }
        val needsDeviceUpgrade = deviceHistory != null && !deviceHistory!!.hasRichDeviceSchema
        fun shouldSyncDevices(): Boolean {
            val last = store.prefs.getLong("deviceHistoryTime", 0L)
            val missing = !store.prefs.contains("deviceHistory")
            return force || missing || needsDeviceUpgrade || (now - last) !in 0L until 300_000L
        }

        when (tab) {
            0, 1 -> {
                if (shouldSync(false)) SyncWorker.refresh(this, history = false, replace = force)
                if (shouldSync(true)) SyncWorker.refresh(this, history = true, replace = force)
            }
            2 -> {
                if (shouldSync(false)) SyncWorker.refresh(this, history = false, replace = force)
                if (shouldSyncDevices()) SyncWorker.refreshDevices(this, replace = force)
            }
            4 -> {
                if (shouldSync(true)) SyncWorker.refresh(this, history = true, replace = force)
            }
            else -> {
                if (shouldSync(false)) SyncWorker.refresh(this, history = false, replace = force)
            }
        }
    }

    private fun startRefreshSpin() {
        if (refreshAnimator?.isRunning == true) return
        refreshAnimator = ObjectAnimator.ofFloat(refreshIcon, "rotation", 0f, 360f).apply {
            duration = 800L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopRefreshSpin() {
        refreshAnimator?.cancel()
        refreshAnimator = null
        refreshIcon.rotation = 0f
    }

    private fun isCurrentTabBusy(): Boolean = when (tab) {
        0 -> SyncWorker.IMMEDIATE in activeWork
        2 -> SyncWorker.IMMEDIATE in activeWork || SyncWorker.DEVICES in activeWork
        4 -> SyncWorker.HISTORY in activeWork
        else -> SyncWorker.IMMEDIATE in activeWork
    }

    private fun updateRefreshChrome(configured: Boolean, busy: Boolean) {
        refreshBtn.isEnabled = configured && !busy
        refreshBtn.alpha = if (!configured) 0.45f else 1f
        if (busy) startRefreshSpin() else {
            stopRefreshSpin()
            pullRefresh.setRefreshing(false)
        }
    }

    private fun render() {
        val configured = store.isConfigured
        val raw = store.prefs.getString("dashboard", null)
        if (raw != dataSource) {
            dataSource = raw
            data = raw?.let { runCatching { Dashboard.parse(it) }.getOrNull() }
        }
        val rawHistory = store.prefs.getString("history", null)
        if (rawHistory != historySource) {
            historySource = rawHistory
            history = rawHistory?.let { runCatching { History.parse(it) }.getOrNull() }
        }
        val rawDevHistory = store.prefs.getString("deviceHistory", null)
        if (rawDevHistory != deviceHistorySource) {
            deviceHistorySource = rawDevHistory
            deviceHistory = rawDevHistory?.let { runCatching { DeviceHistory.parse(it) }.getOrNull() }
        }

        val isHistory = tab == 4
        val busy = isCurrentTabBusy()
        updateRefreshChrome(configured, busy)

        val enabledTabs = uiPrefs.enabledTabs
        if (enabledTabs != appliedTabs) {
            rebuildBottomNav()
        }
        pages.currency = uiPrefs.currencyConfig
        pages.modelAliases = uiPrefs.modelAliasConfig
        pages.routeRuntime = uiPrefs.routeRuntime
        pages.pricingRuntime = uiPrefs.pricingRuntime
        if (uiPrefs.currencyMode == CurrencyMode.CNY && uiPrefs.manualCnyRate == null) {
            ExchangeRateClient.refreshAsync(this)
        }
        if (uiPrefs.routeMapEnabled) {
            ModelRouteClient.refreshAsync(this, force = false)
        }
        if (uiPrefs.pricingFallbackEnabled) {
            ModelPricingClient.refreshAsync(this, force = false)
        }

        titleView.text = pageTitles[tab]
        val compact = uiPrefs.compactNumbers

        body.removeAllViews()
        with(pages) {
            if (!configured) {
                val box = card(body)
                box.addView(label("连接 Token Monitor Hub", 19f, palette.textPrimary, bold = true))
                gap(box, 8)
                box.addView(label("输入桌面客户端使用的 Hub 地址与密钥，即可同步所有设备的 Token 用量、估算费用、账号额度与历史趋势。", 13.5f, palette.textSecondary))
                gap(box, 16)
                box.addView(primaryButton("配置 Hub 连接") { openSettings(SettingsActivity.SECTION_HUB) })
                return
            }

            // Status & Quick Format Meta Bar
            val last = store.prefs.getLong(if (isHistory) "historyTime" else "time", 0L)
            val errMsg = store.prefs.getString(if (isHistory) "historyStatus" else "status", "").orEmpty()
            val metaRow = row()
            val dotColor = when {
                errMsg.isNotBlank() -> palette.warnColor
                last > 0L -> palette.okColor
                else -> palette.textSecondary
            }
            metaRow.addView(
                View(this@DashboardActivity).apply { background = shape(dotColor, 99) },
                LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(6) }
            )
            val statusText = listOfNotNull(
                errMsg.takeIf { it.isNotBlank() },
                if (last > 0L) "已同步 ${formatTimeLabel(last)}" else if (busy) "正在读取 Hub 数据…" else "等待同步"
            ).joinToString(" · ")
            metaRow.addView(
                label(statusText, 12f, if (errMsg.isNotBlank()) palette.warnColor else palette.textSecondary, singleLine = true, tabular = true),
                stretch()
            )
            hGap(metaRow, 8)

            // One-tap compact/exact pill toggle on pages that display big token counts
            if (tab != 3) {
                val modePill = label(
                    if (compact) "简写" else "精确",
                    11.5f,
                    palette.accent,
                    bold = true,
                    singleLine = true
                ).apply {
                    background = rippleShape(palette.accentSoft, 99)
                    pad(this, 10, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        uiPrefs.compactNumbers = !compact
                        WidgetUpdater.scheduleUpdateAll(this@DashboardActivity)
                        render()
                    }
                }
                metaRow.addView(modePill)
            }
            body.addView(metaRow)
            gap(body, 10)

            val enabledPeriods = uiPrefs.enabledPeriods
            if (overviewPeriod !in enabledPeriods) {
                overviewPeriod = enabledPeriods.first()
                overviewPeriod.statsPeriodIndex?.let { period = it }
            }
            val availableTrendPeriods = trendPeriodsFor(enabledPeriods)
            if (trendPeriod !in availableTrendPeriods) {
                trendPeriod = availableTrendPeriods.first()
            }

            // Unified user-enabled period selector across Overview, Rankings, and Devices
            if (tab <= 2) {
                if (enabledPeriods.size > 1) {
                    val selectedPos = enabledPeriods.indexOf(overviewPeriod).coerceAtLeast(0)
                    body.addView(
                        segmentedBar(
                            labels = enabledPeriods.map { it.label },
                            selectedIndex = selectedPos,
                            heightDp = 38,
                            minSp = if (enabledPeriods.size >= 5) 9 else 10,
                            maxSp = if (enabledPeriods.size >= 5) 12 else 13,
                            itemPadDp = if (enabledPeriods.size >= 5) 4 else 6
                        ) { pos ->
                            val next = enabledPeriods[pos]
                            if (overviewPeriod != next) {
                                overviewPeriod = next
                                next.statsPeriodIndex?.let { period = it }
                                limit = 20
                                render()
                                if (next.rollingDays != null) {
                                    if (tab == 2 && deviceHistory == null) {
                                        SyncWorker.refreshDevices(this@DashboardActivity, replace = false)
                                    } else if (tab <= 1 && (history == null || !history!!.hasBreakdownSchema)) {
                                        request(force = false)
                                    }
                                }
                            }
                        }
                    )
                    gap(body, 12)
                }
            }

            val statsRefMillis = store.prefs.getLong("time", 0L).takeIf { it > 0L } ?: System.currentTimeMillis()
            val routeRt = pages.routeRuntime
            val todayDate = LocalDate.now()
            val showStaleBanner = routeRt.isActive &&
                !uiPrefs.isRouteMapBannerSnoozed() &&
                routeRt.catalog.isStale(uiPrefs.routeMapStaleDays, todayDate) &&
                hasAnyRoutedModel(data, history, routeRt.catalog, todayDate)
            val staleDays = if (showStaleBanner) routeRt.catalog.daysSinceVerified(todayDate) else null
            val staleVerifiedText = if (showStaleBanner) routeRt.catalog.verifiedThrough?.toString() else null
            val currentAppVersion = AppUpdateClient.currentAppVersionName(this@DashboardActivity)
            val bannerUpdate = uiPrefs.shouldShowUpdateBanner(currentAppVersion)
            when (tab) {
                0 -> overview(
                    body = body,
                    data = data,
                    history = history,
                    overviewPeriod = overviewPeriod,
                    enabledPeriods = enabledPeriods,
                    enabledTabs = enabledTabs,
                    legacy = store.read().usage,
                    compact = compact,
                    referenceMillis = statsRefMillis,
                    selectedHeatmapDate = selectedHeatmapDate,
                    savedHeatmapScrollX = heatmapScrollX,
                    heroBreakdownExpanded = heroBreakdownExpanded,
                    staleRouteBannerDays = staleDays,
                    staleRouteVerifiedText = staleVerifiedText,
                    onRefreshRouteMap = {
                        ModelRouteClient.refreshAsync(this@DashboardActivity, force = true)
                    },
                    onOpenRouteMapSettings = {
                        openSettings(SettingsActivity.SECTION_ROUTE_MAP)
                    },
                    onDismissRouteBanner = {
                        uiPrefs.snoozeRouteMapBanner()
                        render()
                    },
                    availableUpdateTag = bannerUpdate?.tagName,
                    currentVersionLabel = "v$currentAppVersion",
                    onOpenAppUpdate = {
                        openSettings(SettingsActivity.SECTION_APP_UPDATE)
                    },
                    onIgnoreAppUpdate = {
                        bannerUpdate?.let { uiPrefs.ignoredUpdateTag = it.tagName }
                        render()
                    },
                    onToggleHeroBreakdown = { expanded ->
                        heroBreakdownExpanded = expanded
                    },
                    onHeatmapDateSelected = { date ->
                        selectedHeatmapDate = date
                    },
                    onHeatmapScrollChanged = { x ->
                        heatmapScrollX = x
                    },
                    onJumpRankingsWithPeriod = { targetPeriod ->
                        if (targetPeriod in enabledPeriods) {
                            overviewPeriod = targetPeriod
                            targetPeriod.statsPeriodIndex?.let { period = it }
                        }
                        limit = 20
                        if (tab != 1 && enabledTabs.any { it.index == 1 }) {
                            tab = 1
                            rebuildBottomNav()
                            render()
                            scroll.scrollTo(0, 0)
                            request(force = false)
                        }
                    },
                    onJumpTrendsWithPeriod = { targetPeriod ->
                        if (targetPeriod in availableTrendPeriods) {
                            trendPeriod = targetPeriod
                            selectedTrendDate = null
                            expandedTrendDate = null
                        }
                        if (tab != 4 && enabledTabs.any { it.index == 4 }) {
                            tab = 4
                            rebuildBottomNav()
                            render()
                            scroll.scrollTo(0, 0)
                            request(force = false)
                        }
                    },
                    onJumpTab = { target ->
                        if (tab != target && enabledTabs.any { it.index == target }) {
                            tab = target
                            rebuildBottomNav()
                            render()
                            scroll.scrollTo(0, 0)
                            request(force = false)
                        }
                    }
                )
                1 -> rankings(
                    body = body,
                    data = data,
                    period = resolveRankingPeriodJson(overviewPeriod, data, history),
                    history = history,
                    overviewPeriod = overviewPeriod,
                    dimension = rankDimension,
                    byCost = byCost,
                    limit = limit,
                    compact = compact,
                    onSelectDimension = { next ->
                        if (rankDimension != next) {
                            rankDimension = next
                            limit = 20
                            render()
                        }
                    },
                    onToggleSort = {
                        byCost = !byCost
                        limit = 20
                        render()
                    },
                    onShowMore = {
                        limit += 20
                        render()
                    }
                )
                2 -> devices(
                    body = body,
                    data = data,
                    deviceHistory = deviceHistory,
                    overviewPeriod = overviewPeriod,
                    compact = compact,
                    referenceMillis = statsRefMillis,
                    selectedDeviceId = selectedDeviceId,
                    pickerExpanded = devicePickerExpanded,
                    heroBreakdownExpanded = deviceHeroBreakdownExpanded,
                    selectedHeatmapDate = selectedDeviceHeatmapDate,
                    savedHeatmapScrollX = deviceHeatmapScrollX,
                    rankDimension = deviceRankDimension,
                    rankByCost = deviceRankByCost,
                    rankLimit = deviceRankLimit,
                    onTogglePicker = {
                        devicePickerExpanded = !devicePickerExpanded
                        render()
                    },
                    onSelectDevice = { nextId ->
                        val changed = selectedDeviceId != nextId
                        selectedDeviceId = nextId
                        devicePickerExpanded = false
                        if (changed) {
                            selectedDeviceHeatmapDate = null
                            deviceHeatmapScrollX = null
                            deviceRankLimit = 10
                        }
                        render()
                        if (nextId != null && (deviceHistory == null || !deviceHistory!!.hasRichDeviceSchema)) {
                            SyncWorker.refreshDevices(this@DashboardActivity, replace = false)
                        }
                        if (changed) scroll.scrollTo(0, 0)
                    },
                    onToggleHeroBreakdown = { expanded ->
                        deviceHeroBreakdownExpanded = expanded
                    },
                    onHeatmapDateSelected = { date ->
                        selectedDeviceHeatmapDate = date
                    },
                    onHeatmapScrollChanged = { x ->
                        deviceHeatmapScrollX = x
                    },
                    onSelectRankDimension = { next ->
                        if (deviceRankDimension != next) {
                            deviceRankDimension = next
                            deviceRankLimit = 10
                            render()
                        }
                    },
                    onToggleRankSort = {
                        deviceRankByCost = !deviceRankByCost
                        deviceRankLimit = 10
                        render()
                    },
                    onShowMoreRankings = {
                        deviceRankLimit += 20
                        render()
                    }
                )
                3 -> accounts(body, data, inactiveExpanded) {
                    inactiveExpanded = !inactiveExpanded
                    render()
                }
                4 -> history(
                    body = body,
                    history = history,
                    statsTodayTokens = data?.period("today").count("totalTokens"),
                    trendPeriod = trendPeriod,
                    availableTrendPeriods = availableTrendPeriods,
                    byCost = trendCost,
                    compact = compact,
                    chartStyle = uiPrefs.trendChartStyle,
                    selectedKey = selectedTrendDate,
                    expandedKey = expandedTrendDate,
                    onSelectTrendPeriod = { next ->
                        if (trendPeriod != next) {
                            trendPeriod = next
                            selectedTrendDate = null
                            expandedTrendDate = null
                            render()
                        }
                    },
                    onSelectMetric = { isCost ->
                        if (trendCost != isCost) {
                            trendCost = isCost
                            render()
                        }
                    },
                    onToggleChartStyle = {
                        uiPrefs.trendChartStyle = if (uiPrefs.trendChartStyle == TrendChartStyle.BAR) {
                            TrendChartStyle.LINE
                        } else {
                            TrendChartStyle.BAR
                        }
                        render()
                    },
                    onSelectedKeyChanged = { key ->
                        selectedTrendDate = key
                    },
                    onExpandedKeyChanged = { key ->
                        expandedTrendDate = key
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "initial_tab"
    }
}
