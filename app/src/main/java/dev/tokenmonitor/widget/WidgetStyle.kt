package dev.tokenmonitor.widget

internal data class WidgetPalette(
    val isDarkCard: Boolean,
    val outerBgRes: Int,
    val subCardBgRes: Int,
    val chipBgRes: Int,
    val warnChipBgRes: Int,
    val textPrimary: Int,
    val textMuted: Int,
    val accent: Int,
    val chipText: Int,
    val refreshBtnBg: Int,
    val divider: Int,
    val track: Int,
    val subCardColorInt: Int,
    val okColor: Int,
    val warnColor: Int,
    val errorColor: Int
) {
    fun levelColor(level: WidgetMetricLevel): Int = when (level) {
        WidgetMetricLevel.OK -> okColor
        WidgetMetricLevel.WARN -> warnColor
        WidgetMetricLevel.ERROR -> errorColor
        WidgetMetricLevel.MUTED -> textMuted
    }
}

internal object WidgetThemes {
    fun of(themeId: ThemeId, translucent: Boolean): WidgetPalette = when (themeId) {
        ThemeId.JADE -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_jade_glass else R.drawable.widget_bg_jade_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_jade_glass else R.drawable.widget_sub_jade_solid,
            chipBgRes = R.drawable.widget_chip_jade,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFF7FCFA.toInt(),
            textMuted = 0xFFB4DDD0.toInt(),
            accent = 0xFF5EEAD4.toInt(),
            chipText = 0xFFE4F7F0.toInt(),
            refreshBtnBg = 0x22FFFFFF,
            divider = 0x2EB4DDD0,
            track = 0x29FFFFFF,
            subCardColorInt = if (translucent) 0x1AFFFFFF else 0x14FFFFFF,
            okColor = 0xFF34D399.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFF87171.toInt()
        )
        ThemeId.OBSIDIAN -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_obsidian_glass else R.drawable.widget_bg_obsidian_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_obsidian_glass else R.drawable.widget_sub_obsidian_solid,
            chipBgRes = R.drawable.widget_chip_obsidian,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFF0F6FC.toInt(),
            textMuted = 0xFF8B9BB0.toInt(),
            accent = 0xFF2DD4BF.toInt(),
            chipText = 0xFF2DD4BF.toInt(),
            refreshBtnBg = 0x222DD4BF,
            divider = 0x2994A3B8,
            track = 0x1FFFFFFF,
            subCardColorInt = if (translucent) 0x18FFFFFF else 0xFF233245.toInt(),
            okColor = 0xFF2DD4BF.toInt(),
            warnColor = 0xFFF59E0B.toInt(),
            errorColor = 0xFFF87171.toInt()
        )
        ThemeId.SWISS -> WidgetPalette(
            isDarkCard = false,
            outerBgRes = if (translucent) R.drawable.widget_bg_swiss_glass else R.drawable.widget_bg_swiss_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_swiss_glass else R.drawable.widget_sub_swiss_solid,
            chipBgRes = R.drawable.widget_chip_swiss,
            warnChipBgRes = R.drawable.widget_chip_warn_light,
            textPrimary = 0xFF0F172A.toInt(),
            textMuted = 0xFF64748B.toInt(),
            accent = 0xFF2563EB.toInt(),
            chipText = 0xFF1D4ED8.toInt(),
            refreshBtnBg = 0xFFEFF6FF.toInt(),
            divider = 0xFFE2E8F0.toInt(),
            track = 0xFFE2E8F0.toInt(),
            subCardColorInt = 0xFFE2E8F0.toInt(),
            okColor = 0xFF16A34A.toInt(),
            warnColor = 0xFFD99B00.toInt(),
            errorColor = 0xFFDC2626.toInt()
        )
        ThemeId.TERRACOTTA -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_terracotta_glass else R.drawable.widget_bg_terracotta_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_terracotta_glass else R.drawable.widget_sub_terracotta_solid,
            chipBgRes = R.drawable.widget_chip_terracotta,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFFFF9F5.toInt(),
            textMuted = 0xFFEAC8BB.toInt(),
            accent = 0xFFFFAC8C.toInt(),
            chipText = 0xFFFDEEE8.toInt(),
            refreshBtnBg = 0x22FFFFFF,
            divider = 0x2EEAC8BB,
            track = 0x29FFFFFF,
            subCardColorInt = if (translucent) 0x1AFFFFFF else 0x14FFFFFF,
            okColor = 0xFF4ADE80.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFF87171.toInt()
        )
        ThemeId.ROSE -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_rose_glass else R.drawable.widget_bg_rose_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_rose_glass else R.drawable.widget_sub_rose_solid,
            chipBgRes = R.drawable.widget_chip_rose,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFFFF7FA.toInt(),
            textMuted = 0xFFF0C2D0.toInt(),
            accent = 0xFFFDA4AF.toInt(),
            chipText = 0xFFFFEAF0.toInt(),
            refreshBtnBg = 0x22FFFFFF,
            divider = 0x2EF0C2D0,
            track = 0x29FFFFFF,
            subCardColorInt = if (translucent) 0x1AFFFFFF else 0x14FFFFFF,
            okColor = 0xFF4ADE80.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFFCA5A5.toInt()
        )
        ThemeId.SKY -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_sky_glass else R.drawable.widget_bg_sky_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_sky_glass else R.drawable.widget_sub_sky_solid,
            chipBgRes = R.drawable.widget_chip_sky,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFF5FBFF.toInt(),
            textMuted = 0xFFB5DCF2.toInt(),
            accent = 0xFF7DD3FC.toInt(),
            chipText = 0xFFE6F6FF.toInt(),
            refreshBtnBg = 0x22FFFFFF,
            divider = 0x2EB5DCF2,
            track = 0x29FFFFFF,
            subCardColorInt = if (translucent) 0x1AFFFFFF else 0x14FFFFFF,
            okColor = 0xFF34D399.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFF87171.toInt()
        )
        ThemeId.AURORA -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_aurora_glass else R.drawable.widget_bg_aurora_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_aurora_glass else R.drawable.widget_sub_aurora_solid,
            chipBgRes = R.drawable.widget_chip_aurora,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFF5F3FF.toInt(),
            textMuted = 0xFFA89EC9.toInt(),
            accent = 0xFFC4B5FD.toInt(),
            chipText = 0xFFC4B5FD.toInt(),
            refreshBtnBg = 0x22A78BFA,
            divider = 0x29A78BFA,
            track = 0x1FFFFFFF,
            subCardColorInt = if (translucent) 0x18FFFFFF else 0xFF251E42.toInt(),
            okColor = 0xFF34D399.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFFB7185.toInt()
        )
        ThemeId.OLED_GOLD -> WidgetPalette(
            isDarkCard = true,
            outerBgRes = if (translucent) R.drawable.widget_bg_oled_gold_glass else R.drawable.widget_bg_oled_gold_solid,
            subCardBgRes = if (translucent) R.drawable.widget_sub_oled_gold_glass else R.drawable.widget_sub_oled_gold_solid,
            chipBgRes = R.drawable.widget_chip_oled_gold,
            warnChipBgRes = R.drawable.widget_chip_warn_dark,
            textPrimary = 0xFFFFFDF7.toInt(),
            textMuted = 0xFFB5A78C.toInt(),
            accent = 0xFFFCD34D.toInt(),
            chipText = 0xFFFCD34D.toInt(),
            refreshBtnBg = 0x22F5A623,
            divider = 0x29F5A623,
            track = 0x1FFFFFFF,
            subCardColorInt = if (translucent) 0x18FFFFFF else 0xFF1A1814.toInt(),
            okColor = 0xFF34D399.toInt(),
            warnColor = 0xFFFBBF24.toInt(),
            errorColor = 0xFFF87171.toInt()
        )
    }
}
