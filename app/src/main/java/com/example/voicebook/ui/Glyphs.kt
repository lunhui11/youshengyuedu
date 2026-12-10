package com.example.voicebook.ui

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

enum class Glyph(val path: String, val filled: Boolean = false) {
    BACK("M14,6 L8,12 L14,18 M8,12 L21,12"),
    PLAY("M8,5.5 L8,18.5 L19,12 Z", true),
    PAUSE("M8,6 L8,18 M16,6 L16,18"),
    STOP("M6,6 L18,6 L18,18 L6,18 Z", true),
    NEXT("M8,6 L15,12 L8,18 M19,6 L19,18"),
    PREVIOUS("M16,6 L9,12 L16,18 M5,6 L5,18"),
    PLUS("M12,5 L12,19 M5,12 L19,12"),
    SOUND("M3,10 L7,10 L12,6 L12,18 L7,14 L3,14 Z M16,8 Q20,12 16,16 M19,5 Q25,12 19,19"),
    SEARCH("M17,10 A7,7 0,1 1,3 10 A7,7 0,1 1,17 10 M15,15 L21,21"),
    CHECK("M5,12 L9,16 L19,6"),
    CHEVRON("M9,6 L15,12 L9,18"),
    SETTINGS("M3,7 L21,7 M3,17 L21,17 M9,4 L9,10 M15,14 L15,20"),
    LIST("M8,6 L21,6 M8,12 L21,12 M8,18 L21,18 M3,6 L4,6 M3,12 L4,12 M3,18 L4,18"),
    TEXT("M3,18 L8,5 L13,18 M5,13 L11,13 M14,18 L18,9 L22,18 M16,15 L20,15"),
    CLOSE("M6,6 L18,18 M18,6 L6,18"),
    PEOPLE("M9,4 A3,3 0,1 1,9 10 A3,3 0,1 1,9 4 M3,20 L3,17 Q9,11 15,17 L15,20 M17,5 Q23,8 17,11 M18,14 Q22,15 22,20")
}

@Composable fun GlyphIcon(glyph: Glyph, label: String?, modifier: Modifier = Modifier) {
    val vector = remember(glyph) {
        ImageVector.Builder(glyph.name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(glyph.path).toNodes(),
            fill = if (glyph.filled) SolidColor(Color.White) else null,
            stroke = if (glyph.filled) null else SolidColor(Color.White),
            strokeLineWidth = if (glyph == Glyph.PAUSE) 2.7f else 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        ).build()
    }
    Icon(vector, contentDescription = label, modifier = modifier)
}
