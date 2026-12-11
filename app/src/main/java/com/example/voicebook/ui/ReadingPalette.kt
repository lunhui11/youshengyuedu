package com.example.voicebook.ui

import androidx.compose.ui.graphics.Color

internal enum class ReadingPalette(
    val label: String,
    val paper: Color,
    val ink: Color,
    val muted: Color,
    val highlight: Color
) {
    PAPER("暖白", Color(0xFFF8F3E8), Color(0xFF2A241A), Color(0xFF716653), Color(0xFFEEE0BD)),
    SEPIA("书棕", Color(0xFFEADBBD), Color(0xFF342819), Color(0xFF68543D), Color(0xFFDEC694)),
    MIST("雾绿", Color(0xFFE1EBE2), Color(0xFF20342C), Color(0xFF4F665A), Color(0xFFCBDDCC)),
    NIGHT("夜间", Color(0xFF171915), Color(0xFFDCDACB), Color(0xFFABA998), Color(0xFF383225))
}
