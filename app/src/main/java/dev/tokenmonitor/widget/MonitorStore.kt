package dev.tokenmonitor.widget

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class WidgetData(val usage: Usage?, val updated: Long, val message: String) {
    val timestamp: String get() = if (updated == 0L) "" else
        DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA).withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(updated))

    fun count(value: Long?) = value?.let { NumberFormat.getIntegerInstance(Locale.CHINA).format(it) } ?: "—"
}

internal data class HubCredentials(val baseUrl: String, val secret: String)

internal data class StoreSnapshot(
    val isConfigured: Boolean,
    val legacy: WidgetData,
    val dashboardJson: String?,
    val historyJson: String?,
    val refreshingSince: Long
)

internal class MonitorStore(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("monitor", Context.MODE_PRIVATE)
    val revision: String? get() = prefs.getString("revision", null)

    val hubUrl: String?
        get() = prefs.getString("hub_url", null)?.takeIf { it.isNotBlank() }

    val isConfigured: Boolean
        get() = revision != null && hubUrl != null

    fun read(): WidgetData {
        val values = prefs.all
        val stamp = values["time"] as? Long ?: 0L
        val usage = if (stamp == 0L) null else Usage(values["today"] as Long, values["month"] as Long)
        val message = values["status"] as? String ?: "点此配置 Hub 连接"
        return WidgetData(usage, stamp, message)
    }

    fun readDashboard(): Dashboard? =
        prefs.getString("dashboard", null)?.let { runCatching { Dashboard.parse(it) }.getOrNull() }

    fun readStoreSnapshot(): StoreSnapshot = StoreSnapshot(
        isConfigured = isConfigured,
        legacy = read(),
        dashboardJson = prefs.getString("dashboard", null),
        historyJson = prefs.getString("history", null),
        refreshingSince = widgetRefreshingSince()
    )

    fun storeChanges() = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(readStoreSnapshot()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(readStoreSnapshot())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun markWidgetRefreshing(nowMillis: Long = System.currentTimeMillis()) = synchronized(lock) {
        prefs.edit().putLong(KEY_WIDGET_REFRESHING_SINCE, nowMillis).apply()
    }

    fun clearWidgetRefreshing() = synchronized(lock) {
        prefs.edit().remove(KEY_WIDGET_REFRESHING_SINCE).apply()
    }

    fun widgetRefreshingSince(): Long = prefs.getLong(KEY_WIDGET_REFRESHING_SINCE, 0L)

    fun changes() = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun saveConfig(rawHubUrl: String, newSecret: String?) = synchronized(lock) {
        val normalizedUrl = HubUrl.normalize(rawHubUrl)
            ?: throw IllegalArgumentException("Invalid Hub URL")

        val ivStr: String
        val secretStr: String
        if (newSecret != null) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, storageKey())
            val encrypted = cipher.doFinal(newSecret.toByteArray(Charsets.UTF_8))
            ivStr = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            secretStr = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        } else {
            ivStr = prefs.getString("iv", null)
                ?: throw GeneralSecurityException("Missing stored IV")
            secretStr = prefs.getString("secret", null)
                ?: throw GeneralSecurityException("Missing stored secret")
            // Validate that the existing keystore entry can still decrypt cleanly before reusing
            decryptSecret(ivStr, secretStr)
        }

        prefs.edit().clear()
            .putString("hub_url", normalizedUrl)
            .putString("iv", ivStr)
            .putString("secret", secretStr)
            .putString("revision", UUID.randomUUID().toString())
            .putString("status", "等待连接 Hub").apply()
    }

    fun credentialsFor(expected: String): HubCredentials? = synchronized(lock) {
        if (revision != expected) return@synchronized null
        val url = hubUrl ?: return@synchronized null
        val ivStr = prefs.getString("iv", null) ?: throw GeneralSecurityException("Missing IV")
        val secretStr = prefs.getString("secret", null) ?: throw GeneralSecurityException("Missing secret")
        HubCredentials(url, decryptSecret(ivStr, secretStr))
    }

    fun secretFor(expected: String): String? = credentialsFor(expected)?.secret

    private fun decryptSecret(ivBase64: String, secretBase64: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, storageKey(), GCMParameterSpec(128, iv))
        val encrypted = Base64.decode(secretBase64, Base64.NO_WRAP)
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    fun record(expected: String, dashboard: Dashboard?, status: String) = synchronized(lock) {
        if (revision != expected) return@synchronized
        val edit = prefs.edit().putString("status", status).remove(KEY_WIDGET_REFRESHING_SINCE)
        if (dashboard != null) {
            val usage = dashboard.totals
            edit.putString("dashboard", dashboard.json.toString())
            edit.putLong("today", usage.today).putLong("month", usage.month)
                .putLong("time", System.currentTimeMillis())
        }
        edit.apply()
    }

    fun recordHistory(expected: String, history: History?, status: String) = synchronized(lock) {
        if (revision != expected) return@synchronized
        val edit = prefs.edit().putString("historyStatus", status)
        history?.let { edit.putString("history", it.encode()).putLong("historyTime", System.currentTimeMillis()) }
        edit.apply()
    }

    fun recordDeviceHistory(expected: String, deviceHistory: DeviceHistory?, status: String) = synchronized(lock) {
        if (revision != expected) return@synchronized
        val edit = prefs.edit().putString("deviceHistoryStatus", status)
        deviceHistory?.let { edit.putString("deviceHistory", it.encode()).putLong("deviceHistoryTime", System.currentTimeMillis()) }
        edit.apply()
    }

    private fun storageKey(): SecretKey {
        val alias = "token-monitor-hub"
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        )
        return generator.generateKey()
    }

    companion object {
        private val lock = Any()
        private const val KEY_WIDGET_REFRESHING_SINCE = "widget_refreshing_since"
    }
}
