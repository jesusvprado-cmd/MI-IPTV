package com.suso.miiptv.player

import androidx.compose.foundation.layout.wrapContentWidth
import com.suso.miiptv.ui.Sz
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.suso.miiptv.data.Logos
import com.suso.miiptv.ui.ChannelLogoImage
import com.suso.miiptv.data.PlayItem
import com.suso.miiptv.ui.C
import com.suso.miiptv.ui.fmtTime
import com.suso.miiptv.ui.hm

// Capas sobre el vídeo: información del directo, barra de tiempo, aviso de siguiente episodio y etiquetas.

/** Aviso de siguiente episodio con la cuenta atrás (lee la posición aquí, no en toda la pantalla). */
@Composable
internal fun NextEpisodeCard(ctl: PlayerCtl, modifier: Modifier) {
    val nextTitle = ctl.items.getOrNull(ctl.index + 1)?.title ?: return
    val remaining = ctl.duration - ctl.position
    Column(
        modifier
            .width(360.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xEE0B140D))
            .border(1.dp, C.gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(18.dp),
    ) {
        Text("Siguiente episodio en ${(remaining / 1000).coerceAtLeast(0)} s", color = C.gold, fontSize = Sz.body, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(nextTitle, color = Color.White, fontSize = Sz.emph, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text("OK: verlo ya  ·  Atrás: quedarse", color = C.text2, fontSize = Sz.small)
    }
}

/** Barra inferior del directo: canal, programa actual con su progreso y el siguiente. */
@Composable
internal fun LiveOverlay(ctl: PlayerCtl, item: PlayItem, fav: Boolean, onFav: () -> Unit, icon: Int?, onIcon: (Int) -> Unit) {
    val now = System.currentTimeMillis()
    val cur = ctl.epg.firstOrNull { it.start <= now && it.end > now }
    val next = ctl.epg.firstOrNull { it.start >= (cur?.end ?: now) }
    val number = item.channel?.num?.takeIf { it > 0 } ?: (ctl.index + 1)
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(280.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0x99000000), 1f to Color(0xF2000000)))
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(120.dp).height(76.dp).clip(RoundedCornerShape(8.dp))
                    .background(
                        Logos.url(item.title, item.image).let { u ->
                            if (u != null) Color.White else Color(0x33FFFFFF)
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val logo = remember(item.key, Logos.version) { Logos.url(item.title, item.image) }
                if (logo != null) {
                    ChannelLogoImage(logo, Modifier.fillMaxSize().padding(8.dp), fallback = item.image)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$number", color = C.gold, fontSize = Sz.sub, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Text(item.title, color = Color.White, fontSize = Sz.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // Las etiquetas técnicas (FHD, 5.1...) están en el panel de Reproducción, no aquí.
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorito",
                        tint = if (fav) C.fav else C.text2,
                        modifier = Modifier.size(24.dp).focusProperties { canFocus = false }.clickable { onFav() },
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (cur != null) {
                    Text("${hm(cur.start)} - ${hm(cur.end)}   ${cur.title}", color = Color.White, fontSize = Sz.emph, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    val frac = ((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                    val left = ((cur.end - now) / 60_000).coerceAtLeast(0)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.fillMaxWidth(0.55f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x40FFFFFF))) {
                            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(C.gold))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(if (left > 0) "Quedan $left min" else "Terminando", color = C.text2, fontSize = Sz.small)
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text("Sin guía de programación", color = C.text2, fontSize = Sz.emph)
                }
                if (next != null) {
                    Text("Después  ${hm(next.start)}   ${next.title}", color = C.text2, fontSize = Sz.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Sin textos de ayuda: los iconos de audio, subtítulos y reproducción (▶ lleva el cursor a ellos).
                Spacer(Modifier.height(10.dp))
                ControlIcons(icon, onIcon)
            }
        }
    }
}

/** Barra inferior de películas y series, como en la captura: carátula, título dorado y barra dorada. */
@Composable
internal fun VodOverlay(ctl: PlayerCtl, item: PlayItem, icon: Int?, onIcon: (Int) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(320.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0x99000000), 1f to Color(0xF2000000)))
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 30.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (item.image != null) {
                AsyncImage(
                    model = item.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(96.dp).height(140.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title, color = C.gold, fontSize = Sz.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // Las etiquetas técnicas (FHD, 5.1...) están en el panel de Reproducción, no aquí.
                }
                item.subtitle?.let {
                    Text(it, color = C.text3, fontSize = Sz.emph, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (ctl.duration > 0) {
                    val rest = ((ctl.duration - ctl.position).coerceAtLeast(0) / ctl.speed.coerceAtLeast(0.25f)).toLong()
                    Text("Termina a las ${hm(System.currentTimeMillis() + rest)}", color = C.text2, fontSize = Sz.body)
                }
                Spacer(Modifier.height(16.dp))
                // Como en Pepino+: los tiempos a los lados de la barra, lo que llevas y lo que queda.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shownPos = ctl.scrubPos ?: ctl.position
                    Text(
                        fmtTime(shownPos), color = if (ctl.scrubPos != null) C.gold else Color.White, fontSize = Sz.body,
                        modifier = Modifier.widthIn(min = 64.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    val frac = if (ctl.duration > 0) (shownPos.toFloat() / ctl.duration).coerceIn(0f, 1f) else 0f
                    SeekBar(
                        frac, Modifier.weight(1f), preview = ctl.scrubPos,
                        onScrub = { f -> ctl.scrubToFraction(f) }, onScrubEnd = { ctl.commitScrub() },
                    ) { f -> ctl.seekToFraction(f) }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (ctl.duration > 0) "-" + fmtTime(ctl.duration - shownPos) else "",
                        color = Color.White, fontSize = Sz.body, textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 64.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                // Debajo, sin textos de ayuda: play/pausa y los iconos de audio, subtítulos y reproducción.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (ctl.isPlaying) PlayerIcons.Pause else PlayerIcons.Play,
                        contentDescription = if (ctl.isPlaying) "Pausa" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp).focusProperties { canFocus = false }.clickable { ctl.togglePlay() },
                    )
                    Spacer(Modifier.width(28.dp))
                    ControlIcons(icon, onIcon)
                }
            }
        }
    }
}

@Composable
internal fun SeekBar(
    fraction: Float,
    modifier: Modifier,
    preview: Long? = null,
    onScrub: (Float) -> Unit = {},
    onScrubEnd: () -> Unit = {},
    onSeek: (Float) -> Unit,
) {
    BoxWithConstraints(
        modifier
            .height(if (com.suso.miiptv.data.Device.touch) 32.dp else 20.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> if (size.width > 0) onSeek(o.x / size.width) }
            }
            // Arrastrar el dedo por la barra: se ve el minuto al que irá y salta al soltar.
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> if (size.width > 0) onScrub(o.x / size.width) },
                    onDragEnd = { onScrubEnd() },
                    onDragCancel = { onScrubEnd() },
                ) { change, _ ->
                    change.consume()
                    if (size.width > 0) onScrub(change.position.x / size.width)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val w = maxWidth
        // Minuto al que vas, sobre la barra, mientras avanzas o retrocedes.
        if (preview != null) {
            val tw = 76.dp
            val x = ((w * fraction) - tw / 2).coerceIn(0.dp, (w - tw).coerceAtLeast(0.dp))
            Box(
                Modifier
                    .offset(x = x)
                    .layout { measurable, constraints ->
                        val pl = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                        layout(pl.width, 0) { pl.place(0, -pl.height - 10.dp.roundToPx()) }
                    }
                    .width(tw),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    fmtTime(preview), color = Color.White, fontSize = Sz.small, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.wrapContentWidth(unbounded = true).clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC111111)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        // Como en Pepino+: barra fina, lo visto en blanco y solo el punto en verde (el punto es lo que mueves).
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)))
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
        Box(
            Modifier
                .offset(x = (w * fraction) - 6.dp)
                .size(12.dp)
                .clip(CircleShape)
                .background(C.gold)
        )
    }
}

/** Etiquetas pequeñas junto al título (FHD, 5.1, DOLBY...): borde fino y texto blanco suave, legibles sobre cualquier imagen. */
@Composable
internal fun StreamBadges(badges: List<String>) {
    if (badges.isEmpty()) return
    Row(Modifier.padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        badges.forEach { b ->
            val sound = b == "DOLBY" || b == "DD+" || b == "ATMOS" || b == "DTS"
            Box(
                Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text(
                    b, color = Color.White.copy(alpha = 0.85f), fontSize = Sz.label, lineHeight = 11.sp,
                    style = androidx.compose.ui.text.TextStyle(
                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                    ),
                    fontWeight = if (sound) FontWeight.ExtraBold else FontWeight.Bold,
                    letterSpacing = if (sound) 1.sp else 0.5.sp,
                )
            }
        }
    }
}
