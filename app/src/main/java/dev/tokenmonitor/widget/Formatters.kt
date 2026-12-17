package dev.tokenmonitor.widget

import org.json.JSONObject
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal fun formatTokens(value: Long?, compact: Boolean = false): String {
    if (value == null) return "—"
    if (!compact || abs(value) < 1_000L) {
        return NumberFormat.getIntegerInstance(Locale.US).format(value)
    }
    val d = value.toDouble()
    return when {
        abs(value) >= 1_000_000_000L -> compactUnit(d / 1_000_000_000.0, "B")
        abs(value) >= 1_000_000L -> compactUnit(d / 1_000_000.0, "M")
        else -> compactUnit(d / 1_000.0, "K")
    }
}

private fun compactUnit(scaled: Double, suffix: String): String {
    val pattern = when {
        abs(scaled) >= 100.0 -> "%.1f"
        abs(scaled) >= 10.0 -> "%.1f"
        else -> "%.2f"
    }
    val formatted = String.format(Locale.US, pattern, scaled).trimEnd('0').trimEnd('.')
    return "$formatted$suffix"
}

internal fun formatMoney(
    valueUsd: Double?,
    currency: CurrencyConfig = CurrencyConfig.USD_DEFAULT
): String = valueUsd?.let { raw ->
    val converted = currency.convertFromUsd(raw)
    if (currency.mode == CurrencyMode.USD) {
        val format = NumberFormat.getCurrencyInstance(Locale.US)
        if (converted > 0 && converted < 0.01) format.maximumFractionDigits = 5
        format.format(converted)
    } else {
        val absVal = abs(converted)
        val num = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = if (absVal > 0 && absVal < 0.01) 4 else 2
        }.format(absVal)
        if (converted < 0) "-${currency.mode.symbol}$num" else "${currency.mode.symbol}$num"
    }
} ?: "—"

internal fun formatDecimal(value: Double): String = NumberFormat.getNumberInstance(Locale.CHINA).apply {
    maximumFractionDigits = 2
}.format(value)

internal fun formatShare(part: Double?, total: Double?): String? {
    if (part == null || total == null || total <= 0.0 || part < 0.0) return null
    val pct = (part / total * 100.0).coerceIn(0.0, 100.0)
    return if (pct >= 99.95) "100%"
    else if (pct > 0.0 && pct < 0.1) "<0.1%"
    else String.format(Locale.US, "%.1f%%", pct)
}

internal fun shareRatio(part: Double?, total: Double?): Float {
    if (part == null || total == null || total <= 0.0 || part <= 0.0) return 0f
    return (part / total).toFloat().coerceIn(0f, 1f)
}

internal fun formatTimeLabel(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
        .withZone(zone)
        .format(Instant.ofEpochMilli(millis))

internal fun formatIsoTime(raw: String?, zone: ZoneId = ZoneId.systemDefault()): String? = raw?.let {
    runCatching { formatTimeLabel(Instant.parse(it).toEpochMilli(), zone) }.getOrNull()
}

internal fun formatResetHint(
    raw: String?,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): String? {
    val instant = raw?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val targetMillis = instant.toEpochMilli()
    val diffMillis = targetMillis - nowMillis
    val dateTime = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(zone).format(instant)
    val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA).withZone(zone).format(instant)
    if (diffMillis <= 0L || diffMillis >= 24L * 60L * 60L * 1000L) {
        return "$dateTime 重置"
    }
    val totalMinutes = (diffMillis / 60_000.0).roundToLong().coerceAtLeast(1L)
    if (totalMinutes < 60L) {
        return "$hm 重置 · 约 $totalMinutes 分钟后"
    }
    val hours = totalMinutes / 60L
    val remMinutes = totalMinutes % 60L
    return if (remMinutes == 0L) "$hm 重置 · 约 $hours 小时后"
    else "$hm 重置 · 约 $hours 小时 $remMinutes 分后"
}

internal fun translateAccountStatus(raw: String?): String? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when (clean.lowercase(Locale.ROOT)) {
        "ok" -> "已上报"
        "notconfigured", "not_configured", "unconfigured" -> "未配置"
        "unavailable" -> "暂不可用"
        "error" -> "读取异常"
        "expired", "unauthorized" -> "认证失效"
        else -> clean
    }
}

internal fun translateWindowKind(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
    "session" -> "会话额度"
    "weekly" -> "每周额度"
    "daily" -> "每日额度"
    "monthly" -> "每月额度"
    else -> raw?.takeIf { it.isNotBlank() } ?: "额度"
}

internal fun windowRemainingRatio(window: JSONObject): Float? {
    window.amount("remainingPercent")?.takeIf { it <= 100.0 }?.let {
        return (it / 100.0).toFloat().coerceIn(0f, 1f)
    }
    window.amount("usedPercent")?.takeIf { it <= 100.0 }?.let {
        return ((100.0 - it) / 100.0).toFloat().coerceIn(0f, 1f)
    }
    val rem = window.amount("remaining")
    val lim = window.amount("limit")
    if (rem != null && lim != null && lim > 0.0) {
        return (rem / lim).toFloat().coerceIn(0f, 1f)
    }
    return null
}

internal enum class AccountSeverity { OK, WARN, ERROR, MUTED }

internal fun accountStatusSeverity(rawStatus: String?, stale: Boolean): AccountSeverity {
    if (stale) return AccountSeverity.WARN
    return when (rawStatus?.trim()?.lowercase(Locale.ROOT)) {
        "ok" -> AccountSeverity.OK
        "unavailable" -> AccountSeverity.WARN
        "error", "expired", "unauthorized" -> AccountSeverity.ERROR
        "notconfigured", "not_configured", "unconfigured" -> AccountSeverity.MUTED
        else -> AccountSeverity.MUTED
    }
}

internal data class AccountDisplay(
    val title: String,
    val provider: String,
    val rawStatus: String?,
    val statusText: String?,
    val severity: AccountSeverity,
    val planLabel: String?,
    val stale: Boolean,
    val updatedAt: String?,
    val windows: List<JSONObject>,
    val minRemainingRatio: Float?
)

internal data class AccountGroups(
    val active: List<AccountDisplay>,
    val inactive: List<AccountDisplay>
)

internal fun partitionAccounts(accounts: List<JSONObject>): AccountGroups {
    // Count unnamed accounts per provider so single unnamed providers don't get "账号 N"
    val unnamedCounts = mutableMapOf<String, Int>()
    for (account in accounts) {
        val label = account.label("accountLabel") ?: account.label("accountName")
        if (label == null) {
            val providerKey = account.label("provider")?.lowercase(Locale.ROOT) ?: ""
            unnamedCounts[providerKey] = (unnamedCounts[providerKey] ?: 0) + 1
        }
    }
    val unnamedSeen = mutableMapOf<String, Int>()
    val active = mutableListOf<AccountDisplay>()
    val inactive = mutableListOf<AccountDisplay>()

    for (account in accounts) {
        val provider = account.label("provider")
        val providerKey = provider?.lowercase(Locale.ROOT) ?: ""
        val rawLabel = account.label("accountLabel") ?: account.label("accountName")
        val title = when {
            rawLabel != null && provider != null && rawLabel.equals(provider, ignoreCase = true) -> provider
            rawLabel != null && provider != null -> "$provider · $rawLabel"
            rawLabel != null -> rawLabel
            else -> {
                val count = unnamedCounts[providerKey] ?: 1
                val seq = (unnamedSeen[providerKey] ?: 0) + 1
                unnamedSeen[providerKey] = seq
                when {
                    provider != null && count == 1 -> provider
                    provider != null -> "$provider · 账号 $seq"
                    count == 1 -> "未命名账号"
                    else -> "账号 $seq"
                }
            }
        }
        val rawStatus = account.label("status")
        val stale = account.opt("stale") == true
        val windows = account.objects("windows")
        val minRatio = windows.mapNotNull(::windowRemainingRatio).minOrNull()
        val item = AccountDisplay(
            title = title,
            provider = provider.orEmpty(),
            rawStatus = rawStatus,
            statusText = translateAccountStatus(rawStatus),
            severity = accountStatusSeverity(rawStatus, stale),
            planLabel = account.label("planLabel"),
            stale = stale,
            updatedAt = account.label("updatedAt"),
            windows = windows,
            minRemainingRatio = minRatio
        )
        if (windows.isNotEmpty()) active.add(item) else inactive.add(item)
    }

    val sortedActive = active.sortedWith(
        compareBy<AccountDisplay> { it.minRemainingRatio ?: Float.MAX_VALUE }
            .thenBy { it.provider.lowercase(Locale.ROOT) }
            .thenBy { it.title.lowercase(Locale.ROOT) }
    )
    val sortedInactive = inactive.sortedWith(
        compareBy<AccountDisplay> { inactivePriority(it.rawStatus, it.stale) }
            .thenBy { it.provider.lowercase(Locale.ROOT) }
            .thenBy { it.title.lowercase(Locale.ROOT) }
    )
    return AccountGroups(sortedActive, sortedInactive)
}

private fun inactivePriority(rawStatus: String?, stale: Boolean): Int {
    if (stale) return 1
    return when (rawStatus?.trim()?.lowercase(Locale.ROOT)) {
        "error", "expired", "unauthorized" -> 0
        "unavailable" -> 1
        "ok" -> 2
        "notconfigured", "not_configured", "unconfigured" -> 3
        else -> 2
    }
}

internal data class HistorySummary(
    val total: Double?,
    val totalCost: Double?,
    val activeDays: Int,
    val dailyAverage: Double?,
    val peakIndex: Int,
    val defaultSelectedIndex: Int
)

internal fun summarizeHistory(days: List<HistoryDay>, byCost: Boolean): HistorySummary {
    var total = 0.0
    var hasPrimary = false
    var costSum = 0.0
    var hasCost = false
    var activeDays = 0
    var peakIndex = -1
    var peakValue = -1.0
    var lastActive = -1

    days.forEachIndexed { idx, day ->
        day.cost?.let { costSum += it; hasCost = true }
        val v = if (byCost) day.cost else day.tokens?.toDouble()
        if (v != null) {
            hasPrimary = true
            total += v
            activeDays++
            lastActive = idx
            if (v > peakValue) {
                peakValue = v
                peakIndex = idx
            }
        }
    }

    return HistorySummary(
        total = if (hasPrimary) total else null,
        totalCost = if (hasCost) costSum else null,
        activeDays = activeDays,
        dailyAverage = if (activeDays > 0) total / activeDays else null,
        peakIndex = peakIndex,
        defaultSelectedIndex = lastActive
    )
}

internal const val DEVICE_OFFLINE_THRESHOLD_MS = 60L * 60L * 1000L

internal enum class DeviceStatus {
    ONLINE,
    DELAYED,
    OFFLINE,
    UNKNOWN
}

internal fun classifyDeviceStatus(
    device: JSONObject,
    referenceMillis: Long = System.currentTimeMillis()
): DeviceStatus {
    val receivedMillis = device.label("receivedAt")
        ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
    val ageMillis = receivedMillis?.let { referenceMillis - it }
    if (ageMillis != null && ageMillis >= DEVICE_OFFLINE_THRESHOLD_MS) {
        return DeviceStatus.OFFLINE
    }
    return when (device.opt("stale")) {
        true -> DeviceStatus.DELAYED
        false -> DeviceStatus.ONLINE
        else -> if (ageMillis != null && ageMillis >= 0L) DeviceStatus.ONLINE else DeviceStatus.UNKNOWN
    }
}

internal fun formatDeviceSummary(
    devices: List<JSONObject>,
    referenceMillis: Long = System.currentTimeMillis()
): String {
    if (devices.isEmpty()) return "等待设备上报"
    var online = 0
    var delayed = 0
    var offline = 0
    for (device in devices) {
        when (classifyDeviceStatus(device, referenceMillis)) {
            DeviceStatus.ONLINE -> online++
            DeviceStatus.DELAYED -> delayed++
            DeviceStatus.OFFLINE -> offline++
            DeviceStatus.UNKNOWN -> Unit
        }
    }
    if (delayed == 0 && offline == 0) return "${devices.size} 台设备在线"
    if (online == 0 && delayed == 0 && offline > 0) return "$offline 台设备离线"
    val parts = buildList {
        if (online > 0) add("$online 台在线")
        if (delayed > 0) add("$delayed 台延迟")
        if (offline > 0) add("$offline 台离线")
    }
    return parts.joinToString(" · ").ifEmpty { "${devices.size} 台设备" }
}

internal fun sortDevicesByStatus(
    devices: List<JSONObject>,
    referenceMillis: Long = System.currentTimeMillis()
): List<JSONObject> = devices.sortedBy { device ->
    when (classifyDeviceStatus(device, referenceMillis)) {
        DeviceStatus.ONLINE -> 0
        DeviceStatus.DELAYED -> 1
        DeviceStatus.UNKNOWN -> 2
        DeviceStatus.OFFLINE -> 3
    }
}
