package dev.tokenmonitor.widget

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal fun JSONObject?.count(key: String): Long? =
    (this?.opt(key) as? Number)?.toString()?.toLongOrNull()?.takeIf { it >= 0 }

internal fun JSONObject?.amount(key: String): Double? =
    (this?.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 }

internal fun JSONObject?.label(key: String): String? =
    (this?.opt(key) as? String)?.takeIf { it.isNotBlank() }

internal fun JSONObject?.objects(key: String): List<JSONObject> {
    val array = this?.optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}

private fun JSONObject.select(vararg fields: String) = JSONObject().also { out ->
    for (name in fields) if (!isNull(name)) out.put(name, get(name))
}

private fun parseObject(text: String) = try { JSONObject(text) } catch (e: JSONException) {
    throw IllegalArgumentException("Invalid Hub response", e)
}

internal data class TokenBreakdown(
    val totalTokens: Long,
    val outputTokens: Long,
    val cacheReadTokens: Long,
    val cacheWriteTokens: Long,
    val unclassifiedTokens: Long = 0L
) {
    val inputTokens: Long
        get() = (totalTokens - outputTokens - cacheReadTokens - cacheWriteTokens - unclassifiedTokens).coerceAtLeast(0L)

    val totalInputSide: Long
        get() = inputTokens + cacheReadTokens + cacheWriteTokens

    val cacheHitRatio: Float?
        get() = if (totalInputSide > 0L) (cacheReadTokens.toDouble() / totalInputSide.toDouble()).toFloat().coerceIn(0f, 1f) else null

    operator fun plus(other: TokenBreakdown): TokenBreakdown = TokenBreakdown(
        totalTokens = totalTokens + other.totalTokens,
        outputTokens = outputTokens + other.outputTokens,
        cacheReadTokens = cacheReadTokens + other.cacheReadTokens,
        cacheWriteTokens = cacheWriteTokens + other.cacheWriteTokens,
        unclassifiedTokens = unclassifiedTokens + other.unclassifiedTokens
    )
}

internal enum class RankDimension(val index: Int, val label: String) {
    TOOLS(0, "按工具"),
    MODELS(1, "按模型"),
    VENDORS(2, "按厂商");

    companion object {
        fun fromIndex(index: Int): RankDimension = entries.firstOrNull { it.index == index } ?: TOOLS
    }
}

internal data class RankRow(
    val name: String,
    val tokens: Long?,
    val cost: Double?,
    val unpriced: Long?,
    val members: List<RankRow> = emptyList(),
    val vendorId: String? = null,
    val breakdown: TokenBreakdown? = null,
    val preserveExactName: Boolean = false,
    val costEstimated: Boolean = false
)

internal fun JSONObject?.rankings(
    models: Boolean,
    byCost: Boolean,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    breakdownMap: Map<String, TokenBreakdown> = emptyMap()
): List<RankRow> = rankings(if (models) RankDimension.MODELS else RankDimension.TOOLS, byCost, modelAliases, breakdownMap)

internal fun hasMeaningfulUsage(tokens: Long?, cost: Double?): Boolean = when {
    tokens != null -> tokens > 0L
    cost != null -> cost >= 0.00001
    else -> false
}

internal fun JSONObject?.rankings(
    dimension: RankDimension,
    byCost: Boolean,
    modelAliases: ModelAliasConfig = ModelAliasConfig.DISABLED,
    breakdownMap: Map<String, TokenBreakdown> = emptyMap()
): List<RankRow> {
    val useModels = dimension != RankDimension.TOOLS
    val totals = this?.optJSONObject(if (useModels) "models" else "clients")
    val costs = this?.optJSONObject(if (useModels) "modelCosts" else "clientCosts")
    val unpriced = this?.optJSONObject(if (useModels) "modelUnpricedTokens" else "clientUnpricedTokens")
    val names = (totals?.keys()?.asSequence().orEmpty() + costs?.keys()?.asSequence().orEmpty()).toSet()
    val rows = names.map { RankRow(it, totals.count(it), costs.amount(it), unpriced.count(it), breakdown = breakdownMap[it]) }
        .filter { hasMeaningfulUsage(it.tokens, it.cost) }
    val sorted = if (byCost) rows.sortedWith(compareByDescending<RankRow> { it.cost }.thenBy { it.name })
    else rows.sortedWith(compareByDescending<RankRow> { it.tokens }.thenBy { it.name })
    return when (dimension) {
        RankDimension.TOOLS -> sorted
        RankDimension.MODELS -> if (modelAliases.isEnabled) modelAliases.mergeRankRows(sorted, byCost) else sorted
        RankDimension.VENDORS -> modelAliases.groupRankRowsByVendor(sorted, byCost)
    }
}

internal class Dashboard private constructor(val json: JSONObject, val totals: Usage) {
    fun period(id: String): JSONObject? = json.optJSONObject("periods")?.optJSONObject(id)
    val devices get() = json.objects("devices")
    val accounts get() = json.optJSONObject("limits").objects("providers")

    companion object {
        fun parse(text: String): Dashboard {
            val source = parseObject(text)
            val totals = Usage.fromPeriods(source.optJSONObject("periods"))
            val output = source.select("updatedAt")
            output.put("periods", periods(source, true))
            if (source.has("devices")) output.put("devices", JSONArray(source.objects("devices").map {
                it.select("hostname","deviceId","platform","osName","osVersion","stale","receivedAt").apply {
                    put("periods", periods(it, true))
                }
            }))
            val providers = source.optJSONObject("limits").objects("providers").map { account ->
                account.select("provider","accountLabel","accountName","planLabel","status","stale","updatedAt").apply {
                    put("windows", JSONArray(account.objects("windows").map {
                        it.select("kind","label","usedPercent","remainingPercent","resetsAt","remaining","limit","used","currency","metric")
                    }))
                }
            }
            output.put("limits", JSONObject().put("providers", JSONArray(providers)))
            return Dashboard(output, totals)
        }

        internal fun extractPeriods(record: JSONObject, includeRankings: Boolean): JSONObject =
            periods(record, includeRankings)

        internal fun fromSinglePeriodMap(periodsObj: JSONObject): Dashboard {
            val root = JSONObject().put("periods", periodsObj)
            val usage = Usage(
                today = periodsObj.optJSONObject("today").count("totalTokens") ?: 0L,
                month = periodsObj.optJSONObject("month").count("totalTokens") ?: 0L
            )
            return Dashboard(root, usage)
        }

        private fun periods(record: JSONObject, includeRankings: Boolean): JSONObject {
            val result = JSONObject()
            val input = record.optJSONObject("periods") ?: return result
            for (key in listOf("today","month","allTime")) {
                val period = input.optJSONObject(key) ?: continue
                val fields = period.select("totalTokens","costUsd","unpricedTokens")
                if (includeRankings) {
                    for (name in listOf("clients","models","clientCosts","modelCosts","clientUnpricedTokens","modelUnpricedTokens")) {
                        period.optJSONObject(name)?.let { fields.put(name, it) }
                    }
                }
                result.put(key, fields)
            }
            return result
        }
    }
}

internal data class BreakdownEntry(
    val tokens: Long?,
    val cost: Double?,
    val outputTokens: Long? = null,
    val cacheReadTokens: Long? = null,
    val cacheWriteTokens: Long? = null,
    val unclassifiedTokens: Long? = null
) {
    fun toTokenBreakdown(): TokenBreakdown? {
        val total = tokens ?: return null
        if (total <= 0L) return null
        if (outputTokens == null && cacheReadTokens == null && cacheWriteTokens == null) return null
        return TokenBreakdown(
            totalTokens = total,
            outputTokens = outputTokens ?: 0L,
            cacheReadTokens = cacheReadTokens ?: 0L,
            cacheWriteTokens = cacheWriteTokens ?: 0L,
            unclassifiedTokens = unclassifiedTokens ?: 0L
        )
    }
}

internal data class HistoryDay(
    val date: LocalDate,
    val tokens: Long?,
    val cost: Double?,
    val unpriced: Long?,
    val perClient: Map<String, BreakdownEntry> = emptyMap(),
    val perModel: Map<String, BreakdownEntry> = emptyMap(),
    val outputTokens: Long? = null,
    val cacheReadTokens: Long? = null,
    val cacheWriteTokens: Long? = null,
    val unclassifiedTokens: Long? = null
) {
    fun toTokenBreakdown(): TokenBreakdown? {
        val total = tokens ?: return null
        if (total <= 0L) return null
        if (outputTokens == null && cacheReadTokens == null && cacheWriteTokens == null) return null
        return TokenBreakdown(
            totalTokens = total,
            outputTokens = outputTokens ?: 0L,
            cacheReadTokens = cacheReadTokens ?: 0L,
            cacheWriteTokens = cacheWriteTokens ?: 0L,
            unclassifiedTokens = unclassifiedTokens ?: 0L
        )
    }
}

internal data class HistoryMonth(
    val month: YearMonth,
    val tokens: Long?,
    val cost: Double?,
    val perModel: Map<String, BreakdownEntry> = emptyMap(),
    val breakdown: TokenBreakdown? = null
)

internal class History private constructor(
    private val days: Map<LocalDate, HistoryDay>,
    private val months: Map<YearMonth, HistoryMonth>,
    val hasBreakdownSchema: Boolean,
    val hasTokenComponentsSchema: Boolean = hasBreakdownSchema,
    val hasFullModelHistory: Boolean = hasTokenComponentsSchema,
    private val allTimeClientBreakdowns: Map<String, TokenBreakdown> = emptyMap(),
    private val allTimeModelBreakdowns: Map<String, TokenBreakdown> = emptyMap()
) {
    fun day(date: LocalDate): HistoryDay? = days[date]

    fun allDays(): List<HistoryDay> = days.values.toList()

    fun daysInMonth(ym: YearMonth): List<HistoryDay> =
        days.values.filter { YearMonth.from(it.date) == ym }

    fun breakdownMapForPeriod(
        overviewPeriod: OverviewPeriod,
        models: Boolean,
        today: LocalDate = LocalDate.now()
    ): Map<String, TokenBreakdown> {
        if (overviewPeriod == OverviewPeriod.ALL_TIME) {
            return if (models) allTimeModelBreakdowns else allTimeClientBreakdowns
        }
        val slice = when (overviewPeriod) {
            OverviewPeriod.TODAY -> listOfNotNull(days[today])
            OverviewPeriod.LAST_7D -> recent(7, today)
            OverviewPeriod.LAST_30D -> recent(30, today)
            OverviewPeriod.MONTH -> currentMonthDays(today)
            OverviewPeriod.ALL_TIME -> emptyList()
        }
        val acc = LinkedHashMap<String, TokenBreakdown>()
        for (day in slice) {
            val map = if (models) day.perModel else day.perClient
            for ((name, entry) in map) {
                val tb = entry.toTokenBreakdown() ?: continue
                acc[name] = acc[name]?.let { it + tb } ?: tb
            }
        }
        return acc
    }

    fun periodTokenBreakdown(
        overviewPeriod: OverviewPeriod,
        today: LocalDate = LocalDate.now()
    ): TokenBreakdown? {
        val slice = when (overviewPeriod) {
            OverviewPeriod.TODAY -> listOfNotNull(days[today])
            OverviewPeriod.LAST_7D -> recent(7, today)
            OverviewPeriod.LAST_30D -> recent(30, today)
            OverviewPeriod.MONTH -> currentMonthDays(today)
            OverviewPeriod.ALL_TIME -> days.values.toList()
        }
        return slice.mapNotNull { it.toTokenBreakdown() }.reduceOrNull { a, b -> a + b }
    }
    fun recent(length: Int, end: LocalDate): List<HistoryDay> = (length - 1 downTo 0).map {
        val date = end.minusDays(it.toLong())
        days[date] ?: HistoryDay(date, null, null, null)
    }

    fun currentMonthDays(end: LocalDate): List<HistoryDay> {
        val start = end.withDayOfMonth(1)
        val count = (end.dayOfMonth).coerceAtLeast(1)
        return (0 until count).map { offset ->
            val date = start.plusDays(offset.toLong())
            days[date] ?: HistoryDay(date, null, null, null)
        }
    }

    fun recentMonths(maxMonths: Int = 12, end: YearMonth = YearMonth.now()): List<HistoryMonth> {
        if (months.isNotEmpty()) {
            return months.values.sortedBy { it.month }.takeLast(maxMonths)
        }
        // Fallback: aggregate from cached daily records if Hub didn't send monthly array
        if (days.isEmpty()) return emptyList()
        val grouped = sortedMapOf<YearMonth, MutableList<HistoryDay>>()
        for (d in days.values) {
            if (d.tokens != null || d.cost != null) {
                grouped.getOrPut(YearMonth.from(d.date)) { mutableListOf() }.add(d)
            }
        }
        return grouped.entries.map { (ym, list) ->
            val tSum = list.mapNotNull { it.tokens }.takeIf { it.isNotEmpty() }?.sum()
            val cSum = list.mapNotNull { it.cost }.takeIf { it.isNotEmpty() }?.sum()
            val mBreakdown = list.mapNotNull { it.toTokenBreakdown() }.reduceOrNull { a, b -> a + b }
            val models = LinkedHashMap<String, BreakdownEntry>()
            for (d in list) {
                for ((name, entry) in d.perModel) {
                    val prev = models[name]
                    val t = if (prev?.tokens != null || entry.tokens != null) (prev?.tokens ?: 0L) + (entry.tokens ?: 0L) else null
                    val c = if (prev?.cost != null || entry.cost != null) (prev?.cost ?: 0.0) + (entry.cost ?: 0.0) else null
                    models[name] = BreakdownEntry(t, c)
                }
            }
            HistoryMonth(ym, tSum, cSum, models, mBreakdown)
        }.filter { !it.month.isAfter(end) }.takeLast(maxMonths)
    }

    fun encode(): String {
        val ordered = days.values.toList()
        val clientCutoff = (ordered.size - MAX_CLIENT_BREAKDOWN_DAYS).coerceAtLeast(0)
        val modelCutoff = (ordered.size - MAX_MODEL_BREAKDOWN_DAYS).coerceAtLeast(0)
        val array = JSONArray()
        ordered.forEachIndexed { idx, day ->
            val row = JSONObject()
                .put("date", day.date.toString())
                .put("tokens", day.tokens)
                .put("cost", day.cost)
                .put("unpricedTokens", day.unpriced)
            if (day.outputTokens != null) row.put("outputTokens", day.outputTokens)
            if (day.cacheReadTokens != null) row.put("cacheReadTokens", day.cacheReadTokens)
            if (day.cacheWriteTokens != null) row.put("cacheWriteTokens", day.cacheWriteTokens)
            if (day.unclassifiedTokens != null) row.put("unclassifiedTokens", day.unclassifiedTokens)
            if (idx >= clientCutoff && day.perClient.isNotEmpty()) {
                row.put("perClient", encodeBreakdown(day.perClient))
            }
            if (idx >= modelCutoff && day.perModel.isNotEmpty()) {
                row.put("perModel", encodeBreakdown(day.perModel))
            }
            array.put(row)
        }
        val monthArray = JSONArray()
        months.values.sortedBy { it.month }.takeLast(MAX_STORED_MONTHS).forEach { m ->
            val row = JSONObject()
                .put("month", m.month.toString())
                .put("tokens", m.tokens)
                .put("cost", m.cost)
            m.breakdown?.let { b ->
                row.put("outputTokens", b.outputTokens)
                row.put("cacheReadTokens", b.cacheReadTokens)
                row.put("cacheWriteTokens", b.cacheWriteTokens)
                row.put("unclassifiedTokens", b.unclassifiedTokens)
            }
            if (m.perModel.isNotEmpty()) row.put("perModel", encodeBreakdown(m.perModel))
            monthArray.put(row)
        }
        val out = JSONObject()
            .put("v", CACHE_SCHEMA_VERSION)
            .put("daily", array)
            .put("monthly", monthArray)
        if (allTimeClientBreakdowns.isNotEmpty()) out.put("allTimeClientBreakdowns", encodeTokenBreakdowns(allTimeClientBreakdowns))
        if (allTimeModelBreakdowns.isNotEmpty()) out.put("allTimeModelBreakdowns", encodeTokenBreakdowns(allTimeModelBreakdowns))
        return out.toString()
    }

    companion object {
        private const val CACHE_SCHEMA_VERSION = 5
        private const val MAX_CLIENT_BREAKDOWN_DAYS = 35
        private const val MAX_MODEL_BREAKDOWN_DAYS = 370
        private const val MAX_STORED_MONTHS = 18

        fun parse(text: String): History {
            val obj = parseObject(text)
            require(obj.optJSONArray("daily") != null || obj.optJSONArray("dailyTotals") != null) { "Missing daily history" }
            val days = sortedMapOf<LocalDate, HistoryDay>()
            val isLocalCache = obj.has("v")
            var sawBreakdown = obj.optInt("v", 0) >= 3
            var sawTokenComponents = obj.optInt("v", 0) >= 4
            val sawFullModelHistory = obj.optInt("v", 0) >= CACHE_SCHEMA_VERSION || !isLocalCache
            for (name in listOf("dailyTotals", "daily")) for (row in obj.objects(name)) {
                val date = row.label("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = days[date]
                val clients = parseBreakdown(row.optJSONObject("perClient"))
                    .ifEmpty { existing?.perClient.orEmpty() }
                val models = parseBreakdown(row.optJSONObject("perModel"))
                    .ifEmpty { existing?.perModel.orEmpty() }
                val componentsAllowed = !row.has("tokenComponentsAvailable") || row.optBoolean("tokenComponentsAvailable", true)
                val outTok = if (componentsAllowed) row.count("outputTokens") ?: existing?.outputTokens else existing?.outputTokens
                val cacheRead = if (componentsAllowed) row.count("cacheReadTokens") ?: existing?.cacheReadTokens else existing?.cacheReadTokens
                val cacheWrite = if (componentsAllowed) row.count("cacheWriteTokens") ?: existing?.cacheWriteTokens else existing?.cacheWriteTokens
                val unclass = if (componentsAllowed) row.count("unclassifiedTokens") ?: existing?.unclassifiedTokens else existing?.unclassifiedTokens
                if (clients.isNotEmpty() || models.isNotEmpty()) sawBreakdown = true
                if (outTok != null || cacheRead != null || cacheWrite != null) sawTokenComponents = true
                days[date] = HistoryDay(
                    date = date,
                    tokens = row.count("tokens") ?: existing?.tokens,
                    cost = row.amount("cost") ?: existing?.cost,
                    unpriced = row.count("unpricedTokens") ?: existing?.unpriced,
                    perClient = clients,
                    perModel = models,
                    outputTokens = outTok,
                    cacheReadTokens = cacheRead,
                    cacheWriteTokens = cacheWrite,
                    unclassifiedTokens = unclass
                )
            }

            // Compute monthly & all-time token component aggregations from all parsed daily rows
            val monthBreakdownsFromDays = LinkedHashMap<YearMonth, TokenBreakdown>()
            val computedAllTimeClients = LinkedHashMap<String, TokenBreakdown>()
            val computedAllTimeModels = LinkedHashMap<String, TokenBreakdown>()
            for (d in days.values) {
                d.toTokenBreakdown()?.let { tb ->
                    val ym = YearMonth.from(d.date)
                    monthBreakdownsFromDays[ym] = monthBreakdownsFromDays[ym]?.let { it + tb } ?: tb
                }
                for ((cName, entry) in d.perClient) {
                    val tb = entry.toTokenBreakdown() ?: continue
                    computedAllTimeClients[cName] = computedAllTimeClients[cName]?.let { it + tb } ?: tb
                }
                for ((mName, entry) in d.perModel) {
                    val tb = entry.toTokenBreakdown() ?: continue
                    computedAllTimeModels[mName] = computedAllTimeModels[mName]?.let { it + tb } ?: tb
                }
            }

            val cachedAllTimeClients = parseTokenBreakdowns(obj.optJSONObject("allTimeClientBreakdowns"))
            val cachedAllTimeModels = parseTokenBreakdowns(obj.optJSONObject("allTimeModelBreakdowns"))
            val finalAllTimeClients = if (cachedAllTimeClients.isNotEmpty()) cachedAllTimeClients else computedAllTimeClients
            val finalAllTimeModels = if (cachedAllTimeModels.isNotEmpty()) cachedAllTimeModels else computedAllTimeModels

            val months = sortedMapOf<YearMonth, HistoryMonth>()
            for (row in obj.objects("monthly")) {
                val ym = row.label("month")?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: continue
                val mTokens = row.count("tokens")
                val rowOut = row.count("outputTokens")
                val rowCacheRead = row.count("cacheReadTokens")
                val rowCacheWrite = row.count("cacheWriteTokens")
                val rowUnclass = row.count("unclassifiedTokens")
                val cachedMonthBreakdown = if (mTokens != null && mTokens > 0L && (rowOut != null || rowCacheRead != null || rowCacheWrite != null)) {
                    TokenBreakdown(mTokens, rowOut ?: 0L, rowCacheRead ?: 0L, rowCacheWrite ?: 0L, rowUnclass ?: 0L)
                } else {
                    null
                }
                months[ym] = HistoryMonth(
                    month = ym,
                    tokens = mTokens,
                    cost = row.amount("cost"),
                    perModel = parseBreakdown(row.optJSONObject("perModel")),
                    breakdown = cachedMonthBreakdown ?: monthBreakdownsFromDays[ym]
                )
            }
            if (months.isNotEmpty()) sawBreakdown = true
            return History(
                days = days.values.toList().takeLast(370).associateBy { it.date },
                months = months.values.toList().takeLast(MAX_STORED_MONTHS).associateBy { it.month },
                hasBreakdownSchema = sawBreakdown,
                hasTokenComponentsSchema = sawTokenComponents,
                hasFullModelHistory = sawFullModelHistory,
                allTimeClientBreakdowns = finalAllTimeClients,
                allTimeModelBreakdowns = finalAllTimeModels
            )
        }

        internal fun parseBreakdown(obj: JSONObject?): Map<String, BreakdownEntry> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, BreakdownEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val item = obj.optJSONObject(key) ?: continue
                val t = item.count("tokens")
                val c = item.amount("cost")
                val outTok = item.count("outputTokens")
                val cacheRead = item.count("cacheReadTokens")
                val cacheWrite = item.count("cacheWriteTokens")
                val unclass = item.count("unclassifiedTokens")
                if (t != null || c != null) {
                    out[key] = BreakdownEntry(t, c, outTok, cacheRead, cacheWrite, unclass)
                }
            }
            return out
        }

        private fun encodeBreakdown(map: Map<String, BreakdownEntry>): JSONObject =
            JSONObject().also { out ->
                for ((name, entry) in map) {
                    val item = JSONObject()
                    if (entry.tokens != null) item.put("tokens", entry.tokens)
                    if (entry.cost != null) item.put("cost", entry.cost)
                    if (entry.outputTokens != null) item.put("outputTokens", entry.outputTokens)
                    if (entry.cacheReadTokens != null) item.put("cacheReadTokens", entry.cacheReadTokens)
                    if (entry.cacheWriteTokens != null) item.put("cacheWriteTokens", entry.cacheWriteTokens)
                    if (entry.unclassifiedTokens != null) item.put("unclassifiedTokens", entry.unclassifiedTokens)
                    out.put(name, item)
                }
            }

        private fun parseTokenBreakdowns(obj: JSONObject?): Map<String, TokenBreakdown> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, TokenBreakdown>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val item = obj.optJSONObject(key) ?: continue
                val total = item.count("tokens") ?: continue
                if (total <= 0L) continue
                out[key] = TokenBreakdown(
                    totalTokens = total,
                    outputTokens = item.count("outputTokens") ?: 0L,
                    cacheReadTokens = item.count("cacheReadTokens") ?: 0L,
                    cacheWriteTokens = item.count("cacheWriteTokens") ?: 0L,
                    unclassifiedTokens = item.count("unclassifiedTokens") ?: 0L
                )
            }
            return out
        }

        private fun encodeTokenBreakdowns(map: Map<String, TokenBreakdown>): JSONObject =
            JSONObject().also { out ->
                for ((name, b) in map) {
                    out.put(
                        name,
                        JSONObject()
                            .put("tokens", b.totalTokens)
                            .put("outputTokens", b.outputTokens)
                            .put("cacheReadTokens", b.cacheReadTokens)
                            .put("cacheWriteTokens", b.cacheWriteTokens)
                            .put("unclassifiedTokens", b.unclassifiedTokens)
                    )
                }
            }
    }
}

internal class DeviceHistory private constructor(
    private val byDeviceHistory: Map<String, History>,
    private val byDevicePeriods: Map<String, JSONObject>,
    val hasRichDeviceSchema: Boolean
) {
    fun hasDevice(deviceId: String?): Boolean = !deviceId.isNullOrBlank() && deviceId in byDeviceHistory

    fun historyFor(deviceId: String?): History? =
        if (deviceId.isNullOrBlank()) null else byDeviceHistory[deviceId]

    fun periodsFor(deviceId: String?): JSONObject? =
        if (deviceId.isNullOrBlank()) null else byDevicePeriods[deviceId]

    fun dashboardFor(
        device: JSONObject?,
        deviceId: String?,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Dashboard? = Companion.dashboardFor(device, this, deviceId, today, zone)

    fun recent(deviceId: String?, length: Int, end: LocalDate): List<HistoryDay> =
        historyFor(deviceId)?.recent(length, end) ?: (length - 1 downTo 0).map { offset ->
            HistoryDay(end.minusDays(offset.toLong()), null, null, null)
        }

    fun encode(): String {
        val devicesArr = JSONArray()
        val ids = (byDeviceHistory.keys + byDevicePeriods.keys).distinct()
        for (deviceId in ids) {
            val item = JSONObject().put("deviceId", deviceId)
            byDevicePeriods[deviceId]?.let { item.put("periods", it) }
            byDeviceHistory[deviceId]?.let { hist ->
                item.put("history", JSONObject(hist.encode()))
            }
            devicesArr.put(item)
        }
        return JSONObject()
            .put("v", CACHE_SCHEMA_VERSION)
            .put("devices", devicesArr)
            .toString()
    }

    companion object {
        private const val CACHE_SCHEMA_VERSION = 2

        internal fun reportedDate(
            device: JSONObject?,
            zone: ZoneId = ZoneId.systemDefault()
        ): LocalDate? = device?.label("receivedAt")
            ?.let { runCatching { Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull() }

        internal fun isPeriodFresh(
            device: JSONObject?,
            periodKey: String,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault()
        ): Boolean {
            val reported = reportedDate(device, zone) ?: return true
            return when (periodKey) {
                "today" -> !reported.isBefore(today)
                "month" -> !YearMonth.from(reported).isBefore(YearMonth.from(today))
                else -> true
            }
        }

        fun dashboardFor(
            device: JSONObject?,
            deviceHistory: DeviceHistory?,
            deviceId: String?,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault()
        ): Dashboard? {
            val fromDevice = device?.optJSONObject("periods")
            val fromHistory = deviceHistory?.periodsFor(deviceId)
            if (fromDevice == null && fromHistory == null) return null
            val merged = JSONObject()
            for (key in listOf("today", "month", "allTime")) {
                if (!isPeriodFresh(device, key, today, zone)) continue
                val dPeriod = fromDevice?.optJSONObject(key)
                val hPeriod = fromHistory?.optJSONObject(key)
                if (dPeriod == null && hPeriod == null) continue
                val combined = JSONObject()
                if (hPeriod != null) {
                    val keys = hPeriod.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!hPeriod.isNull(k)) combined.put(k, hPeriod.get(k))
                    }
                }
                if (dPeriod != null) {
                    val keys = dPeriod.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!dPeriod.isNull(k)) combined.put(k, dPeriod.get(k))
                    }
                }
                merged.put(key, combined)
            }
            return if (merged.length() > 0) Dashboard.fromSinglePeriodMap(merged) else null
        }

        fun parse(text: String): DeviceHistory {
            val obj = parseObject(text)
            require(obj.optJSONArray("devices") != null) { "Missing devices array" }
            val isLocalCache = obj.has("v")
            var rich = obj.optInt("v", 0) >= CACHE_SCHEMA_VERSION || !isLocalCache
            val histories = LinkedHashMap<String, History>()
            val periodsByDevice = LinkedHashMap<String, JSONObject>()
            for (dev in obj.objects("devices")) {
                val id = dev.label("deviceId") ?: dev.label("hostname") ?: continue
                dev.optJSONObject("periods")?.let { rawPeriods ->
                    val extracted = Dashboard.extractPeriods(dev, includeRankings = true)
                    if (extracted.length() > 0) {
                        periodsByDevice[id] = extracted
                        rich = true
                    }
                }
                val histObj = dev.optJSONObject("history") ?: dev
                val parsedHist = runCatching { History.parse(histObj.toString()) }.getOrNull()
                if (parsedHist != null) {
                    histories[id] = parsedHist
                    if (parsedHist.hasBreakdownSchema) rich = true
                }
            }
            return DeviceHistory(
                byDeviceHistory = histories,
                byDevicePeriods = periodsByDevice,
                hasRichDeviceSchema = rich
            )
        }
    }
}
