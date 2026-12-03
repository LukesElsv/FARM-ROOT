package com.lks.farmroot.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class DcsThemeSpec(
    val id: String,
    val nameRu: String,
    val nameEn: String,
    val isDark: Boolean,
    val bg: Color,
    val bg2: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accent2: Color,
    val accentSoft: Color,
    val border: Color,
    val onAccent: Color,
    val decor: List<String>
)

object DcsThemes {
    val all: List<DcsThemeSpec> = listOf(
        DcsThemeSpec(
            "theme-cream", "Крем-брюле", "Crème Brûlée", false,
            Color(0xFFF7F1E5), Color(0xFFEFE2CC), Color(0xFFFFFDF8), Color(0xFFF3E9D7),
            Color(0xFF3B2E21), Color(0xFF8D7C67), Color(0xFFB4682A), Color(0xFF8F4F1C),
            Color(0x29B4682A), Color(0x2E795A36), Color(0xFFFFFFFF), listOf("🥐", "🍪", "🥛")
        ),
        DcsThemeSpec(
            "theme-chocolate", "Тёмный шоколад", "Dark Chocolate", true,
            Color(0xFF1D1410), Color(0xFF241812), Color(0xFF2A1D15), Color(0xFF33241A),
            Color(0xFFF2E3D2), Color(0xFFB39A82), Color(0xFFE39A55), Color(0xFFC87F3D),
            Color(0x2EE39A55), Color(0x1FFFDCB4), Color(0xFF241505), listOf("🍫", "✨")
        ),
        DcsThemeSpec(
            "theme-cookie", "Печенье", "Cookie", false,
            Color(0xFFF4E7D3), Color(0xFFECD9BD), Color(0xFFFDF6EA), Color(0xFFF0DFC6),
            Color(0xFF4A3320), Color(0xFF977D5F), Color(0xFF7C4A21), Color(0xFF5F3717),
            Color(0x297C4A21), Color(0x33694623), Color(0xFFFFF8EE), listOf("🍪", "🥛")
        ),
        DcsThemeSpec(
            "theme-arthouse", "Арт-хаус", "Arthouse", false,
            Color(0xFFF1EFE9), Color(0xFFE6E3DA), Color(0xFFFBFAF7), Color(0xFFEAE7DF),
            Color(0xFF191714), Color(0xFF6F6A61), Color(0xFFE0332B), Color(0xFFB3241D),
            Color(0x1FE0332B), Color(0x29191714), Color(0xFFFFFFFF), listOf("🎬", "🎞️")
        ),
        DcsThemeSpec(
            "theme-matcha", "Матча-латте", "Matcha Latte", false,
            Color(0xFFEEF2E2), Color(0xFFE2EAD2), Color(0xFFF9FBF2), Color(0xFFE7EEDA),
            Color(0xFF33402A), Color(0xFF7D8A6E), Color(0xFF6D8F4A), Color(0xFF54713A),
            Color(0x2B6D8F4A), Color(0x3354713A), Color(0xFFFFFFFF), listOf("🍵", "🌿")
        ),
        DcsThemeSpec(
            "theme-lavender", "Лаванда", "Lavender", false,
            Color(0xFFF2EEFB), Color(0xFFE7E0F5), Color(0xFFFCFAFF), Color(0xFFEDE7F8),
            Color(0xFF3A3153), Color(0xFF8D84A8), Color(0xFF8B6FC0), Color(0xFF6F55A0),
            Color(0x298B6FC0), Color(0x2E6F55A0), Color(0xFFFFFFFF), listOf("🌸", "🦋")
        ),
        DcsThemeSpec(
            "theme-blueberry", "Черничная ночь", "Blueberry Night", true,
            Color(0xFF131627), Color(0xFF181C33), Color(0xFF1E2340), Color(0xFF262C50),
            Color(0xFFE7EBFF), Color(0xFF9AA3C9), Color(0xFF7AA2FF), Color(0xFF5B86EC),
            Color(0x2E7AA2FF), Color(0x24A0BEFF), Color(0xFF0B1222), listOf("🫐", "✨")
        ),
        DcsThemeSpec(
            "theme-caramel", "Солёная карамель", "Salted Caramel", true,
            Color(0xFF241A12), Color(0xFF2C2016), Color(0xFF322417), Color(0xFF3D2C1C),
            Color(0xFFF6E7D4), Color(0xFFC0A184), Color(0xFFE8A34C), Color(0xFFCF8A31),
            Color(0x2EE8A34C), Color(0x21F0C896), Color(0xFF241505), listOf("🍮", "🍯")
        ),
        DcsThemeSpec(
            "theme-strawberry", "Клубничное молоко", "Strawberry Milk", false,
            Color(0xFFFDEEF2), Color(0xFFF9DDE5), Color(0xFFFFF7F9), Color(0xFFF9E3E9),
            Color(0xFF54293A), Color(0xFFA5798B), Color(0xFFE0608A), Color(0xFFC74A73),
            Color(0x29E0608A), Color(0x2EC74A73), Color(0xFFFFFFFF), listOf("🍓", "🌸")
        ),
        DcsThemeSpec(
            "theme-midnight", "Полуночное какао", "Midnight Cocoa", true,
            Color(0xFF120E0C), Color(0xFF171210), Color(0xFF1E1815), Color(0xFF262019),
            Color(0xFFEFE2D4), Color(0xFFA8937F), Color(0xFFC98F5F), Color(0xFFA8724A),
            Color(0x2BC98F5F), Color(0x1AE6BE96), Color(0xFF1C1208), listOf("☕", "🌙")
        ),
        DcsThemeSpec(
            "theme-cookiejar", "Печеньки и молоко", "Cookie Jar", false,
            Color(0xFFFBF1DE), Color(0xFFF4E4C8), Color(0xFFFFFAF0), Color(0xFFF6E9D2),
            Color(0xFF43301B), Color(0xFF9A7D5A), Color(0xFFC07A3A), Color(0xFF9C5F28),
            Color(0x29C07A3A), Color(0x3396693C), Color(0xFFFFFFFF), listOf("🍪", "🥛", "🥨")
        ),
        DcsThemeSpec(
            "theme-citrus", "Цитрусовый фреш", "Citrus Fresh", false,
            Color(0xFFFFF8E1), Color(0xFFFFEEC2), Color(0xFFFFFDF5), Color(0xFFFDF3D7),
            Color(0xFF4A3A10), Color(0xFFA08A4A), Color(0xFFE8930C), Color(0xFFC67A06),
            Color(0x26E8930C), Color(0x33A0781E), Color(0xFFFFFFFF), listOf("🍋", "🍊", "🍹")
        ),
        DcsThemeSpec(
            "theme-ocean", "Морской бриз", "Ocean Breeze", true,
            Color(0xFF0D2130), Color(0xFF11293B), Color(0xFF153145), Color(0xFF1B3B53),
            Color(0xFFE3F2F7), Color(0xFF8FB0BD), Color(0xFF4CC9C0), Color(0xFF37A89F),
            Color(0x294CC9C0), Color(0x248CC8D2), Color(0xFF062220), listOf("🌊", "🐚", "🫧")
        ),
        DcsThemeSpec(
            "theme-forest", "Лесная чаща", "Forest Grove", true,
            Color(0xFF131F16), Color(0xFF182619), Color(0xFF1E2D20), Color(0xFF253627),
            Color(0xFFE8F0E2), Color(0xFF9DB392), Color(0xFF9CCB7A), Color(0xFF7AA85C),
            Color(0x299CCB7A), Color(0x21B4DCA0), Color(0xFF12200F), listOf("🌲", "🍄", "✨")
        ),
        DcsThemeSpec(
            "theme-space", "Открытый космос", "Deep Space", true,
            Color(0xFF0A0C18), Color(0xFF101327), Color(0xFF161A30), Color(0xFF1D2240),
            Color(0xFFE8EAFF), Color(0xFF9AA0C8), Color(0xFFB18CFF), Color(0xFF8F66E8),
            Color(0x2BB18CFF), Color(0x24BEAAFF), Color(0xFF160F2E), listOf("⭐", "🪐", "✨", "🚀")
        ),
        DcsThemeSpec(
            "theme-candy", "Конфетный дождь", "Candy Rain", false,
            Color(0xFFFFE9F3), Color(0xFFFFD9EA), Color(0xFFFFF5FA), Color(0xFFFDE4F0),
            Color(0xFF5A2340), Color(0xFFB07A96), Color(0xFFE85D9E), Color(0xFFC94080),
            Color(0x26E85D9E), Color(0x2EC8508C), Color(0xFFFFFFFF), listOf("🍬", "🍭", "🧁")
        ),
        DcsThemeSpec(
            "theme-coffee", "Кофейня", "Coffee House", true,
            Color(0xFF1F150F), Color(0xFF271A12), Color(0xFF2C1E14), Color(0xFF362518),
            Color(0xFFF3E5D5), Color(0xFFBDA083), Color(0xFFD99A56), Color(0xFFB97F3F),
            Color(0x2BD99A56), Color(0x1FF0CDA5), Color(0xFF221306), listOf("☕", "🫘", "🍰")
        )
    )

    fun byId(id: String): DcsThemeSpec = all.firstOrNull { it.id == id } ?: all.first()
}

