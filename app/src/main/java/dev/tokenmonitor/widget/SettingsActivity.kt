package dev.tokenmonitor.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.security.GeneralSecurityException
import java.util.Locale
import java.util.UUID

private enum class SettingsPage(val key: String, val title: String) {
    HOME("home", "设置"),
    APPEARANCE("appearance", "外观与显示"),
    CUSTOMIZATION("customization", "页面与周期定制"),
    MODEL_ALIASES("model_aliases", "模型别名与厂商"),
    ROUTE_MAP("route_map", "路由模型映射"),
    MODEL_PRICING("model_pricing", "模型价格补算"),
    MODEL_ALIAS_EDITOR("model_alias_editor", "编辑合并组"),
    VENDOR_ASSIGNMENTS("vendor_assignments", "手动厂商归类"),
    VENDOR_PICKER("vendor_picker", "选择所属厂商"),
    WIDGETS("widgets", "桌面小组件"),
    HUB("hub", "Hub 连接与密钥"),
    APP_UPDATE("app_update", "应用更新"),
    APP_UPDATE_PREFS("app_update_prefs", "更新设置");

    companion object {
        fun fromKey(key: String?): SettingsPage = entries.firstOrNull { it.key == key } ?: HOME
    }
}

class SettingsActivity : Activity() {
    private val store by lazy { MonitorStore(this) }
    private val uiPrefs by lazy { UiPrefs(this) }
    private lateinit var ui: UiComponents
    private lateinit var root: LinearLayout
    private lateinit var headerContainer: LinearLayout
    private lateinit var topDivider: View
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var bottomDivider: View
    private lateinit var footerContainer: LinearLayout

    private var currentPage: SettingsPage = SettingsPage.HOME
    private var directSubpage: Boolean = false

    private var hubUrlDraft: String = ""
    private var hubUrlDraftInitialized: Boolean = false
    private var secretDraft: String = ""
    private var cnyRateDraft: String = ""
    private var cnyRateDraftInitialized: Boolean = false
    private var routeMapUrlDraft: String = ""
    private var routeMapUrlDraftInitialized: Boolean = false
    private var routeMapMessage: String? = null
    private var routeMapIsError: Boolean = false
    private var refreshingRouteMap: Boolean = false
    private var expandedRouteCodeKey: String? = null
    private var refreshingPricing: Boolean = false
    private var pricingMessage: String? = null
    private var pricingIsError: Boolean = false
    private var customPriceModelDraft: String = ""
    private var customPriceInputDraft: String = ""
    private var customPriceOutputDraft: String = ""
    private var customPriceCacheReadDraft: String = ""
    private var customPriceCacheWriteDraft: String = ""
    private var customPriceFormError: String? = null

    private var hubUrlInputRef: EditText? = null
    private var secretInputRef: EditText? = null
    private var cnyRateInputRef: EditText? = null
    private var routeMapUrlInputRef: EditText? = null
    private var customPriceModelInputRef: EditText? = null
    private var customPriceInputRef: EditText? = null
    private var customPriceOutputRef: EditText? = null
    private var customPriceCacheReadRef: EditText? = null
    private var customPriceCacheWriteRef: EditText? = null
    private var aliasNameInputRef: EditText? = null
    private var aliasManualInputRef: EditText? = null
    private var aliasSearchInputRef: EditText? = null
    private var vendorSearchInputRef: EditText? = null
    private var vendorManualModelInputRef: EditText? = null
    private var vendorCustomInputRef: EditText? = null
    private var vendorPickerSearchInputRef: EditText? = null

    private var editingGroupId: String? = null
    private var aliasGroupNameDraft: String = ""
    private var aliasGroupSelected: LinkedHashSet<String> = LinkedHashSet()
    private var aliasManualDraft: String = ""
    private var aliasSearchQuery: String = ""
    private var aliasEditorError: String? = null

    private var vendorFilterTab: Int = 0
    private var vendorSearchQuery: String = ""
    private var vendorManualModelDraft: String = ""
    private var vendorPickingModel: String = ""
    private var vendorCustomDraft: String = ""
    private var vendorPickerSearchQuery: String = ""
    private var vendorPickerReturnPage: SettingsPage = SettingsPage.VENDOR_ASSIGNMENTS

    private var hubUrlError: String? = null
    private var secretError: String? = null
    private var cnyRateMessage: String? = null
    private var cnyRateIsError: Boolean = false
    private var refreshingRate: Boolean = false
    private var periodHint: String? = null
    private var widgetPeriodHint: String? = null

    private var checkingUpdate: Boolean = false
    private var updateStatusMessage: String? = null
    private var updateStatusIsError: Boolean = false
    private var updateProxyDraft: String = ""
    private var updateProxyDraftInitialized: Boolean = false
    private var updateProxyMessage: String? = null
    private var updateProxyIsError: Boolean = false
    private var needsInstallPermissionPrompt: Boolean = false
    private var pendingInstallApkPath: String? = null
    private var autoInstallTriggeredPath: String? = null
    private var updateProxyInputRef: EditText? = null
    private var updateProgressBarRef: CapsuleBarView? = null
    private var updateProgressTextRef: TextView? = null
    private var updateObserverScope: CoroutineScope? = null
    private var lastObservedDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle

    private var backCallback: OnBackInvokedCallback? = null

    private fun isEditingInput(): Boolean =
        hubUrlInputRef?.hasFocus() == true ||
            secretInputRef?.hasFocus() == true ||
            cnyRateInputRef?.hasFocus() == true ||
            aliasNameInputRef?.hasFocus() == true ||
            aliasManualInputRef?.hasFocus() == true ||
            aliasSearchInputRef?.hasFocus() == true ||
            vendorSearchInputRef?.hasFocus() == true ||
            vendorManualModelInputRef?.hasFocus() == true ||
            vendorCustomInputRef?.hasFocus() == true ||
            vendorPickerSearchInputRef?.hasFocus() == true ||
            routeMapUrlInputRef?.hasFocus() == true ||
            customPriceModelInputRef?.hasFocus() == true ||
            customPriceInputRef?.hasFocus() == true ||
            customPriceOutputRef?.hasFocus() == true ||
            customPriceCacheReadRef?.hasFocus() == true ||
            customPriceCacheWriteRef?.hasFocus() == true ||
            updateProxyInputRef?.hasFocus() == true

    private val storeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (!isEditingInput()) render()
    }
    private val uiListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (!isEditingInput()) render()
    }

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (intent.action == Intent.ACTION_MAIN) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }
        if (state != null) {
            currentPage = SettingsPage.fromKey(state.getString("currentPage"))
            directSubpage = state.getBoolean("directSubpage", false)
            hubUrlDraft = state.getString("hubUrlDraft", "")
            hubUrlDraftInitialized = state.getBoolean("hubUrlDraftInitialized", false)
            cnyRateDraft = state.getString("cnyRateDraft", "")
            cnyRateDraftInitialized = state.getBoolean("cnyRateDraftInitialized", false)
            routeMapUrlDraft = state.getString("routeMapUrlDraft", "")
            routeMapUrlDraftInitialized = state.getBoolean("routeMapUrlDraftInitialized", false)
            updateProxyDraft = state.getString("updateProxyDraft", "")
            updateProxyDraftInitialized = state.getBoolean("updateProxyDraftInitialized", false)
            pendingInstallApkPath = state.getString("pendingInstallApkPath")
        } else {
            val requested = intent.getStringExtra(EXTRA_INITIAL_SECTION)
            val parsed = SettingsPage.fromKey(requested)
            if (requested != null && parsed != SettingsPage.HOME) {
                currentPage = parsed
                directSubpage = true
            }
        }
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )

        ui = UiComponents(this, uiPrefs.palette)
        root = ui.column()
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        headerContainer = ui.column()
        topDivider = View(this)
        scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        content = ui.column()
        scroll.addView(content)
        bottomDivider = View(this)
        footerContainer = ui.column()

        root.addView(headerContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(topDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)))
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bottomDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)))
        root.addView(footerContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { handleBackNavigation() }
            backCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        }
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        if (!hubUrlDraftInitialized) {
            hubUrlDraft = store.hubUrl.orEmpty()
            hubUrlDraftInitialized = true
        }
        if (!cnyRateDraftInitialized) {
            cnyRateDraft = uiPrefs.manualCnyRate?.let { formatRateInput(it) }.orEmpty()
            cnyRateDraftInitialized = true
        }
        store.prefs.registerOnSharedPreferenceChangeListener(storeListener)
        uiPrefs.prefs.registerOnSharedPreferenceChangeListener(uiListener)
        if (uiPrefs.currencyMode == CurrencyMode.CNY && uiPrefs.manualCnyRate == null) {
            ExchangeRateClient.refreshAsync(this)
        }
        lastObservedDownloadState = AppUpdateClient.downloadState.value
        updateObserverScope?.cancel()
        updateObserverScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope ->
            scope.launch {
                AppUpdateClient.downloadState.collect { next ->
                    val prev = lastObservedDownloadState
                    lastObservedDownloadState = next
                    if (currentPage != SettingsPage.APP_UPDATE) return@collect
                    if (prev is AppUpdateDownloadState.Downloading &&
                        next is AppUpdateDownloadState.Downloading &&
                        prev.versionTag == next.versionTag &&
                        updateProgressBarRef != null &&
                        updateProgressTextRef != null
                    ) {
                        updateProgressBarRef?.setRatio(next.progress ?: 0f)
                        updateProgressTextRef?.text = formatDownloadProgressText(next)
                        return@collect
                    }
                    if (!isEditingInput()) render()
                    if (prev is AppUpdateDownloadState.Verifying &&
                        next is AppUpdateDownloadState.ReadyToInstall &&
                        autoInstallTriggeredPath != next.apkPath
                    ) {
                        autoInstallTriggeredPath = next.apkPath
                        attemptInstall(next.apkPath)
                    }
                }
            }
        }
        val resumeApk = pendingInstallApkPath
        if (resumeApk != null && packageManager.canRequestPackageInstalls()) {
            pendingInstallApkPath = null
            needsInstallPermissionPrompt = false
            attemptInstall(resumeApk)
        }
        render()
    }

    override fun onStop() {
        updateObserverScope?.cancel()
        updateObserverScope = null
        captureDrafts()
        store.prefs.unregisterOnSharedPreferenceChangeListener(storeListener)
        uiPrefs.prefs.unregisterOnSharedPreferenceChangeListener(uiListener)
        super.onStop()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        captureDrafts()
        out.putString("currentPage", currentPage.key)
        out.putBoolean("directSubpage", directSubpage)
        out.putString("hubUrlDraft", hubUrlDraft)
        out.putBoolean("hubUrlDraftInitialized", hubUrlDraftInitialized)
        out.putString("cnyRateDraft", cnyRateDraft)
        out.putBoolean("cnyRateDraftInitialized", cnyRateDraftInitialized)
        out.putString("routeMapUrlDraft", routeMapUrlDraft)
        out.putBoolean("routeMapUrlDraftInitialized", routeMapUrlDraftInitialized)
        out.putString("updateProxyDraft", updateProxyDraft)
        out.putBoolean("updateProxyDraftInitialized", updateProxyDraftInitialized)
        out.putString("pendingInstallApkPath", pendingInstallApkPath)
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    private fun handleBackNavigation() {
        when (currentPage) {
            SettingsPage.VENDOR_PICKER -> {
                navigateTo(vendorPickerReturnPage)
                return
            }
            SettingsPage.VENDOR_ASSIGNMENTS, SettingsPage.MODEL_ALIAS_EDITOR -> {
                navigateTo(SettingsPage.MODEL_ALIASES)
                return
            }
            SettingsPage.ROUTE_MAP, SettingsPage.MODEL_PRICING -> {
                if (!directSubpage) {
                    navigateTo(SettingsPage.MODEL_ALIASES)
                    return
                }
            }
            SettingsPage.APP_UPDATE_PREFS -> {
                navigateTo(SettingsPage.APP_UPDATE)
                return
            }
            else -> Unit
        }
        if (currentPage != SettingsPage.HOME && !directSubpage) {
            navigateTo(SettingsPage.HOME)
            return
        }
        exitSettings()
    }

    private fun openVendorAssignments(defaultToUnrecognized: Boolean = true) {
        val cfg = uiPrefs.modelAliasConfig
        val known = collectKnownCanonicalModels(store.readDashboard(), readCachedHistory(), cfg, uiPrefs.routeRuntime)
        val hasUnrecognized = known.any {
            cfg.resolveVendor(it).id == BrandCatalog.OTHER_VENDOR_ID
        }
        vendorFilterTab = if (defaultToUnrecognized && hasUnrecognized) 0 else 2
        vendorSearchQuery = ""
        vendorManualModelDraft = ""
        navigateTo(SettingsPage.VENDOR_ASSIGNMENTS)
    }

    private fun openVendorPicker(modelName: String, returnPage: SettingsPage) {
        vendorPickingModel = modelName.trim()
        vendorPickerReturnPage = returnPage
        val existingOverride = uiPrefs.modelAliasConfig.findVendorOverride(vendorPickingModel)
        val existingInfo = existingOverride?.let { BrandCatalog.vendorInfo(it) }
        vendorCustomDraft = if (existingInfo != null && !existingInfo.isBuiltIn) existingInfo.displayName else ""
        vendorPickerSearchQuery = ""
        navigateTo(SettingsPage.VENDOR_PICKER)
    }

    private fun openAliasGroupEditor(group: ModelMergeGroup?) {
        editingGroupId = group?.id
        aliasGroupNameDraft = group?.displayName.orEmpty()
        aliasGroupSelected = LinkedHashSet(group?.aliases.orEmpty())
        aliasManualDraft = ""
        aliasSearchQuery = ""
        aliasEditorError = null
        navigateTo(SettingsPage.MODEL_ALIAS_EDITOR)
    }

    private fun readCachedHistory(): History? =
        store.prefs.getString("history", null)?.let { runCatching { History.parse(it) }.getOrNull() }

    private fun navigateTo(page: SettingsPage) {
        captureDrafts()
        currentPage = page
        directSubpage = false
        periodHint = null
        widgetPeriodHint = null
        cnyRateMessage = null
        render(resetScroll = true)
    }

    private fun exitSettings() {
        if (intent.getBooleanExtra("fromDashboard", false)) {
            finish()
        } else {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
        }
    }

    private fun captureDrafts() {
        hubUrlInputRef?.let { hubUrlDraft = it.text?.toString().orEmpty() }
        secretInputRef?.let { secretDraft = it.text?.toString().orEmpty() }
        cnyRateInputRef?.let { cnyRateDraft = it.text?.toString().orEmpty() }
        routeMapUrlInputRef?.let { routeMapUrlDraft = it.text?.toString().orEmpty() }
        customPriceModelInputRef?.let { customPriceModelDraft = it.text?.toString().orEmpty() }
        customPriceInputRef?.let { customPriceInputDraft = it.text?.toString().orEmpty() }
        customPriceOutputRef?.let { customPriceOutputDraft = it.text?.toString().orEmpty() }
        customPriceCacheReadRef?.let { customPriceCacheReadDraft = it.text?.toString().orEmpty() }
        customPriceCacheWriteRef?.let { customPriceCacheWriteDraft = it.text?.toString().orEmpty() }
        aliasNameInputRef?.let { aliasGroupNameDraft = it.text?.toString().orEmpty() }
        aliasManualInputRef?.let { aliasManualDraft = it.text?.toString().orEmpty() }
        aliasSearchInputRef?.let { aliasSearchQuery = it.text?.toString().orEmpty() }
        vendorSearchInputRef?.let { vendorSearchQuery = it.text?.toString().orEmpty() }
        vendorManualModelInputRef?.let { vendorManualModelDraft = it.text?.toString().orEmpty() }
        vendorCustomInputRef?.let { vendorCustomDraft = it.text?.toString().orEmpty() }
        vendorPickerSearchInputRef?.let { vendorPickerSearchQuery = it.text?.toString().orEmpty() }
        updateProxyInputRef?.let { updateProxyDraft = it.text?.toString().orEmpty() }
    }

    private fun formatRateInput(rate: Double): String =
        String.format(Locale.US, "%.4f", rate).trimEnd('0').trimEnd('.')

    private fun shortHubHost(url: String?): String? = url?.let { raw ->
        runCatching { URI(raw).host?.takeIf { it.isNotBlank() } }.getOrNull() ?: raw
    }

    private fun render(resetScroll: Boolean = false) {
        val savedScrollY = if (!resetScroll && ::scroll.isInitialized) scroll.scrollY else 0
        captureDrafts()
        val p = uiPrefs.palette
        ui.palette = p
        AppThemes.applySystemBars(window, p)
        root.setBackgroundColor(p.canvas)
        headerContainer.removeAllViews()
        headerContainer.setBackgroundColor(p.canvas)
        topDivider.setBackgroundColor(p.border)
        content.removeAllViews()
        bottomDivider.setBackgroundColor(p.border)
        bottomDivider.visibility = View.GONE
        footerContainer.removeAllViews()
        footerContainer.setPadding(0, 0, 0, 0)
        footerContainer.setBackgroundColor(p.surface)
        footerContainer.visibility = View.GONE
        hubUrlInputRef = null
        secretInputRef = null
        cnyRateInputRef = null
        routeMapUrlInputRef = null
        customPriceModelInputRef = null
        customPriceInputRef = null
        customPriceOutputRef = null
        customPriceCacheReadRef = null
        customPriceCacheWriteRef = null
        aliasNameInputRef = null
        aliasManualInputRef = null
        aliasSearchInputRef = null
        vendorSearchInputRef = null
        vendorManualModelInputRef = null
        vendorCustomInputRef = null
        vendorPickerSearchInputRef = null
        updateProxyInputRef = null
        updateProgressBarRef = null
        updateProgressTextRef = null

        val versionLabel = "v" + AppUpdateClient.currentAppVersionName(this)

        val pageTitle = if (currentPage == SettingsPage.MODEL_ALIAS_EDITOR) {
            if (editingGroupId == null) "新建合并组" else "编辑合并组"
        } else {
            currentPage.title
        }

        with(ui) {
            // Sticky top bar
            val header = row().apply { pad(this, 16, 12) }
            header.addView(iconButton(UiIcon.BACK, "返回") { handleBackNavigation() })
            hGap(header, 12)
            header.addView(label(pageTitle, 20f, p.textPrimary, bold = true, singleLine = true), stretch())
            if (currentPage == SettingsPage.HOME) {
                header.addView(statusBadge(versionLabel, p.textSecondary, p.surfaceSubtle))
            }
            headerContainer.addView(header)

            val body = column().apply { pad(this, 16, 14) }
            content.addView(body)

            when (currentPage) {
                SettingsPage.HOME -> renderHome(body, p)
                SettingsPage.APPEARANCE -> renderAppearance(body, p)
                SettingsPage.CUSTOMIZATION -> renderCustomization(body, p)
                SettingsPage.MODEL_ALIASES -> renderModelAliases(body, p)
                SettingsPage.ROUTE_MAP -> renderRouteMap(body, p)
                SettingsPage.MODEL_PRICING -> renderModelPricing(body, p)
                SettingsPage.MODEL_ALIAS_EDITOR -> renderModelAliasEditor(body, header, p)
                SettingsPage.VENDOR_ASSIGNMENTS -> renderVendorAssignments(body, p)
                SettingsPage.VENDOR_PICKER -> renderVendorPicker(body, p)
                SettingsPage.WIDGETS -> renderWidgets(body, p)
                SettingsPage.HUB -> renderHub(body, p)
                SettingsPage.APP_UPDATE -> renderAppUpdate(body, p)
                SettingsPage.APP_UPDATE_PREFS -> renderAppUpdatePrefs(body, p)
            }
        }
        if (::scroll.isInitialized) {
            scroll.post { scroll.scrollTo(0, savedScrollY) }
        }
    }

    private fun UiComponents.renderHome(body: LinearLayout, p: ThemePalette) {
        val configured = store.isConfigured
        val widgetData = store.read()

        if (!configured) {
            val banner = card(body, hPadDp = 15, vPadDp = 13) { navigateTo(SettingsPage.HUB) }
            val bRow = row()
            bRow.addView(statusBadge("未连接", p.warnColor, p.warnBg, p.warnColor))
            hGap(bRow, 10)
            bRow.addView(label("点击配置 Hub 地址与密钥以同步数据", 13f, p.textPrimary, bold = true, singleLine = true), stretch())
            bRow.addView(
                ImageView(this@SettingsActivity).apply {
                    setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.textSecondary, 1.9f))
                },
                LinearLayout.LayoutParams(dp(15), dp(15))
            )
            banner.addView(bRow)
        }

        val currencySummary = if (uiPrefs.currencyMode == CurrencyMode.CNY) {
            "CNY (¥${formatRateInput(uiPrefs.currencyConfig.effectiveRate)})"
        } else {
            "USD ($)"
        }
        val appearanceSummary = listOf(
            uiPrefs.themeId.displayName,
            if (uiPrefs.compactNumbers) "简写" else "精确",
            currencySummary,
            uiPrefs.trendChartStyle.displayName
        ).joinToString(" · ")

        addCategoryRow(
            parent = body,
            icon = UiIcon.PALETTE,
            title = SettingsPage.APPEARANCE.title,
            subtitle = appearanceSummary,
            p = p
        ) { navigateTo(SettingsPage.APPEARANCE) }

        val customSummary = "${uiPrefs.enabledPeriods.size} 个显示周期 · ${uiPrefs.enabledTabs.size} 个底部页面"
        addCategoryRow(
            parent = body,
            icon = UiIcon.SLIDERS,
            title = SettingsPage.CUSTOMIZATION.title,
            subtitle = customSummary,
            p = p
        ) { navigateTo(SettingsPage.CUSTOMIZATION) }

        val aliasCfg = uiPrefs.modelAliasConfig
        val aliasSummary = buildList {
            if (uiPrefs.routeMapEnabled) add("路由表已开")
            if (uiPrefs.pricingFallbackEnabled) add("价格补算已开")
            if (aliasCfg.enabledAutoRuleCount > 0) add("${aliasCfg.enabledAutoRuleCount} 项自动规则")
            if (aliasCfg.groups.isNotEmpty()) add("${aliasCfg.groups.size} 个合并组")
            if (aliasCfg.vendorOverrides.isNotEmpty()) add("${aliasCfg.vendorOverrides.size} 条厂商归类")
        }.joinToString(" · ").ifEmpty { "已关闭" }
        addCategoryRow(
            parent = body,
            icon = UiIcon.MERGE,
            title = SettingsPage.MODEL_ALIASES.title,
            subtitle = aliasSummary,
            p = p
        ) { navigateTo(SettingsPage.MODEL_ALIASES) }

        val widgetSummary = listOfNotNull(
            uiPrefs.widgetTheme.displayName,
            if (uiPrefs.widgetTranslucent) "半透明" else "实底",
            if (uiPrefs.widgetAlignSingleRow) "对齐图标" else null,
            uiPrefs.widgetPeriods.joinToString("/") { it.label }
        ).joinToString(" · ")
        addCategoryRow(
            parent = body,
            icon = UiIcon.WIDGET,
            title = SettingsPage.WIDGETS.title,
            subtitle = widgetSummary,
            p = p
        ) { navigateTo(SettingsPage.WIDGETS) }

        val hubSubtitle = if (configured) {
            listOfNotNull(
                shortHubHost(store.hubUrl),
                widgetData.timestamp.takeIf { it.isNotEmpty() }?.let { "更新于 $it" }
            ).joinToString(" · ").ifEmpty { "已配置连接" }
        } else {
            "尚未配置 Hub 地址与密钥"
        }
        addCategoryRow(
            parent = body,
            icon = UiIcon.LINK,
            title = SettingsPage.HUB.title,
            subtitle = hubSubtitle,
            p = p,
            badge = if (configured) Triple("已配置", p.okColor, p.okBg) else Triple("未配置", p.warnColor, p.warnBg)
        ) { navigateTo(SettingsPage.HUB) }

        val currentVer = AppUpdateClient.currentAppVersionName(this@SettingsActivity)
        val availUpdate = uiPrefs.availableUpdate(currentVer)
        val lastCheckTime = uiPrefs.updateLastCheckTime
        val updateSubtitle = when {
            availUpdate != null -> "发现新版本 ${availUpdate.tagName}（当前 v$currentVer）"
            lastCheckTime > 0L -> "当前 v$currentVer · 检查于 ${formatTimeLabel(lastCheckTime)}"
            else -> "当前 v$currentVer · 检查 GitHub Releases 新版本"
        }
        addCategoryRow(
            parent = body,
            icon = UiIcon.UPDATE,
            title = SettingsPage.APP_UPDATE.title,
            subtitle = updateSubtitle,
            p = p,
            badge = if (availUpdate != null) Triple("有新版本", p.accent, p.accentSoft) else null
        ) { navigateTo(SettingsPage.APP_UPDATE) }

        gap(body, 6)
        body.addView(
            label("Hub 密钥经 Android Keystore 加密仅保存在本机，个性化偏好切换后实时生效。", 11.5f, p.textSecondary).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(8), 0, dp(8), dp(8))
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun UiComponents.addCategoryRow(
        parent: LinearLayout,
        icon: UiIcon,
        title: String,
        subtitle: String,
        p: ThemePalette,
        badge: Triple<String, Int, Int>? = null,
        onClick: () -> Unit
    ) {
        val box = card(parent, hPadDp = 14, vPadDp = 14, onClick = onClick)
        val line = row()
        val iconBox = FrameLayout(this@SettingsActivity).apply {
            background = shape(p.accentSoft, 11)
            addView(
                ImageView(this@SettingsActivity).apply {
                    setImageDrawable(VectorIconDrawable(icon, p.accent, 1.9f))
                },
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            )
        }
        line.addView(iconBox, LinearLayout.LayoutParams(dp(40), dp(40)))
        hGap(line, 12)

        val textCol = column()
        val titleLine = row()
        titleLine.addView(label(title, 15.5f, p.textPrimary, bold = true, singleLine = true), stretch())
        if (badge != null) {
            hGap(titleLine, 6)
            titleLine.addView(statusBadge(badge.first, badge.second, badge.third, badge.second))
        }
        textCol.addView(titleLine)
        gap(textCol, 4)
        textCol.addView(label(subtitle, 12.5f, p.textSecondary, singleLine = true, tabular = true))
        line.addView(textCol, stretch(1f))

        hGap(line, 8)
        line.addView(
            ImageView(this@SettingsActivity).apply {
                setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.textSecondary, 1.9f))
            },
            LinearLayout.LayoutParams(dp(16), dp(16))
        )
        box.addView(line)
    }

    private fun UiComponents.renderAppearance(body: LinearLayout, p: ThemePalette) {
        val selectedTheme = uiPrefs.themeId
        val compact = uiPrefs.compactNumbers
        val currencyMode = uiPrefs.currencyMode

        // 1. App Theme (8 palettes in clean 2-column grid)
        val themeCard = card(body)
        themeCard.addView(label("App 外观主题", 15f, p.textPrimary, bold = true))
        gap(themeCard, 4)
        themeCard.addView(label("提供 ${ThemeId.entries.size} 套配色（5 浅 · 3 深），切换后立即生效", 12.5f, p.textSecondary))
        gap(themeCard, 12)
        ThemeId.entries.chunked(2).forEachIndexed { rowIdx, pair ->
            if (rowIdx > 0) gap(themeCard, 8)
            val gridRow = row()
            pair.forEachIndexed { colIdx, themeId ->
                if (colIdx > 0) hGap(gridRow, 8)
                val targetPalette = AppThemes.of(themeId)
                val active = themeId == selectedTheme
                val tile = row().apply {
                    gravity = Gravity.CENTER_VERTICAL
                    pad(this, 10, 0)
                    background = rippleShape(
                        fill = if (active) p.accentSoft else p.surfaceSubtle,
                        radiusDp = 12,
                        strokeColor = if (active) p.accent else p.border,
                        strokeDp = if (active) 2 else 1
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (uiPrefs.themeId != themeId) {
                            uiPrefs.themeId = themeId
                            if (uiPrefs.widgetTheme == WidgetThemeMode.FOLLOW_APP) {
                                WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                            }
                            render()
                        }
                    }
                }
                tile.addView(
                    ThemeDotView(this@SettingsActivity, targetPalette.swatchPrimary, targetPalette.swatchSecondary, p.border),
                    LinearLayout.LayoutParams(dp(22), dp(22))
                )
                hGap(tile, 8)
                tile.addView(
                    autoSizeLabel(
                        value = themeId.displayName,
                        minSp = 10,
                        maxSp = 12,
                        color = if (active) p.accent else p.textPrimary,
                        bold = active,
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    ),
                    stretch(1f)
                )
                hGap(tile, 4)
                val toneTag = label(
                    if (targetPalette.isDark) "深" else "浅",
                    10f,
                    if (active) p.accent else p.textSecondary,
                    bold = active,
                    singleLine = true
                ).apply {
                    background = shape(if (active) p.surface else p.canvas, 6)
                    pad(this, 5, 2)
                }
                tile.addView(toneTag)
                gridRow.addView(tile, stretchFixed(46, 1f))
            }
            if (pair.size == 1) {
                hGap(gridRow, 8)
                gridRow.addView(View(this@SettingsActivity), stretchFixed(46, 1f))
            }
            themeCard.addView(gridRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        // 2. Number Format
        val formatCard = card(body)
        formatCard.addView(label("数字显示格式", 15f, p.textPrimary, bold = true))
        gap(formatCard, 4)
        formatCard.addView(label("控制 Token 大数字的展示精度", 12.5f, p.textSecondary))
        gap(formatCard, 12)
        formatCard.addView(
            segmentedBar(
                labels = listOf("精确 · 26,403,080", "简写 · 26.4M"),
                selectedIndex = if (compact) 1 else 0,
                heightDp = 40,
                minSp = 9,
                maxSp = 12
            ) { idx ->
                val next = idx == 1
                if (uiPrefs.compactNumbers != next) {
                    uiPrefs.compactNumbers = next
                    WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                    render()
                }
            }
        )

        // 3. Currency & Exchange Rate
        val currencyCard = card(body)
        currencyCard.addView(label("费用货币", 15f, p.textPrimary, bold = true))
        gap(currencyCard, 4)
        currencyCard.addView(label("全应用与桌面小组件的估算费用统一切换", 12.5f, p.textSecondary))
        gap(currencyCard, 12)
        currencyCard.addView(
            segmentedBar(
                labels = listOf(CurrencyMode.USD.displayName, CurrencyMode.CNY.displayName),
                selectedIndex = if (currencyMode == CurrencyMode.CNY) 1 else 0,
                heightDp = 40,
                minSp = 9,
                maxSp = 12
            ) { idx ->
                val next = if (idx == 1) CurrencyMode.CNY else CurrencyMode.USD
                if (uiPrefs.currencyMode != next) {
                    uiPrefs.currencyMode = next
                    cnyRateMessage = null
                    WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                    if (next == CurrencyMode.CNY && uiPrefs.manualCnyRate == null) {
                        refreshingRate = true
                        ExchangeRateClient.refreshAsync(this@SettingsActivity, force = false) { rate ->
                            runOnUiThread {
                                refreshingRate = false
                                if (!isFinishing) {
                                    if (rate == null && uiPrefs.cachedCnyRate == null) {
                                        cnyRateMessage = "暂未获取到实时汇率，已使用内置兜底汇率 $DEFAULT_CNY_RATE"
                                        cnyRateIsError = false
                                    }
                                    render()
                                }
                            }
                        }
                    }
                    render()
                }
            }
        )

        if (currencyMode == CurrencyMode.CNY) {
            gap(currencyCard, 12)
            val rateBox = column().apply {
                background = shape(p.surfaceSubtle, 11, p.border, 1)
                pad(this, 12, 11)
            }
            val manual = uiPrefs.manualCnyRate
            val cached = uiPrefs.cachedCnyRate
            val cachedTime = uiPrefs.cachedCnyRateTime
            val effective = uiPrefs.currencyConfig.effectiveRate
            val rateDesc = when {
                manual != null -> "手动汇率：1 USD = ${formatRateInput(manual)} CNY"
                cached != null && cachedTime > 0L -> "实时汇率：1 USD = ${formatRateInput(cached)} CNY · ${formatTimeLabel(cachedTime)}"
                cached != null -> "实时汇率：1 USD = ${formatRateInput(cached)} CNY"
                else -> "默认兜底：1 USD = ${formatRateInput(effective)} CNY"
            }
            val rateHead = row()
            rateHead.addView(label(rateDesc, 12f, p.textPrimary, bold = true, singleLine = true, tabular = true), stretch())
            hGap(rateHead, 6)
            val refreshRatePill = label(
                if (refreshingRate) "更新中…" else "更新汇率",
                11.5f,
                p.accent,
                bold = true,
                singleLine = true
            ).apply {
                background = rippleShape(p.accentSoft, 8)
                pad(this, 9, 5)
                isClickable = !refreshingRate
                isFocusable = !refreshingRate
                setOnClickListener {
                    refreshingRate = true
                    cnyRateMessage = null
                    render()
                    ExchangeRateClient.refreshAsync(this@SettingsActivity, force = true) { rate ->
                        runOnUiThread {
                            refreshingRate = false
                            if (!isFinishing) {
                                if (rate != null) {
                                    cnyRateMessage = "已更新实时汇率：1 USD = ${formatRateInput(rate)} CNY"
                                    cnyRateIsError = false
                                } else {
                                    cnyRateMessage = "汇率拉取失败，当前沿用 ${formatRateInput(uiPrefs.currencyConfig.effectiveRate)}"
                                    cnyRateIsError = true
                                }
                                render()
                            }
                        }
                    }
                }
            }
            rateHead.addView(refreshRatePill)
            rateBox.addView(rateHead)

            gap(rateBox, 10)
            val manualRow = row()
            val rateInput = EditText(this@SettingsActivity).apply {
                setText(cnyRateDraft)
                setSelection(text.length)
                hint = "手动汇率（留空即用自动汇率）"
                setTextColor(p.textPrimary)
                setHintTextColor(p.textSecondary)
                textSize = 13f
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                imeOptions = EditorInfo.IME_ACTION_DONE
                background = shape(p.surface, 9, p.border, 1)
                pad(this, 10, 8)
                minHeight = dp(40)
            }
            cnyRateInputRef = rateInput
            rateInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    cnyRateDraft = s?.toString().orEmpty()
                }
            })
            manualRow.addView(rateInput, stretch(1f))
            hGap(manualRow, 8)
            val applyRateBtn = label("应用", 12.5f, p.accent, bold = true, singleLine = true).apply {
                gravity = Gravity.CENTER
                background = rippleShape(p.surface, 9, p.accent, 1)
                pad(this, 14, 0)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val raw = rateInput.text?.toString()?.trim().orEmpty()
                    rateInput.clearFocus()
                    if (raw.isEmpty()) {
                        uiPrefs.manualCnyRate = null
                        cnyRateDraft = ""
                        cnyRateMessage = "已恢复自动实时汇率"
                        cnyRateIsError = false
                        WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                        ExchangeRateClient.refreshAsync(this@SettingsActivity, force = false)
                        render()
                    } else {
                        val parsed = parseValidCnyRate(raw)
                        if (parsed == null) {
                            cnyRateMessage = "请输入 1.0 ~ 50.0 之间的有效汇率"
                            cnyRateIsError = true
                            render()
                        } else {
                            uiPrefs.manualCnyRate = parsed
                            cnyRateDraft = formatRateInput(parsed)
                            cnyRateMessage = "已启用手动汇率：1 USD = $cnyRateDraft CNY"
                            cnyRateIsError = false
                            WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                            render()
                        }
                    }
                }
            }
            manualRow.addView(applyRateBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))
            rateBox.addView(manualRow)

            cnyRateMessage?.let { msg ->
                gap(rateBox, 6)
                rateBox.addView(label(msg, 11.5f, if (cnyRateIsError) p.errorColor else p.textSecondary))
            }
            currencyCard.addView(rateBox)
        }

        // 4. Trend Chart Style
        val chartCard = card(body)
        chartCard.addView(label("趋势图样式", 15f, p.textPrimary, bold = true))
        gap(chartCard, 4)
        chartCard.addView(label("历史趋势页默认图表形态，趋势页内也可快捷切换", 12.5f, p.textSecondary))
        gap(chartCard, 12)
        val chartStyle = uiPrefs.trendChartStyle
        chartCard.addView(
            segmentedBar(
                labels = TrendChartStyle.entries.map { it.displayName },
                selectedIndex = if (chartStyle == TrendChartStyle.LINE) 1 else 0,
                heightDp = 40,
                minSp = 10,
                maxSp = 12
            ) { idx ->
                val next = if (idx == 1) TrendChartStyle.LINE else TrendChartStyle.BAR
                if (uiPrefs.trendChartStyle != next) {
                    uiPrefs.trendChartStyle = next
                    render()
                }
            }
        )
    }

    private fun UiComponents.renderCustomization(body: LinearLayout, p: ThemePalette) {
        // 1. Enabled Periods
        val periodCard = card(body)
        val enabledPeriods = uiPrefs.enabledPeriods
        val periodHead = row()
        periodHead.addView(label("显示时间周期", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        periodHead.addView(label("已选 ${enabledPeriods.size}/5", 12.5f, p.accent, bold = true, singleLine = true, tabular = true))
        periodCard.addView(periodHead)
        gap(periodCard, 4)
        periodCard.addView(
            label(
                periodHint ?: "统一控制总览、排行、设备与趋势页的展示周期（仅剩 1 项时隐藏分段栏）",
                12.5f,
                if (periodHint != null) p.warnColor else p.textSecondary
            )
        )
        gap(periodCard, 12)
        addChipGrid(
            parent = periodCard,
            items = OverviewPeriod.entries,
            columns = 3,
            labelOf = { it.label },
            isSelected = { it in enabledPeriods },
            isLocked = { false },
            onToggle = { target ->
                if (target in enabledPeriods) {
                    if (enabledPeriods.size <= 1) {
                        periodHint = "至少保留 1 个显示周期"
                        render()
                    } else {
                        periodHint = null
                        uiPrefs.enabledPeriods = enabledPeriods - target
                        render()
                    }
                } else {
                    periodHint = null
                    uiPrefs.enabledPeriods = enabledPeriods + target
                    render()
                }
            }
        )

        // 2. Enabled Bottom Tabs
        val tabCard = card(body)
        val enabledTabs = uiPrefs.enabledTabs
        val tabHead = row()
        tabHead.addView(label("底部导航页面", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        tabHead.addView(label("已启 ${enabledTabs.size}/5", 12.5f, p.accent, bold = true, singleLine = true, tabular = true))
        tabCard.addView(tabHead)
        gap(tabCard, 4)
        tabCard.addView(label("总览固定保留，其余页面可按需隐藏；仅剩总览时自动隐藏底栏", 12.5f, p.textSecondary))
        gap(tabCard, 12)
        addChipGrid(
            parent = tabCard,
            items = AppTab.entries,
            columns = 3,
            labelOf = { if (it.required) "${it.label} · 必选" else it.label },
            isSelected = { it in enabledTabs },
            isLocked = { it.required },
            onToggle = { target ->
                if (target.required) return@addChipGrid
                uiPrefs.enabledTabs = if (target in enabledTabs) {
                    enabledTabs - target
                } else {
                    enabledTabs + target
                }
                render()
            }
        )
    }

    private fun UiComponents.renderModelAliases(body: LinearLayout, p: ThemePalette) {
        val cfg = uiPrefs.modelAliasConfig
        val routeCatalog = uiPrefs.effectiveRouteCatalog()

        // 0. Routed Model Time-Range Map Entry Card
        val routeEntryCard = card(body, onClick = { navigateTo(SettingsPage.ROUTE_MAP) })
        val rHead = row()
        rHead.addView(label("路由模型时间表", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val rBadgeText = if (uiPrefs.routeMapEnabled) "已启用" else "已关闭"
        val rBadgeFg = if (uiPrefs.routeMapEnabled) p.okColor else p.textSecondary
        val rBadgeBg = if (uiPrefs.routeMapEnabled) p.okBg else p.surfaceSubtle
        rHead.addView(statusBadge(rBadgeText, rBadgeFg, rBadgeBg))
        hGap(rHead, 6)
        rHead.addView(
            ImageView(this@SettingsActivity).apply {
                setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.textSecondary, 1.9f))
            },
            LinearLayout.LayoutParams(dp(15), dp(15))
        )
        routeEntryCard.addView(rHead)
        gap(routeEntryCard, 5)
        val verifiedPart = routeCatalog.verifiedThrough?.let { "核对至 $it" } ?: "未标注日期"
        val strictPart = if (uiPrefs.routeMapStrictMode) " · 严格模式" else ""
        routeEntryCard.addView(
            label(
                "按日期将 Qoder 等工具的内部代号（如 mmodel_latest）折算为实际模型 · ${routeCatalog.totalCodeCount} 个代号 · $verifiedPart$strictPart",
                12f,
                p.textSecondary
            )
        )

        // 0b. Model Pricing Fallback Entry Card
        val pricingCat = uiPrefs.effectivePricingCatalog()
        val customPriceCount = uiPrefs.customModelPrices.size
        val pricingEntryCard = card(body, onClick = { navigateTo(SettingsPage.MODEL_PRICING) })
        val pHead = row()
        pHead.addView(label("模型价格补算", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val pBadgeText = if (uiPrefs.pricingFallbackEnabled) "已启用" else "已关闭"
        pHead.addView(
            statusBadge(
                pBadgeText,
                if (uiPrefs.pricingFallbackEnabled) p.okColor else p.textSecondary,
                if (uiPrefs.pricingFallbackEnabled) p.okBg else p.surfaceSubtle
            )
        )
        hGap(pHead, 6)
        pHead.addView(
            ImageView(this@SettingsActivity).apply {
                setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.textSecondary, 1.9f))
            },
            LinearLayout.LayoutParams(dp(15), dp(15))
        )
        pricingEntryCard.addView(pHead)
        gap(pricingEntryCard, 5)
        val customPart = if (customPriceCount > 0) " · $customPriceCount 条自定义" else ""
        val syncSource = if (uiPrefs.isUsingSyncedPricingCatalog()) "models.dev" else "内置快照"
        pricingEntryCard.addView(
            label(
                "同步 models.dev 价格表，为 Hub 未计价模型兜底估算并计入总费用 · $syncSource（${pricingCat.size} 个模型）$customPart",
                12f,
                p.textSecondary
            )
        )

        // 1. Automatic Normalization Rules Card
        val autoCard = card(body)
        autoCard.addView(label("自动基础合并", 15f, p.textPrimary, bold = true))
        gap(autoCard, 4)
        autoCard.addView(label("仅在展示汇总时生效，不修改 Hub 原始缓存，关闭即可立即还原", 12f, p.textSecondary))
        gap(autoCard, 12)

        addRuleToggleRow(
            parent = autoCard,
            title = "剥离供应商路径前缀",
            example = "去除任意斜杠前的渠道/供应商名（provider/model → model）",
            checked = cfg.stripProviderPrefix,
            p = p
        ) { next ->
            uiPrefs.modelAliasConfig = cfg.copy(stripProviderPrefix = next)
            render()
        }
        gap(autoCard, 10)
        divider(autoCard)
        gap(autoCard, 10)

        addRuleToggleRow(
            parent = autoCard,
            title = "剥离日期、预览与渠道标签",
            example = "去除末尾日期（-1017 / -20250514）、-preview / -trial / -free / -api 与 :free 等标签",
            checked = cfg.stripDateSuffix,
            p = p
        ) { next ->
            uiPrefs.modelAliasConfig = cfg.copy(stripDateSuffix = next)
            render()
        }
        gap(autoCard, 10)
        divider(autoCard)
        gap(autoCard, 10)

        addRuleToggleRow(
            parent = autoCard,
            title = "合并同模型构建、档位与参数变体",
            example = "去除 -tiered / -high / -xhigh / -fast / -thinking / -1m 等运行参数，并按基模收拢未知后缀（保留 pro / flash / lite / mini）",
            checked = cfg.stripVariantSuffix,
            p = p
        ) { next ->
            uiPrefs.modelAliasConfig = cfg.copy(stripVariantSuffix = next)
            render()
        }
        gap(autoCard, 10)
        divider(autoCard)
        gap(autoCard, 10)

        addRuleToggleRow(
            parent = autoCard,
            title = "忽略大小写与分隔符",
            example = "忽略大小写及 - / _ / 空格（保留小数点，如 5.1 不与 51 混淆）",
            checked = cfg.normalizeCaseAndSeparators,
            p = p
        ) { next ->
            uiPrefs.modelAliasConfig = cfg.copy(normalizeCaseAndSeparators = next)
            render()
        }
        gap(autoCard, 10)
        divider(autoCard)
        gap(autoCard, 10)

        addRuleToggleRow(
            parent = autoCard,
            title = "归并乱码 ID 与占位模型",
            example = "将 UUID、长哈希、云节点 ID 及 <synthetic> 等归入「其他」（自定义合并组优先）",
            checked = cfg.groupOpaqueIds,
            p = p
        ) { next ->
            uiPrefs.modelAliasConfig = cfg.copy(groupOpaqueIds = next)
            render()
        }

        // 2. Custom Merge Groups Card
        val groupCard = card(body)
        val gHead = row()
        gHead.addView(label("自定义合并组", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val addBtn = label("+ 新建合并组", 12f, p.accent, bold = true, singleLine = true).apply {
            background = rippleShape(p.accentSoft, 8)
            pad(this, 10, 5)
            isClickable = true
            isFocusable = true
            setOnClickListener { openAliasGroupEditor(null) }
        }
        gHead.addView(addBtn)
        groupCard.addView(gHead)
        gap(groupCard, 5)
        groupCard.addView(label("用于归并完全不同命名的代号模型（已预置 MiniMax-M3.1-Flash 与 space-bunny，可自由编辑或删除）", 12f, p.textSecondary))

        if (cfg.groups.isEmpty()) {
            gap(groupCard, 12)
            val emptyBox = column().apply {
                background = shape(p.surfaceSubtle, 11)
                pad(this, 12, 12)
            }
            emptyBox.addView(label("暂未创建自定义合并组", 13f, p.textPrimary, bold = true))
            gap(emptyBox, 3)
            emptyBox.addView(label("点击右上角「+ 新建合并组」，可直接从已拉取的模型列表里勾选合并。", 12f, p.textSecondary))
            groupCard.addView(emptyBox)
        } else {
            cfg.groups.forEach { group ->
                gap(groupCard, 10)
                val itemBox = column().apply {
                    background = shape(p.surfaceSubtle, 11, p.border, 1)
                    pad(this, 12, 10)
                }
                val topRow = row()
                topRow.addView(brandBadge(BrandCatalog.forModel(group.displayName, cfg), sizeDp = 24, iconDp = 14, radiusDp = 6))
                hGap(topRow, 8)
                topRow.addView(label(BrandCatalog.formatModelName(group.displayName, cfg), 14f, p.textPrimary, bold = true, singleLine = true), stretch())
                hGap(topRow, 6)
                val editBtn = label("编辑", 11.5f, p.accent, bold = true, singleLine = true).apply {
                    background = rippleShape(p.accentSoft, 7)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { openAliasGroupEditor(group) }
                }
                topRow.addView(editBtn)
                hGap(topRow, 6)
                val delBtn = label("删除", 11.5f, p.errorColor, bold = true, singleLine = true).apply {
                    background = rippleShape(p.errorBg, 7)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        uiPrefs.modelAliasConfig = cfg.copy(groups = cfg.groups.filterNot { it.id == group.id })
                        render()
                    }
                }
                topRow.addView(delBtn)
                itemBox.addView(topRow)

                val aliasLine = group.normalizedAliases().joinToString(" · ")
                gap(itemBox, 6)
                itemBox.addView(label("包含：$aliasLine", 12f, p.textSecondary))
                groupCard.addView(itemBox)
            }
        }

        // 3. Manual Vendor Assignment Card
        val knownCanonical = collectKnownCanonicalModels(store.readDashboard(), readCachedHistory(), cfg, uiPrefs.routeRuntime)
            .filterNot { it == BrandCatalog.OTHER_VENDOR_NAME }
        val unrecognizedCount = knownCanonical.count { cfg.resolveVendor(it).id == BrandCatalog.OTHER_VENDOR_ID }
        val vendorCard = card(body)
        val vHead = row()
        vHead.addView(label("手动厂商归类", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val manageVendorBtn = label("去归类", 12f, p.accent, bold = true, singleLine = true).apply {
            background = rippleShape(p.accentSoft, 8)
            pad(this, 10, 5)
            isClickable = true
            isFocusable = true
            setOnClickListener { openVendorAssignments(defaultToUnrecognized = true) }
        }
        vHead.addView(manageVendorBtn)
        vendorCard.addView(vHead)
        gap(vendorCard, 5)
        vendorCard.addView(label("为未自动识别的模型指定所属厂商（或覆盖默认归属），在排行「按厂商」中生效", 12f, p.textSecondary))

        if (unrecognizedCount > 0) {
            gap(vendorCard, 10)
            val hintRow = row().apply {
                background = rippleShape(p.warnBg, 10, p.warnColor, 1)
                pad(this, 11, 9)
                isClickable = true
                isFocusable = true
                setOnClickListener { openVendorAssignments(defaultToUnrecognized = true) }
            }
            hintRow.addView(
                label("当前有 $unrecognizedCount 个模型归在「其他」，点击快速归类", 12.5f, p.warnColor, bold = true),
                stretch()
            )
            hGap(hintRow, 6)
            hintRow.addView(
                ImageView(this@SettingsActivity).apply {
                    setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.warnColor, 1.9f))
                },
                LinearLayout.LayoutParams(dp(14), dp(14))
            )
            vendorCard.addView(hintRow)
        }

        if (cfg.vendorOverrides.isEmpty()) {
            gap(vendorCard, 10)
            val emptyVendorBox = column().apply {
                background = shape(p.surfaceSubtle, 11)
                pad(this, 12, 12)
            }
            emptyVendorBox.addView(label("暂未设置手动厂商归类", 13f, p.textPrimary, bold = true))
            gap(emptyVendorBox, 3)
            emptyVendorBox.addView(label("点击右上角「去归类」，可筛选未识别模型并一键归入已有厂商或自定义厂商。", 12f, p.textSecondary))
            vendorCard.addView(emptyVendorBox)
        } else {
            cfg.vendorOverrides.entries.forEach { (modelName, vendorValue) ->
                gap(vendorCard, 8)
                val info = BrandCatalog.vendorInfo(vendorValue)
                val vBox = row().apply {
                    background = shape(p.surfaceSubtle, 11, p.border, 1)
                    pad(this, 11, 9)
                }
                vBox.addView(brandBadge(info.brand, sizeDp = 24, iconDp = 14, radiusDp = 6))
                hGap(vBox, 8)
                val col = column()
                col.addView(label(BrandCatalog.formatModelName(modelName, cfg), 13.5f, p.textPrimary, bold = true, singleLine = true))
                gap(col, 2)
                col.addView(label("归属：${info.displayName}", 11.5f, p.accent, bold = true, singleLine = true))
                vBox.addView(col, stretch())
                hGap(vBox, 6)
                val changeBtn = label("更改", 11.5f, p.accent, bold = true, singleLine = true).apply {
                    background = rippleShape(p.accentSoft, 7)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { openVendorPicker(modelName, SettingsPage.MODEL_ALIASES) }
                }
                vBox.addView(changeBtn)
                hGap(vBox, 6)
                val resetBtn = label("恢复", 11.5f, p.textSecondary, bold = true, singleLine = true).apply {
                    background = rippleShape(p.surface, 7, p.border, 1)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        uiPrefs.modelAliasConfig = cfg.withVendorOverride(modelName, null)
                        render()
                    }
                }
                vBox.addView(resetBtn)
                vendorCard.addView(vBox)
            }
        }
    }

    private fun UiComponents.renderVendorAssignments(body: LinearLayout, p: ThemePalette) {
        val cfg = uiPrefs.modelAliasConfig
        val knownCanonical = collectKnownCanonicalModels(store.readDashboard(), readCachedHistory(), cfg, uiPrefs.routeRuntime)
            .filterNot { it == BrandCatalog.OTHER_VENDOR_NAME }
        val allModels = LinkedHashSet<String>().apply {
            addAll(knownCanonical)
            addAll(cfg.vendorOverrides.keys.map { it.trim() }.filter { it.isNotEmpty() })
        }.toList()

        val unrecognizedCount = allModels.count { cfg.resolveVendor(it).id == BrandCatalog.OTHER_VENDOR_ID }
        val manualCount = allModels.count { cfg.findVendorOverride(it) != null }

        // 1. Filter Segmented Bar
        body.addView(
            segmentedBar(
                labels = listOf("未识别 ($unrecognizedCount)", "已手动 ($manualCount)", "全部 (${allModels.size})"),
                selectedIndex = vendorFilterTab.coerceIn(0, 2),
                heightDp = 38,
                minSp = 9,
                maxSp = 12,
                itemPadDp = 4
            ) { idx ->
                if (vendorFilterTab != idx) {
                    vendorFilterTab = idx
                    render()
                }
            }
        )
        gap(body, 12)

        // 2. Manual model name entry card (for models not yet in recent cache)
        val addCard = card(body)
        addCard.addView(label("手动指定任意模型", 14.5f, p.textPrimary, bold = true))
        gap(addCard, 4)
        addCard.addView(label("如果某个模型暂未出现在最近记录中，可直接输入模型名指定厂商", 12f, p.textSecondary))
        gap(addCard, 8)
        val manualRow = row()
        val manualModelInput = EditText(this@SettingsActivity).apply {
            setText(vendorManualModelDraft)
            setSelection(text.length)
            hint = "例如 longcat-flash-chat"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(42)
        }
        vendorManualModelInputRef = manualModelInput
        manualModelInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                vendorManualModelDraft = s?.toString().orEmpty()
            }
        })
        manualRow.addView(manualModelInput, stretch(1f))
        hGap(manualRow, 8)
        val pickBtn = label("选厂商", 12.5f, p.accent, bold = true, singleLine = true).apply {
            gravity = Gravity.CENTER
            background = rippleShape(p.surface, 9, p.accent, 1)
            pad(this, 14, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val clean = manualModelInput.text?.toString()?.trim().orEmpty()
                if (clean.isNotEmpty()) {
                    vendorManualModelDraft = ""
                    openVendorPicker(clean, SettingsPage.VENDOR_ASSIGNMENTS)
                }
            }
        }
        manualRow.addView(pickBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)))
        addCard.addView(manualRow)

        // 3. Search & Model List Card
        val listCard = card(body)
        listCard.addView(label("点击模型即可设置所属厂商", 14.5f, p.textPrimary, bold = true))
        gap(listCard, 8)
        val searchInput = EditText(this@SettingsActivity).apply {
            setText(vendorSearchQuery)
            setSelection(text.length)
            hint = "搜索模型名称…"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(40)
        }
        vendorSearchInputRef = searchInput
        listCard.addView(searchInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(listCard, 10)
        val listBox = column()
        listCard.addView(listBox)

        fun refreshVendorModelList() {
            listBox.removeAllViews()
            val q = vendorSearchQuery.trim().lowercase(Locale.ROOT)
            val filtered = allModels.filter { modelName ->
                val matchesTab = when (vendorFilterTab) {
                    0 -> cfg.resolveVendor(modelName).id == BrandCatalog.OTHER_VENDOR_ID
                    1 -> cfg.findVendorOverride(modelName) != null
                    else -> true
                }
                matchesTab && (q.isEmpty() || modelName.lowercase(Locale.ROOT).contains(q))
            }
            if (filtered.isEmpty()) {
                val emptyMsg = when {
                    q.isNotEmpty() -> "未找到匹配「$vendorSearchQuery」的模型"
                    vendorFilterTab == 0 -> "太棒了，当前所有模型都已归入明确厂商！"
                    vendorFilterTab == 1 -> "暂无手动指定的厂商规则"
                    else -> "暂无已缓存的模型记录，请先同步 Hub"
                }
                listBox.addView(label(emptyMsg, 12.5f, p.textSecondary))
                return
            }
            filtered.forEachIndexed { idx, modelName ->
                if (idx > 0) gap(listBox, 6)
                val isManual = cfg.findVendorOverride(modelName) != null
                val vendor = cfg.resolveVendor(modelName)
                val isOther = vendor.id == BrandCatalog.OTHER_VENDOR_ID
                val mRow = row().apply {
                    background = rippleShape(
                        fill = if (isManual) p.accentSoft else p.surfaceSubtle,
                        radiusDp = 10,
                        strokeColor = if (isManual) p.accent else p.border,
                        strokeDp = 1
                    )
                    pad(this, 10, 9)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { openVendorPicker(modelName, SettingsPage.VENDOR_ASSIGNMENTS) }
                }
                mRow.addView(brandBadge(vendor.brand, sizeDp = 24, iconDp = 14, radiusDp = 6))
                hGap(mRow, 8)
                mRow.addView(label(BrandCatalog.formatModelName(modelName, cfg), 13f, p.textPrimary, bold = isManual || isOther, singleLine = true), stretch())
                hGap(mRow, 8)
                val tagText = when {
                    isManual -> "手动 · ${vendor.displayName}"
                    isOther -> "其他"
                    else -> vendor.displayName
                }
                val tagFg = when {
                    isManual -> p.accent
                    isOther -> p.warnColor
                    else -> p.textSecondary
                }
                val tagBg = when {
                    isManual -> p.surface
                    isOther -> p.warnBg
                    else -> p.surface
                }
                mRow.addView(statusBadge(tagText, tagFg, tagBg))
                listBox.addView(mRow)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                vendorSearchQuery = s?.toString().orEmpty()
                refreshVendorModelList()
            }
        })
        refreshVendorModelList()
    }

    private fun UiComponents.renderVendorPicker(body: LinearLayout, p: ThemePalette) {
        val modelName = vendorPickingModel
        if (modelName.isBlank()) {
            navigateTo(SettingsPage.VENDOR_ASSIGNMENTS)
            return
        }
        val cfg = uiPrefs.modelAliasConfig
        val manualVal = cfg.findVendorOverride(modelName)
        val currentVendor = cfg.resolveVendor(modelName)
        val autoVendor = BrandCatalog.vendorInfo(BrandCatalog.modelVendorId(modelName))

        fun applyVendor(vendorIdOrCustom: String?) {
            uiPrefs.modelAliasConfig = cfg.withVendorOverride(modelName, vendorIdOrCustom)
            navigateTo(vendorPickerReturnPage)
        }

        // 1. Target Model Summary Card
        val headCard = card(body)
        val hRow = row()
        hRow.addView(brandBadge(currentVendor.brand, sizeDp = 30, iconDp = 17, radiusDp = 8))
        hGap(hRow, 10)
        val infoCol = column()
        infoCol.addView(label(BrandCatalog.formatModelName(modelName, cfg), 15.5f, p.textPrimary, bold = true, singleLine = true))
        gap(infoCol, 3)
        val statusLine = if (manualVal != null) {
            "当前：手动归属 ${currentVendor.displayName}（自动识别为 ${autoVendor.displayName}）"
        } else {
            "当前：自动识别为 ${currentVendor.displayName}"
        }
        infoCol.addView(label(statusLine, 12f, if (manualVal != null) p.accent else p.textSecondary))
        hRow.addView(infoCol, stretch())
        headCard.addView(hRow)
        if (manualVal != null) {
            gap(headCard, 10)
            headCard.addView(secondaryButton("恢复自动识别（${autoVendor.displayName}）") {
                applyVendor(null)
            })
        }

        // 2. Custom Vendor Name Card
        val customCard = card(body)
        customCard.addView(label("自定义厂商名称", 14.5f, p.textPrimary, bold = true))
        gap(customCard, 4)
        customCard.addView(label("如果所属厂商不在下方内置列表中，可输入任意名称（如 美团 LongCat）", 12f, p.textSecondary))
        gap(customCard, 8)
        val customRow = row()
        val customInput = EditText(this@SettingsActivity).apply {
            setText(vendorCustomDraft)
            setSelection(text.length)
            hint = "输入厂商名称…"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(42)
        }
        vendorCustomInputRef = customInput
        customInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                vendorCustomDraft = s?.toString().orEmpty()
            }
        })
        customRow.addView(customInput, stretch(1f))
        hGap(customRow, 8)
        val applyCustomBtn = label(
            "应用",
            12.5f,
            if (p.isDark) 0xFF0A1414.toInt() else android.graphics.Color.WHITE,
            bold = true,
            singleLine = true
        ).apply {
            gravity = Gravity.CENTER
            background = rippleShape(p.accent, 9)
            pad(this, 16, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val clean = customInput.text?.toString()?.trim().orEmpty()
                if (clean.isNotEmpty()) applyVendor(clean)
            }
        }
        customRow.addView(applyCustomBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)))
        customCard.addView(customRow)

        val existingCustom = cfg.customVendorNames()
        if (existingCustom.isNotEmpty()) {
            gap(customCard, 10)
            customCard.addView(label("已用过的自定义厂商（点击直接复用）", 12f, p.textSecondary, bold = true))
            gap(customCard, 6)
            existingCustom.chunked(2).forEachIndexed { rIdx, pair ->
                if (rIdx > 0) gap(customCard, 8)
                val gridRow = row()
                pair.forEachIndexed { cIdx, cName ->
                    if (cIdx > 0) hGap(gridRow, 8)
                    val info = BrandCatalog.vendorInfo(cName)
                    val active = currentVendor.id == info.id
                    val tile = row().apply {
                        gravity = Gravity.CENTER_VERTICAL
                        pad(this, 10, 0)
                        background = rippleShape(
                            fill = if (active) p.accentSoft else p.surfaceSubtle,
                            radiusDp = 10,
                            strokeColor = if (active) p.accent else p.border,
                            strokeDp = if (active) 2 else 1
                        )
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { applyVendor(cName) }
                    }
                    tile.addView(brandBadge(info.brand, sizeDp = 22, iconDp = 12, radiusDp = 6))
                    hGap(tile, 8)
                    tile.addView(
                        autoSizeLabel(cName, 10, 12, if (active) p.accent else p.textPrimary, bold = active, gravity = Gravity.START or Gravity.CENTER_VERTICAL),
                        stretch(1f)
                    )
                    gridRow.addView(tile, stretchFixed(42, 1f))
                }
                if (pair.size == 1) {
                    hGap(gridRow, 8)
                    gridRow.addView(View(this@SettingsActivity), stretchFixed(42, 1f))
                }
                customCard.addView(gridRow)
            }
        }

        // 3. Built-in Vendors 2-Column Picker Card (searchable, 1-tap save)
        val builtInCard = card(body)
        builtInCard.addView(label("选择内置厂商（${BrandCatalog.modelVendorOptions.size} 家 · 点击即保存）", 14.5f, p.textPrimary, bold = true))
        gap(builtInCard, 8)
        val pickerSearch = EditText(this@SettingsActivity).apply {
            setText(vendorPickerSearchQuery)
            setSelection(text.length)
            hint = "搜索内置厂商（支持中英文）…"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(40)
        }
        vendorPickerSearchInputRef = pickerSearch
        builtInCard.addView(pickerSearch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(builtInCard, 10)
        val builtInGrid = column()
        builtInCard.addView(builtInGrid)

        fun refreshBuiltInGrid() {
            builtInGrid.removeAllViews()
            val q = vendorPickerSearchQuery.trim().lowercase(Locale.ROOT)
            val filtered = if (q.isEmpty()) {
                BrandCatalog.modelVendorOptions
            } else {
                BrandCatalog.modelVendorOptions.filter {
                    it.displayName.lowercase(Locale.ROOT).contains(q) || it.id.lowercase(Locale.ROOT).contains(q)
                }
            }
            if (filtered.isEmpty()) {
                builtInGrid.addView(label("未找到匹配「$vendorPickerSearchQuery」的内置厂商，可在上方输入自定义厂商名", 12f, p.textSecondary))
                return
            }
            filtered.chunked(2).forEachIndexed { rIdx, pair ->
                if (rIdx > 0) gap(builtInGrid, 8)
                val gridRow = row()
                pair.forEachIndexed { cIdx, vendor ->
                    if (cIdx > 0) hGap(gridRow, 8)
                    val active = currentVendor.id == vendor.id
                    val tile = row().apply {
                        gravity = Gravity.CENTER_VERTICAL
                        pad(this, 10, 0)
                        background = rippleShape(
                            fill = if (active) p.accentSoft else p.surfaceSubtle,
                            radiusDp = 10,
                            strokeColor = if (active) p.accent else p.border,
                            strokeDp = if (active) 2 else 1
                        )
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { applyVendor(vendor.id) }
                    }
                    tile.addView(brandBadge(vendor.brand, sizeDp = 22, iconDp = 13, radiusDp = 6))
                    hGap(tile, 8)
                    tile.addView(
                        autoSizeLabel(vendor.displayName, 10, 12, if (active) p.accent else p.textPrimary, bold = active, gravity = Gravity.START or Gravity.CENTER_VERTICAL),
                        stretch(1f)
                    )
                    gridRow.addView(tile, stretchFixed(42, 1f))
                }
                if (pair.size == 1) {
                    hGap(gridRow, 8)
                    gridRow.addView(View(this@SettingsActivity), stretchFixed(42, 1f))
                }
                builtInGrid.addView(gridRow)
            }
        }

        pickerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                vendorPickerSearchQuery = s?.toString().orEmpty()
                refreshBuiltInGrid()
            }
        })
        refreshBuiltInGrid()
    }

    private fun UiComponents.addRuleToggleRow(
        parent: LinearLayout,
        title: String,
        example: String,
        checked: Boolean,
        p: ThemePalette,
        onToggle: (Boolean) -> Unit
    ) {
        val line = row().apply {
            isClickable = true
            isFocusable = true
            background = rippleShape(android.graphics.Color.TRANSPARENT, 8)
            setOnClickListener { onToggle(!checked) }
        }
        val textCol = column()
        textCol.addView(label(title, 14f, p.textPrimary, bold = true, singleLine = true))
        gap(textCol, 2)
        textCol.addView(label(example, 11.5f, p.textSecondary))
        line.addView(textCol, stretch(1f))
        hGap(line, 10)
        val pill = label(
            if (checked) "已开启" else "已关闭",
            11.5f,
            if (checked) p.accent else p.textSecondary,
            bold = true,
            singleLine = true
        ).apply {
            background = shape(
                fill = if (checked) p.accentSoft else p.surfaceSubtle,
                radiusDp = 99,
                strokeColor = if (checked) p.accent else p.border,
                strokeDp = 1
            )
            pad(this, 10, 5)
        }
        line.addView(pill)
        parent.addView(line)
    }

    private fun UiComponents.renderModelAliasEditor(body: LinearLayout, header: LinearLayout, p: ThemePalette) {
        val knownModels = collectKnownModels(store.readDashboard(), readCachedHistory())

        // 1. Display Name & Selected Aliases Card
        val nameCard = card(body)
        nameCard.addView(label("合并后显示名称", 14.5f, p.textPrimary, bold = true))
        gap(nameCard, 4)
        nameCard.addView(label("在总览、排行和趋势中展示的统一名称", 12f, p.textSecondary))
        gap(nameCard, 8)
        val nameInput = EditText(this@SettingsActivity).apply {
            setText(aliasGroupNameDraft)
            setSelection(text.length)
            hint = "例如 minimax3.1-flash"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 14f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 10)
            minHeight = dp(44)
        }
        aliasNameInputRef = nameInput
        nameCard.addView(nameInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val errorView = label(aliasEditorError.orEmpty(), 12f, p.errorColor).apply {
            setPadding(dp(2), dp(6), dp(2), 0)
            visibility = if (aliasEditorError != null) View.VISIBLE else View.GONE
        }
        nameCard.addView(errorView)

        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                aliasGroupNameDraft = s?.toString().orEmpty()
                if (aliasEditorError != null) {
                    aliasEditorError = null
                    errorView.visibility = View.GONE
                }
            }
        })

        gap(nameCard, 12)
        val selectedHeader = label("已选别名（${aliasGroupSelected.size}）", 12.5f, p.textSecondary, bold = true, singleLine = true)
        nameCard.addView(selectedHeader)
        gap(nameCard, 6)
        val selectedBox = column()
        nameCard.addView(selectedBox)

        // 2. Manual Alias Input Card
        val manualCard = card(body)
        manualCard.addView(label("手动补充别名", 14.5f, p.textPrimary, bold = true))
        gap(manualCard, 4)
        manualCard.addView(label("输入尚未出现在最近记录中的别名（多个可用逗号分隔）", 12f, p.textSecondary))
        gap(manualCard, 8)
        val manualRow = row()
        val manualInput = EditText(this@SettingsActivity).apply {
            setText(aliasManualDraft)
            setSelection(text.length)
            hint = "例如 space-bunny"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(42)
        }
        aliasManualInputRef = manualInput
        manualInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                aliasManualDraft = s?.toString().orEmpty()
            }
        })
        manualRow.addView(manualInput, stretch(1f))
        hGap(manualRow, 8)

        // 3. Known Models Checklist Card
        val listCard = card(body)
        listCard.addView(label("从已同步的模型中勾选", 14.5f, p.textPrimary, bold = true))
        gap(listCard, 4)
        listCard.addView(label("已自动汇总总览与历史中出现过的 ${knownModels.size} 个原始模型名", 12f, p.textSecondary))
        gap(listCard, 8)
        val searchInput = EditText(this@SettingsActivity).apply {
            setText(aliasSearchQuery)
            setSelection(text.length)
            hint = "搜索模型名称…"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 13.5f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = shape(p.surfaceSubtle, 10, p.border, 1)
            pad(this, 12, 9)
            minHeight = dp(40)
        }
        aliasSearchInputRef = searchInput
        listCard.addView(searchInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(listCard, 8)
        val checklistBox = column()
        listCard.addView(checklistBox)

        fun saveGroup() {
            val cleanName = nameInput.text?.toString()?.trim().orEmpty()
            // Also sweep any pending manual input the user forgot to tap "添加" on
            val pending = manualInput.text?.toString().orEmpty()
                .split(',', '，', '\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val finalAliases = (aliasGroupSelected + pending).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            when {
                cleanName.isEmpty() -> {
                    aliasEditorError = "请输入合并后的显示名称"
                    errorView.text = aliasEditorError
                    errorView.visibility = View.VISIBLE
                    scroll.smoothScrollTo(0, 0)
                    nameInput.requestFocus()
                }
                finalAliases.isEmpty() -> {
                    aliasEditorError = "请至少选择或添加 1 个要合并的模型别名"
                    errorView.text = aliasEditorError
                    errorView.visibility = View.VISIBLE
                    scroll.smoothScrollTo(0, 0)
                }
                finalAliases.size == 1 && finalAliases.single().equals(cleanName, ignoreCase = true) -> {
                    aliasEditorError = "请至少选择 2 个别名，或输入与显示名称不同的别名"
                    errorView.text = aliasEditorError
                    errorView.visibility = View.VISIBLE
                    scroll.smoothScrollTo(0, 0)
                }
                else -> {
                    val cur = uiPrefs.modelAliasConfig
                    val targetId = editingGroupId ?: UUID.randomUUID().toString()
                    val newGroup = ModelMergeGroup(id = targetId, displayName = cleanName, aliases = finalAliases)
                    val updatedGroups = if (editingGroupId == null) {
                        cur.groups + newGroup
                    } else {
                        cur.groups.map { if (it.id == targetId) newGroup else it }
                    }
                    uiPrefs.modelAliasConfig = cur.copy(groups = updatedGroups)
                    navigateTo(SettingsPage.MODEL_ALIASES)
                }
            }
        }

        val topSaveBtn = label(
            "保存",
            13.5f,
            if (p.isDark) 0xFF0A1414.toInt() else android.graphics.Color.WHITE,
            bold = true,
            singleLine = true
        ).apply {
            gravity = Gravity.CENTER
            background = rippleShape(p.accent, 10)
            pad(this, 14, 7)
            isClickable = true
            isFocusable = true
            setOnClickListener { saveGroup() }
        }
        header.addView(topSaveBtn)

        bottomDivider.visibility = View.VISIBLE
        footerContainer.visibility = View.VISIBLE
        pad(footerContainer, 16, 10)
        val saveFooterBtn = primaryButton("保存合并组") { saveGroup() }
        footerContainer.addView(saveFooterBtn)

        fun refreshEditorLists() {
            selectedHeader.text = "已选别名（${aliasGroupSelected.size}）"
            saveFooterBtn.text = if (aliasGroupSelected.isEmpty()) {
                "保存合并组"
            } else {
                "保存合并组（已选 ${aliasGroupSelected.size} 项）"
            }
            selectedBox.removeAllViews()
            if (aliasGroupSelected.isEmpty()) {
                selectedBox.addView(label("请从下方勾选或手动添加要合并的别名", 12f, p.textSecondary))
            } else {
                aliasGroupSelected.toList().forEachIndexed { idx, alias ->
                    if (idx > 0) gap(selectedBox, 6)
                    val chipRow = row().apply {
                        background = shape(p.accentSoft, 9, p.border, 1)
                        pad(this, 10, 7)
                    }
                    chipRow.addView(label(alias, 12.5f, p.accent, bold = true, singleLine = true), stretch())
                    hGap(chipRow, 8)
                    val removeBtn = label("移除", 11.5f, p.textSecondary, bold = true, singleLine = true).apply {
                        pad(this, 6, 2)
                        background = rippleShape(android.graphics.Color.TRANSPARENT, 6)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            aliasGroupSelected.remove(alias)
                            refreshEditorLists()
                        }
                    }
                    chipRow.addView(removeBtn)
                    selectedBox.addView(chipRow)
                }
            }

            checklistBox.removeAllViews()
            val q = aliasSearchQuery.trim().lowercase(Locale.ROOT)
            val filtered = if (q.isEmpty()) knownModels else knownModels.filter { it.lowercase(Locale.ROOT).contains(q) }
            if (filtered.isEmpty()) {
                checklistBox.addView(
                    label(
                        if (knownModels.isEmpty()) "暂无已缓存的模型记录，请先同步 Hub 或在上方手动输入别名" else "未找到匹配「$aliasSearchQuery」的模型",
                        12f,
                        p.textSecondary
                    )
                )
            } else {
                filtered.forEachIndexed { idx, modelName ->
                    if (idx > 0) gap(checklistBox, 6)
                    val checked = modelName in aliasGroupSelected
                    val mRow = row().apply {
                        background = rippleShape(
                            fill = if (checked) p.accentSoft else p.surfaceSubtle,
                            radiusDp = 10,
                            strokeColor = if (checked) p.accent else p.border,
                            strokeDp = if (checked) 2 else 1
                        )
                        pad(this, 10, 9)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            if (checked) {
                                aliasGroupSelected.remove(modelName)
                            } else {
                                aliasGroupSelected.add(modelName)
                                if (aliasGroupNameDraft.isBlank()) {
                                    val suggested = BrandCatalog.formatModelName(
                                        stripModelVariantSuffix(stripModelTagAndDateSuffix(stripModelProviderPrefix(modelName)))
                                    )
                                    aliasGroupNameDraft = suggested
                                    nameInput.setText(suggested)
                                    nameInput.setSelection(suggested.length)
                                }
                            }
                            if (aliasEditorError != null) {
                                aliasEditorError = null
                                errorView.visibility = View.GONE
                            }
                            refreshEditorLists()
                        }
                    }
                    mRow.addView(brandBadge(BrandCatalog.forModel(modelName), sizeDp = 22, iconDp = 13, radiusDp = 6))
                    hGap(mRow, 8)
                    mRow.addView(
                        label(modelName, 13f, if (checked) p.accent else p.textPrimary, bold = checked, singleLine = true),
                        stretch()
                    )
                    hGap(mRow, 8)
                    mRow.addView(
                        label(if (checked) "✓" else "+", 14f, if (checked) p.accent else p.textSecondary, bold = true, singleLine = true)
                    )
                    checklistBox.addView(mRow)
                }
            }
        }

        val addManualBtn = label("添加", 12.5f, p.accent, bold = true, singleLine = true).apply {
            gravity = Gravity.CENTER
            background = rippleShape(p.surface, 9, p.accent, 1)
            pad(this, 14, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val pieces = manualInput.text?.toString().orEmpty()
                    .split(',', '，', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (pieces.isNotEmpty()) {
                    pieces.forEach { aliasGroupSelected.add(it) }
                    if (aliasGroupNameDraft.isBlank()) {
                        val suggested = BrandCatalog.formatModelName(
                            stripModelVariantSuffix(stripModelTagAndDateSuffix(stripModelProviderPrefix(pieces.first())))
                        )
                        aliasGroupNameDraft = suggested
                        nameInput.setText(suggested)
                        nameInput.setSelection(suggested.length)
                    }
                    aliasManualDraft = ""
                    manualInput.text.clear()
                    aliasEditorError = null
                    errorView.visibility = View.GONE
                    refreshEditorLists()
                }
            }
        }
        manualRow.addView(addManualBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)))
        manualCard.addView(manualRow)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                aliasSearchQuery = s?.toString().orEmpty()
                refreshEditorLists()
            }
        })

        refreshEditorLists()
        gap(body, 8)
    }

    private fun UiComponents.renderWidgets(body: LinearLayout, p: ThemePalette) {
        val selectedTheme = uiPrefs.themeId

        // 1. Widget Theme & Background
        val styleCard = card(body)
        styleCard.addView(label("小组件独立主题", 15f, p.textPrimary, bold = true))
        gap(styleCard, 4)
        styleCard.addView(label("支持独立于 App 主题，搭配实底或半透明卡片背景", 12.5f, p.textSecondary))
        gap(styleCard, 12)

        val selectedWidgetTheme = uiPrefs.widgetTheme
        val themeRows = WidgetThemeMode.entries.chunked(2)
        themeRows.forEachIndexed { rowIdx, modes ->
            if (rowIdx > 0) gap(styleCard, 8)
            val gridRow = row()
            modes.forEachIndexed { colIdx, mode ->
                if (colIdx > 0) hGap(gridRow, 8)
                val active = mode == selectedWidgetTheme
                val dotPalette = AppThemes.of(resolveWidgetTheme(selectedTheme, mode))
                val tile = row().apply {
                    gravity = Gravity.CENTER_VERTICAL
                    pad(this, 10, 0)
                    background = rippleShape(
                        fill = if (active) p.accentSoft else p.surfaceSubtle,
                        radiusDp = 11,
                        strokeColor = if (active) p.accent else p.border,
                        strokeDp = if (active) 2 else 1
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (uiPrefs.widgetTheme != mode) {
                            uiPrefs.widgetTheme = mode
                            WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                            render()
                        }
                    }
                }
                tile.addView(
                    ThemeDotView(this@SettingsActivity, dotPalette.swatchPrimary, dotPalette.swatchSecondary, p.border),
                    LinearLayout.LayoutParams(dp(18), dp(18))
                )
                hGap(tile, 8)
                tile.addView(
                    autoSizeLabel(
                        value = mode.displayName,
                        minSp = 10,
                        maxSp = 12,
                        color = if (active) p.accent else p.textPrimary,
                        bold = active,
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    ),
                    stretchMatch()
                )
                gridRow.addView(tile, stretchFixed(42, 1f))
            }
            if (modes.size == 1) {
                hGap(gridRow, 8)
                gridRow.addView(View(this@SettingsActivity), stretchFixed(42, 1f))
            }
            styleCard.addView(gridRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        gap(styleCard, 14)
        styleCard.addView(label("卡片背景样式", 12.5f, p.textSecondary, bold = true, singleLine = true))
        gap(styleCard, 6)
        val translucent = uiPrefs.widgetTranslucent
        styleCard.addView(
            segmentedBar(
                labels = listOf("实底卡片", "半透明"),
                selectedIndex = if (translucent) 1 else 0,
                heightDp = 40,
                minSp = 10,
                maxSp = 12
            ) { idx ->
                val next = idx == 1
                if (uiPrefs.widgetTranslucent != next) {
                    uiPrefs.widgetTranslucent = next
                    WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                    render()
                }
            }
        )

        gap(styleCard, 14)
        styleCard.addView(label("单行组件尺寸（1×1 / 2×1 / 4×1）", 12.5f, p.textSecondary, bold = true, singleLine = true))
        gap(styleCard, 3)
        styleCard.addView(label("在 ColorOS 等桌面可开启「对齐图标」，为底部图标名留白并与图标齐平", 11.5f, p.textSecondary))
        gap(styleCard, 6)
        val alignSingleRow = uiPrefs.widgetAlignSingleRow
        styleCard.addView(
            segmentedBar(
                labels = listOf("填满整格", "对齐图标"),
                selectedIndex = if (alignSingleRow) 1 else 0,
                heightDp = 40,
                minSp = 10,
                maxSp = 12
            ) { idx ->
                val next = idx == 1
                if (uiPrefs.widgetAlignSingleRow != next) {
                    uiPrefs.widgetAlignSingleRow = next
                    WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                    render()
                }
            }
        )

        // 2. Token Widget Periods (1..3)
        val periodCard = card(body)
        val widgetPeriods = uiPrefs.widgetPeriods
        val wpHead = row()
        wpHead.addView(label("Token 组件显示区间", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        wpHead.addView(label("已选 ${widgetPeriods.size}/3", 12.5f, p.accent, bold = true, singleLine = true, tabular = true))
        periodCard.addView(wpHead)
        gap(periodCard, 4)
        val wpDesc = widgetPeriodHint ?: if (widgetPeriods.size == 1) {
            "当前为单区间大字模式（仅显示 ${widgetPeriods.first().label} Token 与金额）"
        } else {
            "自由选择 1~3 个区间，小尺寸优先展示前 1~2 项，大尺寸展示全部"
        }
        periodCard.addView(label(wpDesc, 12.5f, if (widgetPeriodHint != null) p.warnColor else p.textSecondary))
        gap(periodCard, 12)
        addChipGrid(
            parent = periodCard,
            items = OverviewPeriod.entries,
            columns = 3,
            labelOf = { it.label },
            isSelected = { it in widgetPeriods },
            isLocked = { false },
            onToggle = { target ->
                if (target in widgetPeriods) {
                    if (widgetPeriods.size <= 1) {
                        widgetPeriodHint = "小组件至少保留 1 个显示区间"
                        render()
                    } else {
                        widgetPeriodHint = null
                        uiPrefs.widgetPeriods = widgetPeriods - target
                        WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                        render()
                    }
                } else {
                    if (widgetPeriods.size >= 3) {
                        widgetPeriodHint = "小组件最多同时显示 3 个区间，请先取消 1 项"
                        render()
                    } else {
                        widgetPeriodHint = null
                        val nextList = widgetPeriods + target
                        uiPrefs.widgetPeriods = nextList
                        if (widgetNeedsHistory(nextList) && store.isConfigured) {
                            SyncWorker.refresh(this@SettingsActivity, history = true, replace = false)
                        }
                        WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                        render()
                    }
                }
            }
        )

        // 3. Pin Widgets
        val pinCard = card(body)
        pinCard.addView(label("添加到桌面", 15f, p.textPrimary, bold = true))
        gap(pinCard, 4)
        pinCard.addView(label("也可长按桌面空白处，在小组件列表中选择 Token Monitor。", 12.5f, p.textSecondary))
        val manager = AppWidgetManager.getInstance(this@SettingsActivity)
        if (manager.isRequestPinAppWidgetSupported) {
            gap(pinCard, 12)
            val pinRow = row()
            pinRow.addView(
                secondaryButton("添加「Token 用量」") {
                    manager.requestPinAppWidget(
                        ComponentName(this@SettingsActivity, TokenWidgetReceiver::class.java),
                        null,
                        null
                    )
                },
                stretchFixed(44, 1f)
            )
            hGap(pinRow, 8)
            pinRow.addView(
                secondaryButton("添加「账号额度」") {
                    manager.requestPinAppWidget(
                        ComponentName(this@SettingsActivity, QuotaWidgetReceiver::class.java),
                        null,
                        null
                    )
                },
                stretchFixed(44, 1f)
            )
            pinCard.addView(pinRow)
        }
    }

    private fun UiComponents.renderHub(body: LinearLayout, p: ThemePalette) {
        val compact = uiPrefs.compactNumbers
        val hubCard = card(body)
        val configured = store.isConfigured
        val widgetData = store.read()
        val hubHead = row()
        hubHead.addView(label("Hub 同步配置", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        hubHead.addView(
            if (configured) statusBadge("已配置", p.okColor, p.okBg, p.okColor)
            else statusBadge("未配置", p.warnColor, p.warnBg, p.warnColor)
        )
        hubCard.addView(hubHead)

        if (configured) {
            gap(hubCard, 10)
            val summaryBox = column().apply {
                background = shape(p.surfaceSubtle, 11)
                pad(this, 12, 10)
            }
            val countsRow = row()
            countsRow.addView(
                label("今日 ${formatTokens(widgetData.usage?.today, compact)}", 12.5f, p.textPrimary, bold = true, singleLine = true, tabular = true),
                stretch()
            )
            countsRow.addView(
                label("本月 ${formatTokens(widgetData.usage?.month, compact)}", 12.5f, p.textPrimary, bold = true, singleLine = true, tabular = true)
            )
            summaryBox.addView(countsRow)
            val statusLine = listOfNotNull(
                widgetData.message.takeIf { it.isNotBlank() },
                widgetData.timestamp.takeIf { it.isNotEmpty() }?.let { "更新于 $it" }
            ).joinToString(" · ")
            if (statusLine.isNotEmpty()) {
                gap(summaryBox, 4)
                summaryBox.addView(label(statusLine, 11.5f, p.textSecondary, singleLine = true))
            }
            hubCard.addView(summaryBox)
        }

        gap(hubCard, 12)
        hubCard.addView(label("Hub 地址", 12.5f, p.textSecondary, bold = true, singleLine = true))
        gap(hubCard, 6)
        val hubUrlInput = EditText(this@SettingsActivity).apply {
            setText(hubUrlDraft)
            setSelection(text.length)
            hint = "例如 https://your-hub.example.com"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 14f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_NEXT
            background = shape(p.surfaceSubtle, 11, if (hubUrlError != null) p.errorColor else p.border, 1)
            pad(this, 14, 12)
            minHeight = dp(48)
        }
        hubUrlInputRef = hubUrlInput
        hubCard.addView(hubUrlInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val hubUrlErrorView = label(hubUrlError.orEmpty(), 12f, p.errorColor).apply {
            setPadding(dp(2), dp(5), dp(2), 0)
            visibility = if (hubUrlError != null) View.VISIBLE else View.GONE
        }
        hubCard.addView(hubUrlErrorView)

        val httpWarnBox = column().apply {
            background = shape(p.warnBg, 10)
            pad(this, 11, 8)
            visibility = if (HubUrl.isCleartext(hubUrlDraft)) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        httpWarnBox.addView(
            label("提示：HTTP 为明文连接，Hub 密钥不会加密传输，仅建议在局域网或受信任网络使用。", 12f, p.warnColor)
        )
        hubCard.addView(httpWarnBox)

        hubUrlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val cur = s?.toString().orEmpty()
                hubUrlDraft = cur
                httpWarnBox.visibility = if (HubUrl.isCleartext(cur)) View.VISIBLE else View.GONE
                if (hubUrlError != null) {
                    hubUrlError = null
                    hubUrlErrorView.visibility = View.GONE
                    hubUrlInput.background = shape(p.surfaceSubtle, 11, p.border, 1)
                }
            }
        })

        gap(hubCard, 12)
        hubCard.addView(label("Hub 密钥", 12.5f, p.textSecondary, bold = true, singleLine = true))
        gap(hubCard, 6)
        val secretInput = EditText(this@SettingsActivity).apply {
            setText(secretDraft)
            setSelection(text.length)
            hint = if (configured) "已保存，留空则沿用当前密钥" else "输入桌面端使用的 Hub 密钥"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 14f
            isSingleLine = true
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surfaceSubtle, 11, if (secretError != null) p.errorColor else p.border, 1)
            pad(this, 14, 12)
            minHeight = dp(48)
        }
        secretInputRef = secretInput
        hubCard.addView(secretInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val secretErrorView = label(secretError.orEmpty(), 12f, p.errorColor).apply {
            setPadding(dp(2), dp(5), dp(2), 0)
            visibility = if (secretError != null) View.VISIBLE else View.GONE
        }
        hubCard.addView(secretErrorView)

        secretInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                secretDraft = s?.toString().orEmpty()
                if (secretError != null) {
                    secretError = null
                    secretErrorView.visibility = View.GONE
                    secretInput.background = shape(p.surfaceSubtle, 11, p.border, 1)
                }
            }
        })

        gap(hubCard, 14)

        fun showUrlError(msg: String) {
            hubUrlError = msg
            hubUrlErrorView.text = msg
            hubUrlErrorView.visibility = View.VISIBLE
            hubUrlInput.background = shape(p.surfaceSubtle, 11, p.errorColor, 1)
            hubUrlInput.requestFocus()
        }

        fun showSecretError(msg: String) {
            secretError = msg
            secretErrorView.text = msg
            secretErrorView.visibility = View.VISIBLE
            secretInput.background = shape(p.surfaceSubtle, 11, p.errorColor, 1)
            secretInput.requestFocus()
        }

        hubCard.addView(primaryButton("保存并连接") {
            val rawUrl = hubUrlInput.text.toString().trim()
            val normalizedUrl = HubUrl.normalize(rawUrl)
            if (normalizedUrl == null) {
                showUrlError("请输入有效的 Hub 地址（如 https://hub.example.com 或 http://192.168.1.2:8787）")
                return@primaryButton
            }

            val secretValue = secretInput.text.toString().trim()
            if (secretValue.isEmpty() && !configured) {
                showSecretError("请输入有效的 Hub 密钥")
                return@primaryButton
            }
            if (secretValue.isNotEmpty() && secretValue.any { it.code !in 0x21..0x7e }) {
                showSecretError("密钥仅支持可见 ASCII 字符")
                return@primaryButton
            }

            try {
                val unchanged = configured && secretValue.isEmpty() && normalizedUrl == store.hubUrl
                if (!unchanged) {
                    store.saveConfig(normalizedUrl, secretValue.ifEmpty { null })
                }
                hubUrlDraft = normalizedUrl
                secretDraft = ""
                hubUrlError = null
                secretError = null
                hubUrlInput.setText(normalizedUrl)
                secretInput.text.clear()
                SyncWorker.refresh(this@SettingsActivity, history = false, replace = true)
                SyncWorker.refresh(this@SettingsActivity, history = true, replace = true)
                SyncWorker.schedule(this@SettingsActivity)
                WidgetUpdater.scheduleUpdateAll(this@SettingsActivity)
                if (intent.getBooleanExtra("fromDashboard", false)) {
                    finish()
                } else {
                    navigateTo(SettingsPage.HOME)
                }
            } catch (_: GeneralSecurityException) {
                showSecretError("原密钥读取或保存失败，请重新输入 Hub 密钥")
            } catch (_: IllegalArgumentException) {
                showUrlError("请输入有效的 Hub 地址")
            }
        })
    }

    private fun <T> UiComponents.addChipGrid(
        parent: LinearLayout,
        items: List<T>,
        columns: Int,
        labelOf: (T) -> String,
        isSelected: (T) -> Boolean,
        isLocked: (T) -> Boolean,
        onToggle: (T) -> Unit
    ) {
        val rows = items.chunked(columns)
        rows.forEachIndexed { rIdx, rowItems ->
            if (rIdx > 0) gap(parent, 8)
            val line = row()
            for (cIdx in 0 until columns) {
                if (cIdx > 0) hGap(line, 8)
                val item = rowItems.getOrNull(cIdx)
                if (item == null) {
                    line.addView(View(this@SettingsActivity), stretchFixed(38, 1f))
                } else {
                    val active = isSelected(item)
                    val locked = isLocked(item)
                    val chip = row().apply {
                        gravity = Gravity.CENTER
                        pad(this, 6, 0)
                        background = if (locked) {
                            shape(palette.accentSoft, 10, palette.border, 1)
                        } else {
                            rippleShape(
                                fill = if (active) palette.accentSoft else palette.surfaceSubtle,
                                radiusDp = 10,
                                strokeColor = if (active) palette.accent else palette.border,
                                strokeDp = if (active) 2 else 1
                            )
                        }
                        alpha = if (locked) 0.78f else 1f
                        isClickable = !locked
                        isFocusable = !locked
                        if (!locked) {
                            setOnClickListener { onToggle(item) }
                        }
                    }
                    chip.addView(
                        View(this@SettingsActivity).apply {
                            background = shape(if (active) palette.accent else palette.border, 99)
                        },
                        LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(5) }
                    )
                    chip.addView(
                        autoSizeLabel(
                            value = labelOf(item),
                            minSp = 9,
                            maxSp = 12,
                            color = if (active) palette.accent else palette.textSecondary,
                            bold = active,
                            gravity = Gravity.CENTER
                        ),
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(20))
                    )
                    line.addView(chip, stretchFixed(38, 1f))
                }
            }
            parent.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        }
    }

    private fun UiComponents.renderRouteMap(body: LinearLayout, p: ThemePalette) {
        val enabled = uiPrefs.routeMapEnabled
        val strict = uiPrefs.routeMapStrictMode
        val staleDaysThreshold = uiPrefs.routeMapStaleDays
        val catalog = uiPrefs.effectiveRouteCatalog()
        val usingCached = uiPrefs.isUsingCachedRouteCatalog()
        val daysSinceVerified = catalog.daysSinceVerified()
        val isStale = enabled && catalog.isStale(staleDaysThreshold)
        if (!routeMapUrlDraftInitialized) {
            routeMapUrlDraft = uiPrefs.routeMapUrl
            routeMapUrlDraftInitialized = true
        }

        // 1. Master switches & stale reminder threshold
        val switchCard = card(body)
        switchCard.addView(label("时间段路由解析", 15f, p.textPrimary, bold = true))
        gap(switchCard, 4)
        switchCard.addView(
            label(
                "按每日用量发生日期匹配当时指向的实际模型；映射表更新后，历史数据会自动回溯重算。手动合并组优先级高于路由表。",
                12f,
                p.textSecondary
            )
        )
        gap(switchCard, 12)
        addRuleToggleRow(
            parent = switchCard,
            title = "启用路由模型时间表",
            example = "自动识别 qoder-cn/mmodel_latest 等代号并归属到对应模型与厂商",
            checked = enabled,
            p = p
        ) { next ->
            uiPrefs.routeMapEnabled = next
            if (next) ModelRouteClient.refreshAsync(this@SettingsActivity, force = false)
            render()
        }
        gap(switchCard, 10)
        divider(switchCard)
        gap(switchCard, 10)
        addRuleToggleRow(
            parent = switchCard,
            title = "严格模式（超过核对日期暂不归属）",
            example = "开启后，晚于映射表 verifiedThrough 的用量暂标为「待确认」，避免模型换绑时误归属",
            checked = strict,
            p = p
        ) { next ->
            uiPrefs.routeMapStrictMode = next
            render()
        }
        gap(switchCard, 12)
        divider(switchCard)
        gap(switchCard, 10)
        switchCard.addView(label("映射表过期提醒周期", 13.5f, p.textPrimary, bold = true))
        gap(switchCard, 3)
        switchCard.addView(label("核对日期超过该天数且检测到路由模型时，在总览页顶部显示轻提示", 11.5f, p.textSecondary))
        gap(switchCard, 8)
        val staleOptions = listOf(7 to "7 天", 14 to "14 天", 30 to "30 天", 0 to "关闭")
        val selectedStaleIdx = staleOptions.indexOfFirst { it.first == staleDaysThreshold }.let { if (it >= 0) it else 1 }
        switchCard.addView(
            segmentedBar(
                labels = staleOptions.map { it.second },
                selectedIndex = selectedStaleIdx,
                heightDp = 36,
                minSp = 10,
                maxSp = 12
            ) { idx ->
                uiPrefs.routeMapStaleDays = staleOptions[idx].first
                render()
            }
        )

        // 2. Subscription Source & Sync Status
        val subCard = card(body)
        val subHead = row()
        subHead.addView(label("订阅源与更新", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val sourceBadgeText = if (usingCached) {
            uiPrefs.routeMapLastSourceLabel?.takeIf { it.isNotBlank() } ?: "在线缓存"
        } else {
            "内置快照"
        }
        subHead.addView(
            statusBadge(
                sourceBadgeText,
                if (usingCached) p.okColor else p.accent,
                if (usingCached) p.okBg else p.accentSoft
            )
        )
        subCard.addView(subHead)
        gap(subCard, 10)

        val statsBox = column().apply {
            background = shape(p.surfaceSubtle, 11)
            pad(this, 12, 10)
        }
        val verifiedText = catalog.verifiedThrough?.toString() ?: "未标注"
        val verifiedSuffix = when {
            daysSinceVerified == null -> ""
            daysSinceVerified <= 0L -> "（今日已核对）"
            else -> "（${daysSinceVerified} 天前）"
        }
        val row1 = row()
        row1.addView(label("核对日期", 12f, p.textSecondary, singleLine = true), stretch())
        row1.addView(
            label(
                "$verifiedText$verifiedSuffix",
                12f,
                if (isStale) p.warnColor else p.textPrimary,
                bold = true,
                singleLine = true,
                tabular = true
            )
        )
        statsBox.addView(row1)
        gap(statsBox, 6)
        val row2 = row()
        row2.addView(label("收录规则", 12f, p.textSecondary, singleLine = true), stretch())
        row2.addView(
            label(
                "${catalog.sources.size} 个来源 · ${catalog.totalCodeCount} 个代号 · ${catalog.totalPeriodCount} 段",
                12f,
                p.textPrimary,
                bold = true,
                singleLine = true,
                tabular = true
            )
        )
        statsBox.addView(row2)
        val cachedTime = uiPrefs.routeMapCachedTime
        if (cachedTime > 0L) {
            gap(statsBox, 6)
            val row3 = row()
            row3.addView(label("上次在线同步", 12f, p.textSecondary, singleLine = true), stretch())
            row3.addView(label(formatTimeLabel(cachedTime), 12f, p.textSecondary, singleLine = true, tabular = true))
            statsBox.addView(row3)
        }
        subCard.addView(statsBox)

        gap(subCard, 12)
        subCard.addView(label("订阅 JSON 地址", 12.5f, p.textSecondary, bold = true))
        gap(subCard, 5)
        val urlInput = EditText(this@SettingsActivity).apply {
            setText(routeMapUrlDraft)
            setSelection(text.length)
            hint = DEFAULT_ROUTE_MAP_URL
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 12.5f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surface, 9, p.border, 1)
            pad(this, 10, 9)
            minHeight = dp(42)
        }
        routeMapUrlInputRef = urlInput
        urlInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                routeMapUrlDraft = s?.toString().orEmpty()
            }
        })
        subCard.addView(urlInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(subCard, 5)
        subCard.addView(
            label(
                "GitHub Raw 地址会自动启用 jsDelivr 镜像兜底；联网失败时保留本地缓存或内置快照。",
                11.5f,
                p.textSecondary
            )
        )

        val errToShow = routeMapMessage ?: uiPrefs.routeMapLastError
        val errIsError = if (routeMapMessage != null) routeMapIsError else (uiPrefs.routeMapLastError != null)
        if (!errToShow.isNullOrBlank()) {
            gap(subCard, 8)
            subCard.addView(
                label(
                    errToShow,
                    12f,
                    if (errIsError) p.errorColor else p.okColor,
                    bold = true
                )
            )
        }

        gap(subCard, 12)
        val btnRow = row()
        val fetchBtn = primaryButton(if (refreshingRouteMap) "正在拉取…" else "立即拉取更新") {
            if (refreshingRouteMap) return@primaryButton
            val entered = urlInput.text?.toString()?.trim().orEmpty()
            urlInput.clearFocus()
            val targetUrl = entered.ifEmpty { DEFAULT_ROUTE_MAP_URL }
            uiPrefs.routeMapUrl = targetUrl
            routeMapUrlDraft = targetUrl
            refreshingRouteMap = true
            routeMapMessage = null
            routeMapIsError = false
            render()
            ModelRouteClient.refreshAsync(this@SettingsActivity, force = true) { result ->
                runOnUiThread {
                    refreshingRouteMap = false
                    if (result.ok && result.catalog != null) {
                        val via = result.sourceLabel?.let { "（$it）" }.orEmpty()
                        routeMapMessage = "更新成功$via：${result.catalog.totalCodeCount} 个代号，核对至 ${result.catalog.verifiedThrough ?: "—"}"
                        routeMapIsError = false
                    } else {
                        routeMapMessage = result.error ?: "拉取失败，请检查网络或地址"
                        routeMapIsError = true
                    }
                    render()
                }
            }
        }.apply {
            isEnabled = !refreshingRouteMap
            alpha = if (refreshingRouteMap) 0.6f else 1f
        }
        btnRow.addView(fetchBtn, stretch(1.4f))
        hGap(btnRow, 8)
        val resetBtn = secondaryButton("恢复默认") {
            urlInput.clearFocus()
            uiPrefs.routeMapUrl = DEFAULT_ROUTE_MAP_URL
            routeMapUrlDraft = DEFAULT_ROUTE_MAP_URL
            routeMapMessage = "已恢复默认订阅地址"
            routeMapIsError = false
            render()
        }
        btnRow.addView(resetBtn, stretch(1f))
        subCard.addView(btnRow)

        // 3. Current Mapping Rules Preview Card
        val aliasCfg = uiPrefs.modelAliasConfig
        for (source in catalog.sources) {
            val rulesCard = card(body)
            val sHead = row()
            sHead.addView(label("${source.displayName} 映射规则", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
            sHead.addView(label("${source.codes.size} 个代号", 12f, p.textSecondary, singleLine = true, tabular = true))
            rulesCard.addView(sHead)
            gap(rulesCard, 4)
            rulesCard.addView(label("匹配前缀：${source.prefixes.joinToString(" · ")}", 11.5f, p.textSecondary))

            source.codes.entries.forEachIndexed { idx, (code, periods) ->
                gap(rulesCard, if (idx == 0) 10 else 8)
                val latest = periods.last()
                val expandKey = "${source.id}:$code"
                val isExpanded = expandedRouteCodeKey == expandKey

                val itemBox = column().apply {
                    background = rippleShape(p.surfaceSubtle, 11, p.border, 1)
                    pad(this, 11, 9)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        expandedRouteCodeKey = if (expandedRouteCodeKey == expandKey) null else expandKey
                        render()
                    }
                }
                val topRow = row()
                topRow.addView(
                    brandBadge(BrandCatalog.forModel(latest.model, aliasCfg, latest.vendor), sizeDp = 22, iconDp = 13, radiusDp = 6)
                )
                hGap(topRow, 8)
                val nameCol = column()
                nameCol.addView(label(code, 13f, p.textPrimary, bold = true, singleLine = true))
                gap(nameCol, 1)
                nameCol.addView(
                    label(
                        "当前 → ${BrandCatalog.formatModelName(latest.model, aliasCfg)}（${latest.from} 起）",
                        11.5f,
                        p.textSecondary,
                        singleLine = true,
                        tabular = true
                    )
                )
                topRow.addView(nameCol, stretch())
                hGap(topRow, 6)
                val countBadge = row().apply {
                    background = shape(p.accentSoft, 99)
                    setPadding(dp(7), dp(2), dp(5), dp(2))
                }
                countBadge.addView(label("${periods.size} 段", 10.5f, p.accent, bold = true, singleLine = true, tabular = true))
                hGap(countBadge, 2)
                countBadge.addView(
                    ImageView(this@SettingsActivity).apply {
                        setImageDrawable(
                            VectorIconDrawable(
                                if (isExpanded) UiIcon.CHEVRON_UP else UiIcon.CHEVRON_DOWN,
                                p.accent,
                                1.9f
                            )
                        )
                    },
                    LinearLayout.LayoutParams(dp(11), dp(11))
                )
                topRow.addView(countBadge)
                itemBox.addView(topRow)

                if (isExpanded) {
                    gap(itemBox, 8)
                    divider(itemBox)
                    gap(itemBox, 7)
                    periods.forEachIndexed { pIdx, period ->
                        if (pIdx > 0) gap(itemBox, 5)
                        val pRow = row()
                        val endHint = periods.getOrNull(pIdx + 1)?.from?.minusDays(1)?.toString() ?: "至今"
                        pRow.addView(
                            label("${period.from} ~ $endHint", 11.5f, p.textSecondary, singleLine = true, tabular = true),
                            stretch()
                        )
                        hGap(pRow, 8)
                        pRow.addView(
                            label(
                                BrandCatalog.formatModelName(period.model, aliasCfg),
                                12f,
                                if (pIdx == periods.lastIndex) p.accent else p.textPrimary,
                                bold = pIdx == periods.lastIndex,
                                singleLine = true
                            )
                        )
                        itemBox.addView(pRow)
                    }
                }
                rulesCard.addView(itemBox)
            }
        }
    }

    private fun UiComponents.renderModelPricing(body: LinearLayout, p: ThemePalette) {
        val enabled = uiPrefs.pricingFallbackEnabled
        val synced = uiPrefs.isUsingSyncedPricingCatalog()
        val catalog = uiPrefs.effectivePricingCatalog()
        val customPrices = uiPrefs.customModelPrices
        val aliasCfg = uiPrefs.modelAliasConfig
        val pricingRt = uiPrefs.pricingRuntime

        // 1. Master switch card
        val switchCard = card(body)
        switchCard.addView(label("未计价模型兜底补算", 15f, p.textPrimary, bold = true))
        gap(switchCard, 4)
        switchCard.addView(
            label(
                "Hub 已有费用原样保留；对未计价或部分未计价的记录，按归类后的模型官方单价补算（有四项拆分按精确构成算，仅总 Token 时按输入单价兜底），带 ~ 标记并计入总览 / 排行 / 设备总费用。",
                12f,
                p.textSecondary
            )
        )
        gap(switchCard, 12)
        addRuleToggleRow(
            parent = switchCard,
            title = "启用未计价模型费用补算",
            example = "关闭后立刻恢复纯 Hub 原始计费口径",
            checked = enabled,
            p = p
        ) { next ->
            uiPrefs.pricingFallbackEnabled = next
            if (next) ModelPricingClient.refreshAsync(this@SettingsActivity, force = false)
            render()
        }

        // 2. models.dev sync status card
        val syncCard = card(body)
        val sHead = row()
        sHead.addView(label("models.dev 在线价格表", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        sHead.addView(
            statusBadge(
                if (synced) "在线缓存" else "内置快照",
                if (synced) p.okColor else p.accent,
                if (synced) p.okBg else p.accentSoft
            )
        )
        syncCard.addView(sHead)
        gap(syncCard, 10)

        val infoBox = column().apply {
            background = shape(p.surfaceSubtle, 11)
            pad(this, 12, 10)
        }
        val r1 = row()
        r1.addView(label("收录规模", 12f, p.textSecondary, singleLine = true), stretch())
        r1.addView(label("${catalog.size} 个模型（优先取官方直连单价）", 12f, p.textPrimary, bold = true, singleLine = true, tabular = true))
        infoBox.addView(r1)
        val cachedTime = uiPrefs.pricingCachedTime
        if (cachedTime > 0L) {
            gap(infoBox, 6)
            val r2 = row()
            r2.addView(label("上次同步", 12f, p.textSecondary, singleLine = true), stretch())
            r2.addView(label(formatTimeLabel(cachedTime), 12f, p.textSecondary, singleLine = true, tabular = true))
            infoBox.addView(r2)
        }
        syncCard.addView(infoBox)

        val msgToShow = pricingMessage ?: uiPrefs.pricingLastError
        val msgErr = if (pricingMessage != null) pricingIsError else (uiPrefs.pricingLastError != null)
        if (!msgToShow.isNullOrBlank()) {
            gap(syncCard, 8)
            syncCard.addView(label(msgToShow, 12f, if (msgErr) p.errorColor else p.okColor, bold = true))
        }

        gap(syncCard, 12)
        syncCard.addView(
            primaryButton(if (refreshingPricing) "正在同步 models.dev…" else "立即同步 models.dev") {
                if (refreshingPricing) return@primaryButton
                refreshingPricing = true
                pricingMessage = null
                pricingIsError = false
                render()
                ModelPricingClient.refreshAsync(this@SettingsActivity, force = true) { result ->
                    runOnUiThread {
                        refreshingPricing = false
                        if (result.ok && result.catalog != null) {
                            pricingMessage = "同步成功：已缓存 ${result.catalog.size} 个模型单价"
                            pricingIsError = false
                        } else {
                            pricingMessage = result.error ?: "同步失败，请检查网络连接"
                            pricingIsError = true
                        }
                        render()
                    }
                }
            }.apply {
                isEnabled = !refreshingPricing
                alpha = if (refreshingPricing) 0.6f else 1f
            }
        )

        // 3. Custom Manual Price Overrides Card
        val customCard = card(body)
        customCard.addView(label("手动自定义单价（最高优先级）", 15f, p.textPrimary, bold = true))
        gap(customCard, 4)
        customCard.addView(label("可为 models.dev 未收录的模型补价，或覆盖官方单价（单位：USD / 百万 Token，填 0 表示免费）", 12f, p.textSecondary))

        if (customPrices.isNotEmpty()) {
            customPrices.entries.forEach { (modelName, price) ->
                gap(customCard, 9)
                val itemBox = column().apply {
                    background = shape(p.surfaceSubtle, 11, p.border, 1)
                    pad(this, 11, 9)
                }
                val topRow = row()
                topRow.addView(brandBadge(BrandCatalog.forModel(modelName, aliasCfg), sizeDp = 22, iconDp = 13, radiusDp = 6))
                hGap(topRow, 8)
                topRow.addView(label(BrandCatalog.formatModelName(modelName, aliasCfg), 13.5f, p.textPrimary, bold = true, singleLine = true), stretch())
                hGap(topRow, 6)
                val editBtn = label("编辑", 11.5f, p.accent, bold = true, singleLine = true).apply {
                    background = rippleShape(p.accentSoft, 7)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        customPriceModelDraft = modelName
                        customPriceInputDraft = formatRateInput(price.inputPerMillion)
                        customPriceOutputDraft = formatRateInput(price.outputPerMillion)
                        customPriceCacheReadDraft = price.cacheReadPerMillion?.let(::formatRateInput).orEmpty()
                        customPriceCacheWriteDraft = price.cacheWritePerMillion?.let(::formatRateInput).orEmpty()
                        customPriceFormError = null
                        render()
                    }
                }
                topRow.addView(editBtn)
                hGap(topRow, 6)
                val delBtn = label("删除", 11.5f, p.errorColor, bold = true, singleLine = true).apply {
                    background = rippleShape(p.errorBg, 7)
                    pad(this, 8, 4)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        val updated = LinkedHashMap(customPrices).apply { remove(modelName) }
                        uiPrefs.customModelPrices = updated
                        render()
                    }
                }
                topRow.addView(delBtn)
                itemBox.addView(topRow)
                gap(itemBox, 4)
                val detail = buildList {
                    add("输入 \$${formatRateInput(price.inputPerMillion)}")
                    add("输出 \$${formatRateInput(price.outputPerMillion)}")
                    price.cacheReadPerMillion?.let { add("缓存读 \$${formatRateInput(it)}") }
                    price.cacheWritePerMillion?.let { add("缓存写 \$${formatRateInput(it)}") }
                }.joinToString(" · ")
                itemBox.addView(label("$detail / 1M", 11.5f, p.textSecondary, singleLine = true, tabular = true))
                customCard.addView(itemBox)
            }
        }

        // Quick-pick known models to fill form fast
        val knownModels = collectKnownCanonicalModels(store.readDashboard(), readCachedHistory(), aliasCfg, uiPrefs.routeRuntime)
            .filterNot { it == BrandCatalog.OTHER_VENDOR_NAME || isPreservedRouteLabel(it) }
            .take(8)
        if (knownModels.isNotEmpty()) {
            gap(customCard, 12)
            customCard.addView(label("快速填入已知模型（点击自动带出当前参考单价）", 11.5f, p.textSecondary))
            gap(customCard, 6)
            knownModels.chunked(2).forEachIndexed { rIdx, pair ->
                if (rIdx > 0) gap(customCard, 6)
                val chipRow = row()
                pair.forEachIndexed { cIdx, modelName ->
                    if (cIdx > 0) hGap(chipRow, 6)
                    val formatted = BrandCatalog.formatModelName(modelName, aliasCfg)
                    val chip = label(formatted, 11.5f, p.textPrimary, singleLine = true).apply {
                        background = rippleShape(p.surfaceSubtle, 8, p.border, 1)
                        pad(this, 9, 6)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            customPriceModelDraft = modelName
                            val existing = pricingRt.lookup(modelName)
                            if (existing != null) {
                                customPriceInputDraft = formatRateInput(existing.inputPerMillion)
                                customPriceOutputDraft = formatRateInput(existing.outputPerMillion)
                                customPriceCacheReadDraft = existing.cacheReadPerMillion?.let(::formatRateInput).orEmpty()
                                customPriceCacheWriteDraft = existing.cacheWritePerMillion?.let(::formatRateInput).orEmpty()
                            } else {
                                customPriceInputDraft = ""
                                customPriceOutputDraft = ""
                                customPriceCacheReadDraft = ""
                                customPriceCacheWriteDraft = ""
                            }
                            customPriceFormError = null
                            render()
                        }
                    }
                    chipRow.addView(chip, stretch(1f))
                }
                if (pair.size == 1) {
                    hGap(chipRow, 6)
                    chipRow.addView(View(this@SettingsActivity), stretch(1f))
                }
                customCard.addView(chipRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }

        // Custom price form
        gap(customCard, 12)
        divider(customCard)
        gap(customCard, 10)
        customCard.addView(label("添加 / 覆盖模型单价（USD / 百万 Token）", 12.5f, p.textPrimary, bold = true))
        gap(customCard, 6)

        fun makeField(
            initial: String,
            hintText: String,
            numeric: Boolean,
            onChanged: (String) -> Unit
        ): EditText = EditText(this@SettingsActivity).apply {
            setText(initial)
            setSelection(text.length)
            hint = hintText
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 12.5f
            isSingleLine = true
            inputType = if (numeric) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_TEXT
            }
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surface, 9, p.border, 1)
            pad(this, 10, 8)
            minHeight = dp(40)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) { onChanged(s?.toString().orEmpty()) }
            })
        }

        val modelInput = makeField(customPriceModelDraft, "模型名（如 hy4-flash / glm-5.3）", false) {
            customPriceModelDraft = it
        }
        customPriceModelInputRef = modelInput
        customCard.addView(modelInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(customCard, 8)

        val rowInOut = row()
        val inInput = makeField(customPriceInputDraft, "输入单价（必填）", true) { customPriceInputDraft = it }
        val outInput = makeField(customPriceOutputDraft, "输出单价（必填）", true) { customPriceOutputDraft = it }
        customPriceInputRef = inInput
        customPriceOutputRef = outInput
        rowInOut.addView(inInput, stretch(1f))
        hGap(rowInOut, 8)
        rowInOut.addView(outInput, stretch(1f))
        customCard.addView(rowInOut)
        gap(customCard, 8)

        val rowCache = row()
        val crInput = makeField(customPriceCacheReadDraft, "缓存读（选填）", true) { customPriceCacheReadDraft = it }
        val cwInput = makeField(customPriceCacheWriteDraft, "缓存写（选填）", true) { customPriceCacheWriteDraft = it }
        customPriceCacheReadRef = crInput
        customPriceCacheWriteRef = cwInput
        rowCache.addView(crInput, stretch(1f))
        hGap(rowCache, 8)
        rowCache.addView(cwInput, stretch(1f))
        customCard.addView(rowCache)

        customPriceFormError?.let { err ->
            gap(customCard, 6)
            customCard.addView(label(err, 12f, p.errorColor, bold = true))
        }

        gap(customCard, 10)
        customCard.addView(
            secondaryButton("保存自定义单价") {
                val mName = modelInput.text?.toString()?.trim().orEmpty()
                val inp = inInput.text?.toString()?.trim()?.toDoubleOrNull()
                val outP = outInput.text?.toString()?.trim()?.toDoubleOrNull()
                val crRaw = crInput.text?.toString()?.trim().orEmpty()
                val cwRaw = cwInput.text?.toString()?.trim().orEmpty()
                val cr = if (crRaw.isEmpty()) null else crRaw.toDoubleOrNull()
                val cw = if (cwRaw.isEmpty()) null else cwRaw.toDoubleOrNull()
                when {
                    mName.isEmpty() -> customPriceFormError = "请输入模型名称"
                    inp == null || !inp.isFinite() || inp < 0.0 -> customPriceFormError = "请输入有效的非负输入单价"
                    outP == null || !outP.isFinite() || outP < 0.0 -> customPriceFormError = "请输入有效的非负输出单价"
                    crRaw.isNotEmpty() && (cr == null || !cr.isFinite() || cr < 0.0) -> customPriceFormError = "请输入有效的非负缓存读单价"
                    cwRaw.isNotEmpty() && (cw == null || !cw.isFinite() || cw < 0.0) -> customPriceFormError = "请输入有效的非负缓存写单价"
                    else -> {
                        modelInput.clearFocus()
                        inInput.clearFocus()
                        outInput.clearFocus()
                        crInput.clearFocus()
                        cwInput.clearFocus()
                        val updated = LinkedHashMap(customPrices)
                        // Replace any existing entry with matching normalized key
                        val normTarget = normalizePricingKey(mName)
                        updated.keys.filter { normalizePricingKey(it) == normTarget }.forEach { updated.remove(it) }
                        updated[mName] = ModelPrice(inp, outP, cr, cw, sourceProvider = "自定义")
                        uiPrefs.customModelPrices = updated
                        customPriceModelDraft = ""
                        customPriceInputDraft = ""
                        customPriceOutputDraft = ""
                        customPriceCacheReadDraft = ""
                        customPriceCacheWriteDraft = ""
                        customPriceFormError = null
                    }
                }
                render()
            }
        )
    }

    private fun formatDownloadProgressText(state: AppUpdateDownloadState.Downloading): String {
        val doneStr = AppUpdateCatalog.formatByteSize(state.downloadedBytes).ifEmpty { "0 KB" }
        val totalStr = AppUpdateCatalog.formatByteSize(state.totalBytes)
        val pct = state.progress?.let { "${(it * 100f).toInt()}%" }
        return if (totalStr.isNotEmpty() && pct != null) {
            "正在下载安装包… $doneStr / $totalStr（$pct）"
        } else {
            "正在下载安装包… 已接收 $doneStr"
        }
    }

    private fun attemptInstall(apkPath: String) {
        val result = AppUpdateClient.launchInstall(this, File(apkPath))
        when (result) {
            InstallLaunchResult.LAUNCHED -> {
                needsInstallPermissionPrompt = false
                pendingInstallApkPath = null
                updateStatusMessage = "已调起系统安装器"
                updateStatusIsError = false
            }
            InstallLaunchResult.PERMISSION_REQUIRED -> {
                needsInstallPermissionPrompt = true
                pendingInstallApkPath = apkPath
                updateStatusMessage = "请先在系统设置中允许本应用安装未知来源的更新包"
                updateStatusIsError = false
            }
            InstallLaunchResult.FILE_MISSING -> {
                needsInstallPermissionPrompt = false
                pendingInstallApkPath = null
                AppUpdateClient.resetDownloadState()
                updateStatusMessage = "缓存的安装包已失效，请重新下载"
                updateStatusIsError = true
            }
            InstallLaunchResult.ERROR -> {
                needsInstallPermissionPrompt = false
                pendingInstallApkPath = null
                updateStatusMessage = "无法拉起系统安装器，请尝试通过浏览器下载安装"
                updateStatusIsError = true
            }
        }
        render()
    }

    private fun UiComponents.renderAppUpdate(body: LinearLayout, p: ThemePalette) {
        val currentVer = AppUpdateClient.currentAppVersionName(this@SettingsActivity)
        val currentCode = AppUpdateClient.currentAppVersionCode(this@SettingsActivity)
        val cachedRelease = uiPrefs.cachedLatestRelease()
        val visibleRelease = cachedRelease?.takeIf { !it.isPrerelease || uiPrefs.includePrereleaseUpdates }
        val hasUpdate = visibleRelease?.isNewerThan(currentVer) == true
        val lastCheckTime = uiPrefs.updateLastCheckTime
        val downloadState = AppUpdateClient.downloadState.value
        val stateMatchesRelease = visibleRelease != null && when (downloadState) {
            is AppUpdateDownloadState.Downloading -> downloadState.versionTag == visibleRelease.tagName
            is AppUpdateDownloadState.Verifying -> downloadState.versionTag == visibleRelease.tagName
            is AppUpdateDownloadState.ReadyToInstall -> downloadState.versionTag == visibleRelease.tagName
            is AppUpdateDownloadState.Failed -> downloadState.versionTag == visibleRelease.tagName
            AppUpdateDownloadState.Idle -> false
        }

        if (!updateProxyDraftInitialized) {
            updateProxyDraft = uiPrefs.updateProxyUrl
            updateProxyDraftInitialized = true
        }

        // 1. Version status & manual check card
        val statusCard = card(body)
        val statusHead = row()
        statusHead.addView(label("版本信息", 15f, p.textPrimary, bold = true, singleLine = true), stretch())
        val badgeInfo = when {
            hasUpdate -> Triple("发现新版本", p.accent, p.accentSoft)
            lastCheckTime > 0L -> Triple("已是最新", p.okColor, p.okBg)
            else -> Triple("v$currentVer", p.textSecondary, p.surfaceSubtle)
        }
        statusHead.addView(statusBadge(badgeInfo.first, badgeInfo.second, badgeInfo.third))
        statusCard.addView(statusHead)
        gap(statusCard, 10)

        val infoBox = column().apply {
            background = shape(p.surfaceSubtle, 11)
            pad(this, 12, 10)
        }
        val r1 = row()
        r1.addView(label("当前版本", 12f, p.textSecondary, singleLine = true), stretch())
        val curText = if (currentCode > 0L) "v$currentVer（$currentCode）" else "v$currentVer"
        r1.addView(label(curText, 12f, p.textPrimary, bold = true, singleLine = true, tabular = true))
        infoBox.addView(r1)

        gap(infoBox, 6)
        val r2 = row()
        r2.addView(label("最新版本", 12f, p.textSecondary, singleLine = true), stretch())
        val latestText = when {
            visibleRelease != null -> visibleRelease.tagName
            lastCheckTime > 0L -> "暂无可用发布"
            else -> "尚未检查"
        }
        r2.addView(
            label(
                latestText,
                12f,
                if (hasUpdate) p.accent else p.textPrimary,
                bold = true,
                singleLine = true,
                tabular = true
            )
        )
        infoBox.addView(r2)

        if (lastCheckTime > 0L) {
            gap(infoBox, 6)
            val r3 = row()
            r3.addView(label("上次检查", 12f, p.textSecondary, singleLine = true), stretch())
            r3.addView(label(formatTimeLabel(lastCheckTime), 12f, p.textSecondary, singleLine = true, tabular = true))
            infoBox.addView(r3)
        }
        statusCard.addView(infoBox)

        val checkMsg = updateStatusMessage ?: uiPrefs.updateLastError
        val checkMsgIsErr = if (updateStatusMessage != null) updateStatusIsError else (uiPrefs.updateLastError != null)
        if (!checkMsg.isNullOrBlank()) {
            gap(statusCard, 8)
            statusCard.addView(
                label(checkMsg, 12f, if (checkMsgIsErr) p.errorColor else p.okColor)
            )
        }

        gap(statusCard, 12)
        val checkBtn = secondaryButton(if (checkingUpdate) "正在检查更新…" else "检查更新") {
            if (checkingUpdate) return@secondaryButton
            checkingUpdate = true
            updateStatusMessage = null
            updateStatusIsError = false
            needsInstallPermissionPrompt = false
            render()
            AppUpdateClient.checkAsync(this@SettingsActivity, force = true) { res ->
                runOnUiThread {
                    checkingUpdate = false
                    if (res.ok) {
                        val rel = res.release
                        if (rel != null && res.hasUpdate) {
                            if (uiPrefs.ignoredUpdateTag == rel.tagName) {
                                uiPrefs.ignoredUpdateTag = null
                            }
                            updateStatusMessage = "发现新版本 ${rel.tagName}"
                            updateStatusIsError = false
                        } else {
                            updateStatusMessage = "当前 v$currentVer 已是最新版本"
                            updateStatusIsError = false
                        }
                    } else {
                        updateStatusMessage = res.error ?: "检查更新失败"
                        updateStatusIsError = true
                    }
                    if (!isDestroyed && !isFinishing) render()
                }
            }
        }
        checkBtn.isEnabled = !checkingUpdate
        checkBtn.alpha = if (checkingUpdate) 0.65f else 1f
        statusCard.addView(checkBtn)

        // 2. Release details + Download & Install card
        if (visibleRelease != null && hasUpdate) {
            val relCard = card(body)
            val relHead = row()
            relHead.addView(
                label("新版本 ${visibleRelease.tagName}", 15.5f, p.textPrimary, bold = true, singleLine = true),
                stretch()
            )
            if (visibleRelease.isPrerelease) {
                relHead.addView(statusBadge("预发布", p.warnColor, p.warnBg))
                hGap(relHead, 6)
            }
            val sizeLabel = AppUpdateCatalog.formatByteSize(visibleRelease.apkSizeBytes)
            if (sizeLabel.isNotEmpty()) {
                relHead.addView(statusBadge(sizeLabel, p.textSecondary, p.surfaceSubtle))
            }
            relCard.addView(relHead)

            val metaParts = listOfNotNull(
                AppUpdateCatalog.formatPublishedDate(visibleRelease.publishedAt)?.let { "发布于 $it" },
                visibleRelease.apkName
            )
            if (metaParts.isNotEmpty()) {
                gap(relCard, 4)
                relCard.addView(label(metaParts.joinToString(" · "), 11.5f, p.textSecondary, singleLine = true))
            }

            val cleanedNotes = AppUpdateCatalog.cleanReleaseNotes(visibleRelease.notes)
            gap(relCard, 10)
            val notesBox = column().apply {
                background = shape(p.surfaceSubtle, 11)
                pad(this, 12, 10)
            }
            notesBox.addView(label("更新说明", 12f, p.textSecondary, bold = true))
            gap(notesBox, 5)
            notesBox.addView(
                label(
                    cleanedNotes.ifEmpty { "可在 GitHub Releases 页面查看本次完整变更记录。" },
                    12.5f,
                    p.textPrimary
                )
            )
            relCard.addView(notesBox)

            gap(relCard, 12)
            val activeState = if (stateMatchesRelease) downloadState else AppUpdateDownloadState.Idle
            val cachedFile = AppUpdateClient.cachedApkFile(this@SettingsActivity, visibleRelease)

            when (activeState) {
                is AppUpdateDownloadState.Downloading -> {
                    val bar = progressBar(activeState.progress ?: 0f, p.accent, p.surfaceSubtle, heightDp = 8)
                    val progText = label(formatDownloadProgressText(activeState), 12f, p.textSecondary, tabular = true)
                    updateProgressBarRef = bar
                    updateProgressTextRef = progText
                    relCard.addView(bar)
                    gap(relCard, 6)
                    relCard.addView(progText)
                    gap(relCard, 10)
                    relCard.addView(
                        secondaryButton("取消下载") {
                            AppUpdateClient.cancelDownload()
                            render()
                        }
                    )
                }
                is AppUpdateDownloadState.Verifying -> {
                    relCard.addView(progressBar(1f, p.accent, p.surfaceSubtle, heightDp = 8))
                    gap(relCard, 6)
                    relCard.addView(label("正在校验安装包完整性（SHA-256）…", 12f, p.accent, bold = true))
                }
                is AppUpdateDownloadState.ReadyToInstall -> {
                    val verifyNote = if (activeState.sha256Verified) {
                        "安装包已就绪 · SHA-256 校验通过"
                    } else {
                        "安装包已就绪 · 安装时将由系统校验签名"
                    }
                    relCard.addView(label(verifyNote, 12f, p.okColor, bold = true))
                    gap(relCard, 10)
                    relCard.addView(
                        primaryButton("立即安装 ${visibleRelease.tagName}") {
                            attemptInstall(activeState.apkPath)
                        }
                    )
                    gap(relCard, 8)
                    val subRow = row()
                    subRow.addView(
                        secondaryButton("重新下载") {
                            autoInstallTriggeredPath = null
                            needsInstallPermissionPrompt = false
                            AppUpdateClient.startDownload(this@SettingsActivity, visibleRelease, forceRedownload = true)
                        },
                        stretch()
                    )
                    hGap(subRow, 8)
                    subRow.addView(
                        secondaryButton("浏览器打开") {
                            AppUpdateClient.openUrlInBrowser(this@SettingsActivity, visibleRelease.htmlUrl)
                        },
                        stretch()
                    )
                    relCard.addView(subRow)
                }
                is AppUpdateDownloadState.Failed -> {
                    relCard.addView(label(activeState.error, 12f, p.errorColor))
                    gap(relCard, 10)
                    val btnRow = row()
                    btnRow.addView(
                        primaryButton("重试下载") {
                            autoInstallTriggeredPath = null
                            needsInstallPermissionPrompt = false
                            AppUpdateClient.startDownload(this@SettingsActivity, visibleRelease, forceRedownload = true)
                        },
                        stretch()
                    )
                    hGap(btnRow, 8)
                    btnRow.addView(
                        secondaryButton("浏览器打开") {
                            AppUpdateClient.openUrlInBrowser(this@SettingsActivity, visibleRelease.htmlUrl)
                        },
                        stretch()
                    )
                    relCard.addView(btnRow)
                }
                AppUpdateDownloadState.Idle -> {
                    val primaryText = when {
                        cachedFile.isFile && cachedFile.length() > 0L -> "验证并安装 ${visibleRelease.tagName}"
                        sizeLabel.isNotEmpty() -> "下载并安装（$sizeLabel）"
                        else -> "下载并安装 ${visibleRelease.tagName}"
                    }
                    relCard.addView(
                        primaryButton(primaryText) {
                            autoInstallTriggeredPath = null
                            needsInstallPermissionPrompt = false
                            updateStatusMessage = null
                            AppUpdateClient.startDownload(this@SettingsActivity, visibleRelease, forceRedownload = false)
                        }
                    )
                    gap(relCard, 8)
                    relCard.addView(
                        secondaryButton("在浏览器打开 Release 页面") {
                            AppUpdateClient.openUrlInBrowser(this@SettingsActivity, visibleRelease.htmlUrl)
                        }
                    )
                }
            }

            if (needsInstallPermissionPrompt) {
                gap(relCard, 10)
                val permBox = column().apply {
                    background = shape(p.warnBg, 11, p.warnColor, 1)
                    pad(this, 12, 10)
                }
                permBox.addView(label("需要授予「安装未知应用」权限", 13f, p.warnColor, bold = true))
                gap(permBox, 4)
                permBox.addView(
                    label(
                        "开启权限后返回本页面，将自动继续调起系统安装器完成覆盖升级。",
                        12f,
                        p.textSecondary
                    )
                )
                gap(permBox, 8)
                permBox.addView(
                    secondaryButton("前往系统设置开启权限") {
                        AppUpdateClient.openUnknownSourcesSettings(this@SettingsActivity)
                    }
                )
                relCard.addView(permBox)
            }
        }

        // 3. Compact entry to Update Preferences subpage
        val prefsSummary = listOf(
            if (uiPrefs.autoCheckUpdateEnabled) "自动检查" else "手动检查",
            if (uiPrefs.includePrereleaseUpdates) "含预发布" else "仅正式版",
            if (uiPrefs.updateProxyUrl.isNotEmpty()) "已配加速" else "直连 GitHub"
        ).joinToString(" · ")
        val prefEntry = card(body, hPadDp = 14, vPadDp = 13) {
            updateProxyMessage = null
            navigateTo(SettingsPage.APP_UPDATE_PREFS)
        }
        val prefRow = row()
        val prefTextCol = column()
        prefTextCol.addView(label("更新设置", 15f, p.textPrimary, bold = true, singleLine = true))
        gap(prefTextCol, 3)
        prefTextCol.addView(label(prefsSummary, 12f, p.textSecondary, singleLine = true))
        prefRow.addView(prefTextCol, stretch())
        hGap(prefRow, 8)
        prefRow.addView(
            ImageView(this@SettingsActivity).apply {
                setImageDrawable(VectorIconDrawable(UiIcon.CHEVRON_RIGHT, p.textSecondary, 1.9f))
            },
            LinearLayout.LayoutParams(dp(16), dp(16))
        )
        prefEntry.addView(prefRow)

        // Subtle external link to GitHub Releases
        body.addView(
            label("在浏览器查看 GitHub Releases", 12.5f, p.accent, bold = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                background = rippleShape(android.graphics.Color.TRANSPARENT, 10)
                pad(this, 12, 10)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    AppUpdateClient.openUrlInBrowser(this@SettingsActivity, DEFAULT_RELEASES_PAGE_URL)
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun UiComponents.renderAppUpdatePrefs(body: LinearLayout, p: ThemePalette) {
        if (!updateProxyDraftInitialized) {
            updateProxyDraft = uiPrefs.updateProxyUrl
            updateProxyDraftInitialized = true
        }

        // 1. Check strategy card
        val strategyCard = card(body)
        strategyCard.addView(label("检查策略", 15f, p.textPrimary, bold = true))
        gap(strategyCard, 10)
        addRuleToggleRow(
            parent = strategyCard,
            title = "启动时自动检查更新",
            example = "每 24 小时最多静默检查一次，发现新版本时在总览页顶部轻提示",
            checked = uiPrefs.autoCheckUpdateEnabled,
            p = p
        ) { next ->
            uiPrefs.autoCheckUpdateEnabled = next
            render()
        }
        gap(strategyCard, 10)
        divider(strategyCard)
        gap(strategyCard, 10)
        addRuleToggleRow(
            parent = strategyCard,
            title = "包含预发布版本（Pre-release）",
            example = "开启后可提前接收 -beta / -rc 测试版更新",
            checked = uiPrefs.includePrereleaseUpdates,
            p = p
        ) { next ->
            uiPrefs.includePrereleaseUpdates = next
            updateStatusMessage = null
            render()
        }

        // 2. Download network mirror card
        val netCard = card(body)
        netCard.addView(label("下载加速", 15f, p.textPrimary, bold = true))
        gap(netCard, 4)
        netCard.addView(
            label(
                "默认留空直连 GitHub Releases；如直连下载较慢，可填写加速前缀（例如 https://ghfast.top/），仅作用于安装包下载。",
                12f,
                p.textSecondary
            )
        )
        gap(netCard, 10)
        val proxyInput = EditText(this@SettingsActivity).apply {
            setText(updateProxyDraft)
            setSelection(text.length)
            hint = "留空则直连 GitHub"
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            textSize = 12.5f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = shape(p.surface, 9, p.border, 1)
            pad(this, 10, 9)
            minHeight = dp(42)
        }
        updateProxyInputRef = proxyInput
        proxyInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateProxyDraft = s?.toString().orEmpty()
            }
        })
        netCard.addView(
            proxyInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        if (!updateProxyMessage.isNullOrBlank()) {
            gap(netCard, 6)
            netCard.addView(
                label(updateProxyMessage!!, 12f, if (updateProxyIsError) p.errorColor else p.okColor)
            )
        }
        gap(netCard, 10)
        val proxyRow = row()
        proxyRow.addView(
            secondaryButton("保存前缀") {
                val raw = proxyInput.text?.toString()?.trim().orEmpty()
                if (raw.isEmpty()) {
                    proxyInput.clearFocus()
                    uiPrefs.updateProxyUrl = ""
                    updateProxyDraft = ""
                    updateProxyMessage = "已恢复直连 GitHub"
                    updateProxyIsError = false
                } else {
                    val normalized = AppUpdateCatalog.normalizeProxyPrefix(raw)
                    if (normalized == null) {
                        updateProxyMessage = "前缀格式无效，请输入 http:// 或 https:// 地址"
                        updateProxyIsError = true
                    } else {
                        proxyInput.clearFocus()
                        uiPrefs.updateProxyUrl = normalized
                        updateProxyDraft = normalized
                        updateProxyMessage = "已保存加速前缀"
                        updateProxyIsError = false
                    }
                }
                render()
            },
            stretch()
        )
        if (uiPrefs.updateProxyUrl.isNotEmpty() || updateProxyDraft.isNotBlank()) {
            hGap(proxyRow, 8)
            proxyRow.addView(
                secondaryButton("清空") {
                    proxyInput.clearFocus()
                    uiPrefs.updateProxyUrl = ""
                    updateProxyDraft = ""
                    updateProxyMessage = "已清空加速前缀，恢复直连"
                    updateProxyIsError = false
                    render()
                },
                stretch(0.6f)
            )
        }
        netCard.addView(proxyRow)
    }

    companion object {
        const val EXTRA_INITIAL_SECTION = "initial_section"
        const val SECTION_HUB = "hub"
        const val SECTION_ROUTE_MAP = "route_map"
        const val SECTION_MODEL_PRICING = "model_pricing"
        const val SECTION_APP_UPDATE = "app_update"
    }
}

private class ThemeDotView(
    context: android.content.Context,
    private val primary: Int,
    private val secondary: Int,
    private val borderColor: Int
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * resources.displayMetrics.density
        color = borderColor
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = stroke.strokeWidth
        rect.set(pad, pad, width - pad, height - pad)
        paint.color = primary
        canvas.drawArc(rect, 135f, 180f, true, paint)
        paint.color = secondary
        canvas.drawArc(rect, -45f, 180f, true, paint)
        canvas.drawOval(rect, stroke)
    }
}
