package com.suso.miiptv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.suso.miiptv.ui.C

// Iconos del reproductor, como en Pepino+: play/pausa rellenos y los de abajo (audio, subtítulos, reproducción)
// solo con líneas.

internal object PlayerIcons {
    val Play = filled("play", "M8,5v14l11,-7z")
    val Pause = filled("pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    val Audio = line(
        "line_audio",
        "M4,9.5H7.5L12,5.5V18.5L7.5,14.5H4Z M15.5,9.5A3.5,3.5 0,0 1,15.5,14.5 M18,7A7,7 0,0 1,18,17",
    )
    val Subtitles = line(
        "line_subtitles",
        "M4,5.5H20a1,1 0,0 1,1,1V17.5a1,1 0,0 1,-1,1H4a1,1 0,0 1,-1,-1V6.5a1,1 0,0 1,1,-1Z " +
            "M6.5,12H10 M12.5,12H17.5 M6.5,15H14.5",
    )
    val Settings = line(
        "line_settings",
        "M4,7H12 M16,7H20 M16,7A2,2 0,1 1,12,7A2,2 0,1 1,16,7Z " +
            "M4,17H7 M11,17H20 M11,17A2,2 0,1 1,7,17A2,2 0,1 1,11,17Z",
    )

    private fun filled(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.White))
            .build()

    private fun line(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}

/** Paneles del reproductor, uno por icono de abajo. */
internal const val PANEL_AUDIO = 0
internal const val PANEL_SUBTITLES = 1
internal const val PANEL_PLAYBACK = 2
internal const val PANEL_COUNT = 3

/**
 * Fila de iconos de abajo: audio, subtítulos y reproducción. [selected] es el icono con el cursor (null = ninguno);
 * el cursor es «virtual» (lo mueve el reproductor con ◀ ▶), así nunca se pierde el foco en la Mi Box.
 */
@Composable
internal fun ControlIcons(selected: Int?, onOpen: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ControlIcon(PlayerIcons.Audio, "Audio", selected == PANEL_AUDIO) { onOpen(PANEL_AUDIO) }
        Spacer(Modifier.width(10.dp))
        ControlIcon(PlayerIcons.Subtitles, "Subtítulos", selected == PANEL_SUBTITLES) { onOpen(PANEL_SUBTITLES) }
        Spacer(Modifier.width(10.dp))
        ControlIcon(PlayerIcons.Settings, "Reproducción", selected == PANEL_PLAYBACK) { onOpen(PANEL_PLAYBACK) }
    }
}

/** Icono de abajo: blanco suave; con el cursor, verde sobre el recuadro tenue, como en los menús. */
@Composable
private fun ControlIcon(icon: ImageVector, label: String, focused: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (focused) C.focusFill else Color.Transparent)
            .focusProperties { canFocus = false }
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (focused) C.gold else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(26.dp),
        )
    }
}
