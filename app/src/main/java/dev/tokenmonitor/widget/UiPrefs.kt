package dev.tokenmonitor.widget

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class UiPrefsSnapshot(
    val themeId: ThemeId,
    val compactNumbers: Boolean,
    val widgetTheme: WidgetThemeMode,
    val widgetTranslucent: Boolean,
    val widgetAlignSingleRow: Boolean = false,
    val currency: CurrencyConfig = CurrencyConfig.USD_DEFAULT,
    val widgetPeriods: List<OverviewPeriod> = listOf(OverviewPeriod.TODAY, OverviewPeriod.MONTH)
) {
    val resolvedWidgetTheme: ThemeId get() = resolveWidgetTheme(themeId, widgetTheme)
}

internal class UiPrefs(context: Context) {
    private val appContext: Context = context.applicationContext
    val prefs: SharedPreferences = appContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    var themeId: ThemeId
        get() = ThemeId.fromKey(prefs.getString("theme", null))
        set(value) { prefs.edit().putString("theme", value.key).apply() }

    var compactNumbers: Boolean
        get() = prefs.getBoolean("compact_numbers", false)
        set(value) { prefs.edit().putBoolean("compact_numbers", value).apply() }

    var widgetTheme: WidgetThemeMode
        get() = WidgetThemeMode.fromKey(prefs.getString("widget_theme", null))
        set(value) { prefs.edit().putString("widget_theme", value.key).apply() }

    var widgetTranslucent: Boolean
        get() = prefs.getBoolean("widget_translucent", false)
        set(value) { prefs.edit().putBoolean("widget_translucent", value).apply() }

    var widgetAlignSingleRow: Boolean
        get() = prefs.getBoolean("widget_align_single_row", false)
        set(value) { prefs.edit().putBoolean("widget_align_single_row", value).apply() }

    var currencyMode: CurrencyMode
        get() = CurrencyMode.fromKey(prefs.getString("currency_mode", null))
        set(value) { prefs.edit().putString("currency_mode", value.key).apply() }

    val cachedCnyRate: Double?
        get() = prefs.getString("cny_rate_cached", null)?.let(::parseValidCnyRate)

    val cachedCnyRateTime: Long
        get() = prefs.getLong("cny_rate_cached_time", 0L)

    fun saveCachedCnyRate(rate: Double, timestampMillis: Long) {
        if (rate in MIN_VALID_CNY_RATE..MAX_VALID_CNY_RATE) {
            prefs.edit()
                .putString("cny_rate_cached", rate.toString())
                .putLong("cny_rate_cached_time", timestampMillis)
                .apply()
        }
    }

    var manualCnyRate: Double?
        get() = prefs.getString("cny_rate_manual", null)?.let(::parseValidCnyRate)
        set(value) {
            val edit = prefs.edit()
            if (value == null) edit.remove("cny_rate_manual")
            else edit.putString("cny_rate_manual", value.toString())
            edit.apply()
        }

    val currencyConfig: CurrencyConfig
        get() = CurrencyConfig(
            mode = currencyMode,
            cnyRate = resolveEffectiveCnyRate(manualCnyRate, cachedCnyRate)
        )

    var trendChartStyle: TrendChartStyle
        get() = TrendChartStyle.fromKey(prefs.getString("trend_chart_style", null))
        set(value) { prefs.edit().putString("trend_chart_style", value.key).apply() }

    var enabledPeriods: List<OverviewPeriod>
        get() {
            val raw = prefs.getString("enabled_periods", null) ?: return OverviewPeriod.entries.toList()
            val tokens = raw.split(',').filter { it.isNotBlank() }
            return sanitizeEnabledPeriods(tokens)
        }
        set(value) {
            val sanitized = sanitizeEnabledPeriods(value.map { it.name })
            prefs.edit().putString("enabled_periods", sanitized.joinToString(",") { it.name }).apply()
        }

    var enabledTabs: List<AppTab>
        get() {
            val raw = prefs.getString("enabled_tabs", null) ?: return AppTab.entries.toList()
            val tokens = raw.split(',').filter { it.isNotBlank() }
            return sanitizeEnabledTabs(tokens)
        }
        set(value) {
            val sanitized = sanitizeEnabledTabs(value.map { it.key })
            prefs.edit().putString("enabled_tabs", sanitized.joinToString(",") { it.key }).apply()
        }

    var widgetPeriods: List<OverviewPeriod>
        get() {
            val raw = prefs.getString("widget_periods", null) ?: return listOf(OverviewPeriod.TODAY, OverviewPeriod.MONTH)
            val tokens = raw.split(',').filter { it.isNotBlank() }
            return sanitizeWidgetPeriods(tokens)
        }
        set(value) {
            val sanitized = sanitizeWidgetPeriods(value.map { it.name })
            prefs.edit().putString("widget_periods", sanitized.joinToString(",") { it.name }).apply()
        }

    var modelAliasConfig: ModelAliasConfig
        get() {
            val parsed = ModelAliasConfig.parse(prefs.getString("model_alias_config", null))
            val seededRaw = prefs.getString("seeded_builtin_merge_groups", null)
            val seeded = seededRaw?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty()
            val (mergedGroups, nextSeeded) = ModelAliasConfig.seedBuiltinGroups(parsed.groups, seeded)
            if (nextSeeded != seeded) {
                val updated = if (mergedGroups != parsed.groups) parsed.copy(groups = mergedGroups) else parsed
                val edit = prefs.edit()
                    .putString("seeded_builtin_merge_groups", nextSeeded.joinToString(","))
                if (mergedGroups != parsed.groups || !prefs.contains("model_alias_config")) {
                    edit.putString("model_alias_config", updated.encode())
                }
                edit.apply()
                return updated
            }
            return parsed
        }
        set(value) {
            val allBuiltinIds = ModelAliasConfig.BUILTIN_GROUPS.map { it.id }.toSet()
            prefs.edit()
                .putString("model_alias_config", value.encode())
                .putString("seeded_builtin_merge_groups", allBuiltinIds.joinToString(","))
                .apply()
        }

    var routeMapEnabled: Boolean
        get() = prefs.getBoolean("route_map_enabled", true)
        set(value) { prefs.edit().putBoolean("route_map_enabled", value).apply() }

    var routeMapStrictMode: Boolean
        get() = prefs.getBoolean("route_map_strict_mode", false)
        set(value) { prefs.edit().putBoolean("route_map_strict_mode", value).apply() }

    var routeMapUrl: String
        get() = prefs.getString("route_map_url", null)?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_ROUTE_MAP_URL
        set(value) {
            val clean = value.trim()
            val edit = prefs.edit()
            if (clean.isEmpty() || clean == DEFAULT_ROUTE_MAP_URL) {
                edit.remove("route_map_url")
            } else {
                edit.putString("route_map_url", clean)
            }
            edit.apply()
        }

    var routeMapStaleDays: Int
        get() = prefs.getInt("route_map_stale_days", DEFAULT_ROUTE_MAP_STALE_DAYS)
        set(value) { prefs.edit().putInt("route_map_stale_days", value.coerceAtLeast(0)).apply() }

    val routeMapCachedJson: String?
        get() = prefs.getString("route_map_cached_json", null)?.takeIf { it.isNotBlank() }

    val routeMapCachedTime: Long
        get() = prefs.getLong("route_map_cached_time", 0L)

    val routeMapLastSourceLabel: String?
        get() = prefs.getString("route_map_last_source", null)?.takeIf { it.isNotBlank() }

    val routeMapLastError: String?
        get() = prefs.getString("route_map_last_error", null)?.takeIf { it.isNotBlank() }

    val routeMapSnoozeUntil: Long
        get() = prefs.getLong("route_map_snooze_until", 0L)

    fun snoozeRouteMapBanner(nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("route_map_snooze_until", nowMillis + ROUTE_MAP_SNOOZE_MS).apply()
    }

    fun isRouteMapBannerSnoozed(nowMillis: Long = System.currentTimeMillis()): Boolean =
        routeMapSnoozeUntil > nowMillis

    fun saveCachedRouteMap(json: String, timestampMillis: Long, sourceLabel: String?) {
        prefs.edit()
            .putString("route_map_cached_json", json)
            .putLong("route_map_cached_time", timestampMillis)
            .putString("route_map_last_source", sourceLabel ?: "")
            .remove("route_map_last_error")
            .remove("route_map_snooze_until")
            .apply()
    }

    fun recordRouteMapError(error: String) {
        prefs.edit().putString("route_map_last_error", error).apply()
    }

    fun clearCachedRouteMap() {
        prefs.edit()
            .remove("route_map_cached_json")
            .remove("route_map_cached_time")
            .remove("route_map_last_source")
            .remove("route_map_last_error")
            .apply()
    }

    fun effectiveRouteCatalog(): ModelRouteCatalog {
        val cached = routeMapCachedJson?.let { runCatching { ModelRouteCatalog.parse(it) }.getOrNull() }
        val builtin = ModelRouteCatalog.BUILTIN
        if (cached == null) return builtin
        // If using default URL and the bundled snapshot is strictly newer than an older cached file, prefer built-in
        val usingDefault = routeMapUrl == DEFAULT_ROUTE_MAP_URL
        if (usingDefault && builtin.verifiedThrough != null &&
            (cached.verifiedThrough == null || builtin.verifiedThrough.isAfter(cached.verifiedThrough))
        ) {
            return builtin
        }
        return cached
    }

    fun isUsingCachedRouteCatalog(): Boolean {
        val cached = routeMapCachedJson?.let { runCatching { ModelRouteCatalog.parse(it) }.getOrNull() } ?: return false
        val builtin = ModelRouteCatalog.BUILTIN
        val usingDefault = routeMapUrl == DEFAULT_ROUTE_MAP_URL
        if (usingDefault && builtin.verifiedThrough != null &&
            (cached.verifiedThrough == null || builtin.verifiedThrough.isAfter(cached.verifiedThrough))
        ) {
            return false
        }
        return true
    }

    val routeRuntime: ModelRouteRuntime
        get() = ModelRouteRuntime(
            enabled = routeMapEnabled,
            strictMode = routeMapStrictMode,
            catalog = effectiveRouteCatalog()
        )

    var pricingFallbackEnabled: Boolean
        get() = prefs.getBoolean("pricing_fallback_enabled", true)
        set(value) { prefs.edit().putBoolean("pricing_fallback_enabled", value).apply() }

    val pricingCachedTime: Long
        get() = prefs.getLong("pricing_cached_time", 0L)

    val pricingCachedCount: Int
        get() = prefs.getInt("pricing_cached_count", 0)

    val pricingLastError: String?
        get() = prefs.getString("pricing_last_error", null)?.takeIf { it.isNotBlank() }

    var customModelPrices: Map<String, ModelPrice>
        get() = ModelPricingRuntime.parseCustomPrices(prefs.getString("custom_model_prices", null))
        set(value) { prefs.edit().putString("custom_model_prices", ModelPricingRuntime.encodeCustomPrices(value)).apply() }

    fun savePricingSyncMetadata(timestampMillis: Long, modelCount: Int) {
        prefs.edit()
            .putLong("pricing_cached_time", timestampMillis)
            .putInt("pricing_cached_count", modelCount)
            .remove("pricing_last_error")
            .apply()
    }

    fun recordPricingError(error: String) {
        prefs.edit().putString("pricing_last_error", error).apply()
    }

    fun effectivePricingCatalog(): ModelPricingCatalog =
        ModelPricingClient.loadCachedCatalog(appContext, pricingCachedTime) ?: ModelPricingCatalog.BUILTIN

    fun isUsingSyncedPricingCatalog(): Boolean =
        ModelPricingClient.loadCachedCatalog(appContext, pricingCachedTime) != null

    val pricingRuntime: ModelPricingRuntime
        get() = ModelPricingRuntime(
            enabled = pricingFallbackEnabled,
            catalog = effectivePricingCatalog(),
            customPrices = customModelPrices
        )

    var autoCheckUpdateEnabled: Boolean
        get() = prefs.getBoolean("update_auto_check_enabled", true)
        set(value) { prefs.edit().putBoolean("update_auto_check_enabled", value).apply() }

    var includePrereleaseUpdates: Boolean
        get() = prefs.getBoolean("update_include_prerelease", false)
        set(value) { prefs.edit().putBoolean("update_include_prerelease", value).apply() }

    var updateProxyUrl: String
        get() = prefs.getString("update_proxy_url", null)?.trim().orEmpty()
        set(value) {
            val clean = value.trim()
            val edit = prefs.edit()
            if (clean.isEmpty()) edit.remove("update_proxy_url")
            else edit.putString("update_proxy_url", clean)
            edit.apply()
        }

    val updateLastCheckTime: Long
        get() = prefs.getLong("update_last_check_time", 0L)

    val updateLastError: String?
        get() = prefs.getString("update_last_error", null)?.takeIf { it.isNotBlank() }

    var ignoredUpdateTag: String?
        get() = prefs.getString("update_ignored_tag", null)?.takeIf { it.isNotBlank() }
        set(value) {
            val edit = prefs.edit()
            if (value.isNullOrBlank()) edit.remove("update_ignored_tag")
            else edit.putString("update_ignored_tag", value.trim())
            edit.apply()
        }

    fun cachedLatestRelease(): AppReleaseInfo? =
        AppReleaseInfo.parseCached(prefs.getString("update_cached_release_json", null))

    fun saveUpdateCheckResult(release: AppReleaseInfo?, timestampMillis: Long) {
        val edit = prefs.edit()
            .putLong("update_last_check_time", timestampMillis)
            .remove("update_last_error")
        if (release != null) {
            edit.putString("update_cached_release_json", release.encode())
        } else {
            edit.remove("update_cached_release_json")
        }
        edit.apply()
    }

    fun recordUpdateError(error: String) {
        prefs.edit().putString("update_last_error", error).apply()
    }

    fun availableUpdate(currentVersionName: String): AppReleaseInfo? {
        val latest = cachedLatestRelease() ?: return null
        if (latest.isPrerelease && !includePrereleaseUpdates) return null
        return latest.takeIf { it.isNewerThan(currentVersionName) }
    }

    fun shouldShowUpdateBanner(currentVersionName: String): AppReleaseInfo? {
        val update = availableUpdate(currentVersionName) ?: return null
        return update.takeIf { ignoredUpdateTag != it.tagName }
    }

    val palette: ThemePalette get() = AppThemes.of(themeId)

    fun readSnapshot(): UiPrefsSnapshot = UiPrefsSnapshot(
        themeId = themeId,
        compactNumbers = compactNumbers,
        widgetTheme = widgetTheme,
        widgetTranslucent = widgetTranslucent,
        widgetAlignSingleRow = widgetAlignSingleRow,
        currency = currencyConfig,
        widgetPeriods = widgetPeriods
    )

    fun changes(): Flow<UiPrefsSnapshot> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(readSnapshot()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(readSnapshot())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()
}
