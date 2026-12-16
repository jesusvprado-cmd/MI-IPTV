package com.suso.miiptv.ui

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.suso.miiptv.data.EpgEntry
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Repo
import com.suso.miiptv.player.PlayerHolder
import com.suso.miiptv.vpn.VpnManager
import kotlinx.coroutines.delay

/** Cabecera de TV en directo: vídeo del canal seleccionado y su guía. */
@Composable
fun LiveHeader(item: Item?, modifier: Modifier = Modifier) {
    // Sin canal elegido todavía (al entrar en TV): se enseña el último que viste, con su logo y su guía,
    // sin ponerlo en marcha (antes, un recuadro negro con «Elige un canal»).
    val last = if (item == null) rememberLastLive() else null
    Row(modifier.fillMaxWidth().padding(start = 14.dp, end = 30.dp, top = 12.dp, bottom = 4.dp)) {
        Box(Modifier.width(288.dp).aspectRatio(16f / 9f)) {
            LivePreviewBox(item, Modifier.fillMaxSize(), hint = last == null)
            if (last != null) LastLiveLogo(last)
        }
        Spacer(Modifier.width(20.dp))
        AnimatedContent(
            targetState = item ?: last,
            transitionSpec = { fadeIn(tween(Motion.FADE_MS)) togetherWith fadeOut(tween(Motion.FADE_MS / 2)) },
            contentKey = { it?.key },
            label = "liveinfo",
            modifier = Modifier.weight(1f).height(162.dp),
        ) { target ->
            LiveInfo(target, isLast = item == null && target != null)
        }
    }
}

/** El último canal visto (si sigue en la lista), para la cabecera de TV antes de elegir uno. */
@Composable
private fun rememberLastLive(): Item? {
    val key = Repo.prefs.lastLive ?: return null
    val dv = Repo.dataVersion
    val st = androidx.compose.runtime.produceState<Item?>(null, key, dv) {
        value = runCatching { Repo.items(com.suso.miiptv.data.Kind.LIVE, null, withHidden = true).firstOrNull { it.key == key } }.getOrNull()
    }
    return st.value
}

/** Logo del último canal visto sobre el recuadro negro de la vista previa. */
@Composable
private fun LastLiveLogo(ch: Item) {
    val logo = remember(ch.key, com.suso.miiptv.data.Logos.version) { com.suso.miiptv.data.Logos.url(ch.name, ch.image) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (logo != null) {
            Box(
                Modifier.width(120.dp).height(76.dp).clip(RoundedCornerShape(8.dp)).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogoImage(logo, Modifier.fillMaxSize().padding(8.dp), fallback = ch.image)
            }
        } else {
            Text(ch.name, color = C.text2, fontSize = Sz.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LiveInfo(item: Item?, isLast: Boolean = false) {
    var epg by remember(item?.key) { mutableStateOf<List<EpgEntry>>(emptyList()) }
    LaunchedEffect(item?.key) {
        if (item == null) return@LaunchedEffect
        delay(300)
        epg = Repo.epg(item)
    }
    Column(Modifier.fillMaxSize()) {
        if (item == null) {
            Text("Elige un canal", color = C.text2, fontSize = Sz.emph)
            return@Column
        }
        Text(item.name, color = Color.White, fontSize = Sz.sub, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        val now = System.currentTimeMillis()
        val cur = epg.firstOrNull { it.start <= now && it.end > now }
        val next = epg.firstOrNull { it.start >= (cur?.end ?: now) }
        if (cur == null) {
            Text("Sin guía de programación", color = C.text2, fontSize = Sz.body, maxLines = 1)
        } else {
            Text("${hm(cur.start)} - ${hm(cur.end)}   ${cur.title}", color = Color.White, fontSize = Sz.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            val frac = ((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
            ProgramBar(frac, Modifier.fillMaxWidth(0.7f))
        }
        if (next != null) {
            Spacer(Modifier.height(5.dp))
            Text("Después  ${hm(next.start)}   ${next.title}", color = C.text2, fontSize = Sz.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Solo la línea de catalogación (género, año, edad), que la guía manda como primera línea corta de la
        // descripción. La sinopsis no: salía cortada. Tampoco «Último canal visto» ni «OK pantalla completa».
        val catalog = remember(cur) { catalogLine(cur?.desc) }
        if (catalog != null) {
            Spacer(Modifier.height(5.dp))
            Text(catalog, color = C.text2, fontSize = Sz.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Recuadro de vídeo que reproduce el canal enfocado (tras una breve pausa al moverse). */
@OptIn(UnstableApi::class)
@Composable
fun LivePreviewBox(item: Item?, modifier: Modifier, hint: Boolean = true) {
    val ctx = LocalContext.current
    val epoch = PlayerHolder.epoch
    val player = remember(epoch) { PlayerHolder.get(ctx) }
    LaunchedEffect(item?.key, epoch) {
        if (item == null) return@LaunchedEffect
        delay(600)
        PlayerHolder.playPreview(ctx, item)
    }
    // Al conectar o desconectar la VPN, el canal se vuelve a abrir por la nueva ruta.
    val vpn = VpnManager.changes
    var lastVpn by remember { mutableIntStateOf(vpn) }
    LaunchedEffect(vpn) {
        if (vpn != lastVpn) {
            lastVpn = vpn
            if (item != null) PlayerHolder.playPreview(ctx, item, force = true)
        }
    }
    DisposableEffect(Unit) {
        onDispose { PlayerHolder.stopPreview() }
    }
    // Círculo de carga propio (verde y fino); el del reproductor sale azul y grueso.
    var buffering by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == androidx.media3.common.Player.STATE_BUFFERING
            }
        }
        buffering = player.playbackState == androidx.media3.common.Player.STATE_BUFFERING
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                }
            },
            onRelease = { v -> v.player = null },
            update = { v ->
                if (v.tag != epoch) {
                    v.player = null
                    v.player = player
                    v.tag = epoch
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        val err = PlayerHolder.previewError
        when {
            item == null -> if (hint) Text("Elige un canal", color = C.text2, fontSize = Sz.body)
            err != null -> Text(err, color = C.text2, fontSize = Sz.body)
            buffering -> androidx.compose.material3.CircularProgressIndicator(
                color = C.gold, strokeWidth = 2.5.dp, modifier = Modifier.size(40.dp),
            )
        }
    }
}

/**
 * Primera línea de la descripción de la guía si es la catalogación (corta y separada de la sinopsis por un salto
 * de línea, p. ej. «Drama · 2019 · +12»); null si la descripción es solo la sinopsis.
 */
internal fun catalogLine(desc: String?): String? {
    val d = desc?.trim() ?: return null
    val nl = d.indexOf('\n')
    if (nl <= 0) return null
    return d.substring(0, nl).trim().takeIf { it.isNotEmpty() && it.length <= 60 }
}

/**
 * Barra del programa en emisión (cabecera de TV, guía y directo), como la del reproductor pero más fina: lo emitido
 * en blanco sobre blanco tenue (2 dp) y un punto verde de 8 dp donde va el programa.
 */
@Composable
internal fun ProgramBar(frac: Float, modifier: Modifier = Modifier) {
    val f = frac.coerceIn(0f, 1f)
    BoxWithConstraints(modifier.height(8.dp), contentAlignment = Alignment.CenterStart) {
        val w = maxWidth
        Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Color(0x33FFFFFF)))
        Box(Modifier.fillMaxWidth(f).height(2.dp).clip(RoundedCornerShape(1.dp)).background(Color.White))
        Box(Modifier.offset(x = (w * f - 4.dp).coerceIn(0.dp, (w - 8.dp).coerceAtLeast(0.dp))).size(8.dp).clip(CircleShape).background(C.gold))
    }
}
