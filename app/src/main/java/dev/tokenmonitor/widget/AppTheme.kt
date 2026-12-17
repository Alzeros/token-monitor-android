package dev.tokenmonitor.widget

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsetsController

internal enum class ThemeId(val key: String, val displayName: String) {
    JADE("jade", "玉石森绿"),
    SWISS("swiss", "瑞士极简"),
    TERRACOTTA("terracotta", "暖陶纸韵"),
    ROSE("rose", "玫瑰雾粉"),
    SKY("sky", "海盐晴空"),
    OBSIDIAN("obsidian", "深空石墨"),
    AURORA("aurora", "极光紫夜"),
    OLED_GOLD("oled_gold", "黑金曜石");

    companion object {
        fun fromKey(key: String?): ThemeId = entries.firstOrNull { it.key == key } ?: JADE
    }
}

internal data class ThemePalette(
    val id: ThemeId,
    val isDark: Boolean,
    val canvas: Int,
    val surface: Int,
    val surfaceSubtle: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentSoft: Int,
    val accentSecondary: Int,
    val heroStart: Int,
    val heroEnd: Int,
    val heroBorder: Int,
    val heroTitle: Int,
    val heroMuted: Int,
    val heroChipBg: Int,
    val heroChipText: Int,
    val segBg: Int,
    val segActiveBg: Int,
    val segActiveText: Int,
    val segInactiveText: Int,
    val navBg: Int,
    val navInactive: Int,
    val okColor: Int,
    val okBg: Int,
    val warnColor: Int,
    val warnBg: Int,
    val errorColor: Int,
    val errorBg: Int,
    val ripple: Int,
    val swatchPrimary: Int,
    val swatchSecondary: Int,
    val chartMutedBar: Int,
    val chartEmptyBar: Int,
    val chartAvgLine: Int,
    val heatmapLevels: IntArray
)

internal object AppThemes {
    val jade = ThemePalette(
        id = ThemeId.JADE,
        isDark = false,
        canvas = 0xFFF4F7F4.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFEAF0EC.toInt(),
        border = 0xFFE2EBE5.toInt(),
        textPrimary = 0xFF10241D.toInt(),
        textSecondary = 0xFF5B7268.toInt(),
        accent = 0xFF147A5B.toInt(),
        accentSoft = 0xFFE1F3EC.toInt(),
        accentSecondary = 0xFF3E997B.toInt(),
        heroStart = 0xFF103529.toInt(),
        heroEnd = 0xFF175440.toInt(),
        heroBorder = 0x00000000,
        heroTitle = 0xFFFFFFFF.toInt(),
        heroMuted = 0xFFB4DDD0.toInt(),
        heroChipBg = 0x26FFFFFF,
        heroChipText = 0xFFE4F7F0.toInt(),
        segBg = 0xFFE6EEE9.toInt(),
        segActiveBg = 0xFFFFFFFF.toInt(),
        segActiveText = 0xFF0D5E46.toInt(),
        segInactiveText = 0xFF4A665A.toInt(),
        navBg = 0xFFFFFFFF.toInt(),
        navInactive = 0xFF6B8177.toInt(),
        okColor = 0xFF0F7657.toInt(),
        okBg = 0xFFE6F6EF.toInt(),
        warnColor = 0xFFD99B00.toInt(),
        warnBg = 0xFFFEF9C3.toInt(),
        errorColor = 0xFFDC2626.toInt(),
        errorBg = 0xFFFEE2E2.toInt(),
        ripple = 0x22147A5B,
        swatchPrimary = 0xFF103529.toInt(),
        swatchSecondary = 0xFF147A5B.toInt(),
        chartMutedBar = 0xFFB4D9C9.toInt(),
        chartEmptyBar = 0xFFE3ECE7.toInt(),
        chartAvgLine = 0xFF8BB4A3.toInt(),
        heatmapLevels = intArrayOf(
            0xFFE6EFEA.toInt(),
            0xFFBFE6D6.toInt(),
            0xFF6FC4A4.toInt(),
            0xFF2A9472.toInt(),
            0xFF0F5D45.toInt()
        )
    )

    val obsidian = ThemePalette(
        id = ThemeId.OBSIDIAN,
        isDark = true,
        canvas = 0xFF0D1117.toInt(),
        surface = 0xFF141B23.toInt(),
        surfaceSubtle = 0xFF1B2430.toInt(),
        border = 0xFF233040.toInt(),
        textPrimary = 0xFFE6EDF3.toInt(),
        textSecondary = 0xFF8B98A8.toInt(),
        accent = 0xFF2DD4BF.toInt(),
        accentSoft = 0xFF1A3437.toInt(),
        accentSecondary = 0xFFF59E0B.toInt(),
        heroStart = 0xFF152230.toInt(),
        heroEnd = 0xFF0F1822.toInt(),
        heroBorder = 0xFF25374B.toInt(),
        heroTitle = 0xFFF0F6FC.toInt(),
        heroMuted = 0xFF8B9BB0.toInt(),
        heroChipBg = 0x262DD4BF,
        heroChipText = 0xFF2DD4BF.toInt(),
        segBg = 0xFF141B23.toInt(),
        segActiveBg = 0xFF223041.toInt(),
        segActiveText = 0xFF2DD4BF.toInt(),
        segInactiveText = 0xFF7D8B9B.toInt(),
        navBg = 0xFF10161E.toInt(),
        navInactive = 0xFF6E7B8B.toInt(),
        okColor = 0xFF2DD4BF.toInt(),
        okBg = 0xFF12302E.toInt(),
        warnColor = 0xFFF59E0B.toInt(),
        warnBg = 0xFF33250B.toInt(),
        errorColor = 0xFFF87171.toInt(),
        errorBg = 0xFF381A1D.toInt(),
        ripple = 0x282DD4BF,
        swatchPrimary = 0xFF0D1117.toInt(),
        swatchSecondary = 0xFF2DD4BF.toInt(),
        chartMutedBar = 0xFF1D4D4F.toInt(),
        chartEmptyBar = 0xFF212C3A.toInt(),
        chartAvgLine = 0xFF4B647A.toInt(),
        heatmapLevels = intArrayOf(
            0xFF1E2631.toInt(),
            0xFF1B434A.toInt(),
            0xFF1E6F73.toInt(),
            0xFF25A6A2.toInt(),
            0xFF5EEAD4.toInt()
        )
    )

    val swiss = ThemePalette(
        id = ThemeId.SWISS,
        isDark = false,
        canvas = 0xFFF8FAFC.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFF1F5F9.toInt(),
        border = 0xFFE2E8F0.toInt(),
        textPrimary = 0xFF0F172A.toInt(),
        textSecondary = 0xFF64748B.toInt(),
        accent = 0xFF2563EB.toInt(),
        accentSoft = 0xFFEFF6FF.toInt(),
        accentSecondary = 0xFF0F172A.toInt(),
        heroStart = 0xFFFFFFFF.toInt(),
        heroEnd = 0xFFF8FAFC.toInt(),
        heroBorder = 0xFFE2E8F0.toInt(),
        heroTitle = 0xFF0F172A.toInt(),
        heroMuted = 0xFF64748B.toInt(),
        heroChipBg = 0xFFDBEAFE.toInt(),
        heroChipText = 0xFF1D4ED8.toInt(),
        segBg = 0xFFF1F5F9.toInt(),
        segActiveBg = 0xFF0F172A.toInt(),
        segActiveText = 0xFFFFFFFF.toInt(),
        segInactiveText = 0xFF64748B.toInt(),
        navBg = 0xFFFFFFFF.toInt(),
        navInactive = 0xFF94A3B8.toInt(),
        okColor = 0xFF15803D.toInt(),
        okBg = 0xFFDCFCE7.toInt(),
        warnColor = 0xFFD99B00.toInt(),
        warnBg = 0xFFFEF9C3.toInt(),
        errorColor = 0xFFDC2626.toInt(),
        errorBg = 0xFFFEE2E2.toInt(),
        ripple = 0x202563EB,
        swatchPrimary = 0xFFFFFFFF.toInt(),
        swatchSecondary = 0xFF2563EB.toInt(),
        chartMutedBar = 0xFFBFDBFE.toInt(),
        chartEmptyBar = 0xFFE2E8F0.toInt(),
        chartAvgLine = 0xFF94A3B8.toInt(),
        heatmapLevels = intArrayOf(
            0xFFE2E8F0.toInt(),
            0xFFBFDBFE.toInt(),
            0xFF60A5FA.toInt(),
            0xFF2563EB.toInt(),
            0xFF1E3A8A.toInt()
        )
    )

    val terracotta = ThemePalette(
        id = ThemeId.TERRACOTTA,
        isDark = false,
        canvas = 0xFFFAF7F2.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFF2ECE2.toInt(),
        border = 0xFFE6DDD0.toInt(),
        textPrimary = 0xFF29201B.toInt(),
        textSecondary = 0xFF75645A.toInt(),
        accent = 0xFFC45D3E.toInt(),
        accentSoft = 0xFFFBEAE4.toInt(),
        accentSecondary = 0xFFD97E54.toInt(),
        heroStart = 0xFF3D241C.toInt(),
        heroEnd = 0xFF6B3424.toInt(),
        heroBorder = 0x00000000,
        heroTitle = 0xFFFFFFFF.toInt(),
        heroMuted = 0xFFEAC8BB.toInt(),
        heroChipBg = 0x26FFFFFF,
        heroChipText = 0xFFFDEEE8.toInt(),
        segBg = 0xFFEFE8DD.toInt(),
        segActiveBg = 0xFFFFFFFF.toInt(),
        segActiveText = 0xFFA84427.toInt(),
        segInactiveText = 0xFF6D5B50.toInt(),
        navBg = 0xFFFFFFFF.toInt(),
        navInactive = 0xFF8A776C.toInt(),
        okColor = 0xFF15803D.toInt(),
        okBg = 0xFFDCFCE7.toInt(),
        warnColor = 0xFFD99B00.toInt(),
        warnBg = 0xFFFEF9C3.toInt(),
        errorColor = 0xFFDC2626.toInt(),
        errorBg = 0xFFFEE2E2.toInt(),
        ripple = 0x22C45D3E,
        swatchPrimary = 0xFF3D241C.toInt(),
        swatchSecondary = 0xFFC45D3E.toInt(),
        chartMutedBar = 0xFFEBBEAE.toInt(),
        chartEmptyBar = 0xFFEFE8DD.toInt(),
        chartAvgLine = 0xFFB89688.toInt(),
        heatmapLevels = intArrayOf(
            0xFFEFE8DD.toInt(),
            0xFFF7D2C2.toInt(),
            0xFFE89B7D.toInt(),
            0xFFD16947.toInt(),
            0xFF963B20.toInt()
        )
    )

    val rose = ThemePalette(
        id = ThemeId.ROSE,
        isDark = false,
        canvas = 0xFFFDF6F8.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFF7EAEE.toInt(),
        border = 0xFFEEDCE2.toInt(),
        textPrimary = 0xFF2D161E.toInt(),
        textSecondary = 0xFF7D5E69.toInt(),
        accent = 0xFFBE3455.toInt(),
        accentSoft = 0xFFFCE7EE.toInt(),
        accentSecondary = 0xFFE06684.toInt(),
        heroStart = 0xFF4E1629.toInt(),
        heroEnd = 0xFF7D2340.toInt(),
        heroBorder = 0x00000000,
        heroTitle = 0xFFFFFFFF.toInt(),
        heroMuted = 0xFFF0C2D0.toInt(),
        heroChipBg = 0x26FFFFFF,
        heroChipText = 0xFFFFEAF0.toInt(),
        segBg = 0xFFF4E4EA.toInt(),
        segActiveBg = 0xFFFFFFFF.toInt(),
        segActiveText = 0xFFA32443.toInt(),
        segInactiveText = 0xFF755662.toInt(),
        navBg = 0xFFFFFFFF.toInt(),
        navInactive = 0xFF947480.toInt(),
        okColor = 0xFF15803D.toInt(),
        okBg = 0xFFDCFCE7.toInt(),
        warnColor = 0xFFD99B00.toInt(),
        warnBg = 0xFFFEF9C3.toInt(),
        errorColor = 0xFFDC2626.toInt(),
        errorBg = 0xFFFEE2E2.toInt(),
        ripple = 0x22BE3455,
        swatchPrimary = 0xFF4E1629.toInt(),
        swatchSecondary = 0xFFBE3455.toInt(),
        chartMutedBar = 0xFFF2B8C8.toInt(),
        chartEmptyBar = 0xFFF3E4E9.toInt(),
        chartAvgLine = 0xFFC28E9E.toInt(),
        heatmapLevels = intArrayOf(
            0xFFF3E4E9.toInt(),
            0xFFF7C6D5.toInt(),
            0xFFEB8BA9.toInt(),
            0xFFD14D72.toInt(),
            0xFF931F40.toInt()
        )
    )

    val sky = ThemePalette(
        id = ThemeId.SKY,
        isDark = false,
        canvas = 0xFFF2F8FC.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFE5F1F8.toInt(),
        border = 0xFFD6E6F2.toInt(),
        textPrimary = 0xFF0F2537.toInt(),
        textSecondary = 0xFF577389.toInt(),
        accent = 0xFF0284C7.toInt(),
        accentSoft = 0xFFE0F2FE.toInt(),
        accentSecondary = 0xFF38BDF8.toInt(),
        heroStart = 0xFF0C3654.toInt(),
        heroEnd = 0xFF0E5885.toInt(),
        heroBorder = 0x00000000,
        heroTitle = 0xFFFFFFFF.toInt(),
        heroMuted = 0xFFB5DCF2.toInt(),
        heroChipBg = 0x26FFFFFF,
        heroChipText = 0xFFE6F6FF.toInt(),
        segBg = 0xFFE2EFF8.toInt(),
        segActiveBg = 0xFFFFFFFF.toInt(),
        segActiveText = 0xFF0369A1.toInt(),
        segInactiveText = 0xFF4E6D85.toInt(),
        navBg = 0xFFFFFFFF.toInt(),
        navInactive = 0xFF708DA3.toInt(),
        okColor = 0xFF0F7657.toInt(),
        okBg = 0xFFE6F6EF.toInt(),
        warnColor = 0xFFD99B00.toInt(),
        warnBg = 0xFFFEF9C3.toInt(),
        errorColor = 0xFFDC2626.toInt(),
        errorBg = 0xFFFEE2E2.toInt(),
        ripple = 0x220284C7,
        swatchPrimary = 0xFF0C3654.toInt(),
        swatchSecondary = 0xFF0284C7.toInt(),
        chartMutedBar = 0xFF9ED8F5.toInt(),
        chartEmptyBar = 0xFFE2EFF8.toInt(),
        chartAvgLine = 0xFF7EAAC4.toInt(),
        heatmapLevels = intArrayOf(
            0xFFE2EFF8.toInt(),
            0xFFBAE6FD.toInt(),
            0xFF7DD3FC.toInt(),
            0xFF0EA5E9.toInt(),
            0xFF0369A1.toInt()
        )
    )

    val aurora = ThemePalette(
        id = ThemeId.AURORA,
        isDark = true,
        canvas = 0xFF0F0D1A.toInt(),
        surface = 0xFF171426.toInt(),
        surfaceSubtle = 0xFF211D35.toInt(),
        border = 0xFF2E2847.toInt(),
        textPrimary = 0xFFF1EEFF.toInt(),
        textSecondary = 0xFF9890B8.toInt(),
        accent = 0xFFA78BFA.toInt(),
        accentSoft = 0xFF282047.toInt(),
        accentSecondary = 0xFFF472B6.toInt(),
        heroStart = 0xFF1F173B.toInt(),
        heroEnd = 0xFF141028.toInt(),
        heroBorder = 0xFF382E5E.toInt(),
        heroTitle = 0xFFF5F3FF.toInt(),
        heroMuted = 0xFFA89EC9.toInt(),
        heroChipBg = 0x28A78BFA,
        heroChipText = 0xFFC4B5FD.toInt(),
        segBg = 0xFF171426.toInt(),
        segActiveBg = 0xFF2A2346.toInt(),
        segActiveText = 0xFFC4B5FD.toInt(),
        segInactiveText = 0xFF8980AA.toInt(),
        navBg = 0xFF120F20.toInt(),
        navInactive = 0xFF787099.toInt(),
        okColor = 0xFF34D399.toInt(),
        okBg = 0xFF12302A.toInt(),
        warnColor = 0xFFFBBF24.toInt(),
        warnBg = 0xFF33260B.toInt(),
        errorColor = 0xFFFB7185.toInt(),
        errorBg = 0xFF3A1824.toInt(),
        ripple = 0x28A78BFA,
        swatchPrimary = 0xFF0F0D1A.toInt(),
        swatchSecondary = 0xFFA78BFA.toInt(),
        chartMutedBar = 0xFF3E306E.toInt(),
        chartEmptyBar = 0xFF231E3A.toInt(),
        chartAvgLine = 0xFF6B5F96.toInt(),
        heatmapLevels = intArrayOf(
            0xFF211D35.toInt(),
            0xFF372A63.toInt(),
            0xFF5B3FA6.toInt(),
            0xFF8B5CF6.toInt(),
            0xFFC4B5FD.toInt()
        )
    )

    val oledGold = ThemePalette(
        id = ThemeId.OLED_GOLD,
        isDark = true,
        canvas = 0xFF000000.toInt(),
        surface = 0xFF101014.toInt(),
        surfaceSubtle = 0xFF1A1A20.toInt(),
        border = 0xFF26262E.toInt(),
        textPrimary = 0xFFF5F5F7.toInt(),
        textSecondary = 0xFF8E8E98.toInt(),
        accent = 0xFFF5A623.toInt(),
        accentSoft = 0xFF2C210E.toInt(),
        accentSecondary = 0xFFFCD34D.toInt(),
        heroStart = 0xFF18140C.toInt(),
        heroEnd = 0xFF0A0A0D.toInt(),
        heroBorder = 0xFF382B14.toInt(),
        heroTitle = 0xFFFFFDF7.toInt(),
        heroMuted = 0xFFB5A78C.toInt(),
        heroChipBg = 0x28F5A623,
        heroChipText = 0xFFFCD34D.toInt(),
        segBg = 0xFF101014.toInt(),
        segActiveBg = 0xFF242018.toInt(),
        segActiveText = 0xFFF5B841.toInt(),
        segInactiveText = 0xFF8A8A94.toInt(),
        navBg = 0xFF08080A.toInt(),
        navInactive = 0xFF72727C.toInt(),
        okColor = 0xFF34D399.toInt(),
        okBg = 0xFF102A22.toInt(),
        warnColor = 0xFFFBBF24.toInt(),
        warnBg = 0xFF33250A.toInt(),
        errorColor = 0xFFF87171.toInt(),
        errorBg = 0xFF361619.toInt(),
        ripple = 0x28F5A623,
        swatchPrimary = 0xFF000000.toInt(),
        swatchSecondary = 0xFFF5A623.toInt(),
        chartMutedBar = 0xFF4D3714.toInt(),
        chartEmptyBar = 0xFF1C1C22.toInt(),
        chartAvgLine = 0xFF78684A.toInt(),
        heatmapLevels = intArrayOf(
            0xFF1C1C22.toInt(),
            0xFF3D2E12.toInt(),
            0xFF785518.toInt(),
            0xFFC9851A.toInt(),
            0xFFFBBF24.toInt()
        )
    )

    fun of(id: ThemeId): ThemePalette = when (id) {
        ThemeId.JADE -> jade
        ThemeId.SWISS -> swiss
        ThemeId.TERRACOTTA -> terracotta
        ThemeId.ROSE -> rose
        ThemeId.SKY -> sky
        ThemeId.OBSIDIAN -> obsidian
        ThemeId.AURORA -> aurora
        ThemeId.OLED_GOLD -> oledGold
    }

    @Suppress("DEPRECATION")
    fun applySystemBars(window: Window, palette: ThemePalette) {
        window.statusBarColor = palette.canvas
        window.navigationBarColor = palette.navBg
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val appearance = if (palette.isDark) 0 else mask
            window.insetsController?.setSystemBarsAppearance(appearance, mask)
        } else {
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val current = window.decorView.systemUiVisibility
            window.decorView.systemUiVisibility = if (palette.isDark) current and flags.inv() else current or flags
        }
    }
}
