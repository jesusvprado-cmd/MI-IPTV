@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.suso.miiptv.ui

import androidx.compose.foundation.focusGroup

import androidx.compose.ui.focus.focusProperties

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.PlayItem
import com.suso.miiptv.data.Repo
import com.suso.miiptv.player.PlayQueue
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

/** Estado de la portada destacada que se conserva al ir y volver de una ficha. */
internal object HeroState {
    var index by mutableStateOf(0)
    val headers = mutableStateMapOf<String, HeaderInfo>()
}

/** Lo que baja la imagen de la portada por detrás de la primera fila de Inicio. */
private val HERO_BLEED = 110.dp

/** Tiempo de cada destacado: 6 s, también en modo ligero (Mi Box); con 12 s se hacía muy lento. */
private const val SLIDE_MS = 6000

/** Destacados de la portada. */
private const val HERO_COUNT = 8

/**
 * Elige los títulos destacados: los más recientes de las filas de películas y series, alternados (dos películas y
 * una serie). Con [pool] da más de los que caben, para quedarse luego solo con los que tienen logo.
 */
fun heroCandidates(rows: List<HomeRow>, pool: Int = HERO_COUNT): List<Item> {
    val movies = rows.filter { it.kind == Kind.MOVIE }.flatMap { it.items }
        .filter { it.image != null }.sortedByDescending { it.added }.take(pool * 5 / 8)
    val series = rows.filter { it.kind == Kind.SERIES }.flatMap { it.items }
        .filter { it.image != null }.sortedByDescending { it.added }.take(pool * 3 / 8)
    val out = ArrayList<Item>()
    val mi = movies.iterator()
    val si = series.iterator()
    while (mi.hasNext() || si.hasNext()) {
        if (mi.hasNext()) out += mi.next()
        if (mi.hasNext()) out += mi.next()
        if (si.hasNext()) out += si.next()
    }
    return out.distinctBy { it.key }.take(pool)
}

/**
 * Con la clave de TMDB, la portada solo enseña títulos con logo (a petición de Suso): mira, en orden y de dos en dos,
 * hasta 24 candidatos y se queda con los 8 primeros que lo tienen. Mientras busca, el primero de siempre; si ninguno
 * tiene logo (o no hay clave), los de siempre con el título en texto. Los logos ya vistos se guardan, así que la
 * siguiente vez es casi inmediato.
 */
@Composable
fun rememberHeroItems(rows: List<HomeRow>): List<Item> {
    val key = Repo.prefs.tmdbKey
    val plain = remember(rows) { heroCandidates(rows) }
    if (key.isBlank()) return plain
    val pool = remember(rows) { heroCandidates(rows, pool = 24) }
    var found by remember(rows, key) { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(rows, key) {
        val out = ArrayList<Item>()
        for (chunk in pool.chunked(2)) {
            val got = kotlinx.coroutines.coroutineScope {
                chunk.map { x ->
                    async {
                        HeroState.headers[x.key]?.takeIf { it.logo != null || it.logoChecked }
                            ?: loadHeader(x, withLogo = true).copy(logoChecked = true).also { HeroState.headers[x.key] = it }
                    }
                }.map { it.await() }
            }
            chunk.zip(got).forEach { (x, h) -> if (h.logo != null) out += x }
            if (out.isNotEmpty()) found = out.take(HERO_COUNT).toList()
            if (out.size >= HERO_COUNT) break
        }
        if (out.isEmpty()) found = plain
    }
    return found ?: plain.take(1)
}

/** Portada grande de Inicio: imagen de fondo, título, nota, sinopsis y botones. Pasa sola cada pocos segundos. */
@Composable
fun HeroCarousel(items: List<Item>) {
    if (items.isEmpty()) return
    val ctx = LocalContext.current
    val n = items.size
    val index = HeroState.index.let { if (it in 0 until n) it else 0 }
    val item = items[index]
    var firstFocused by remember { mutableStateOf(false) }
    var lastFocused by remember { mutableStateOf(false) }
    val focused = firstFocused || lastFocused

    // Carga los datos (fondo, sinopsis) del destacado actual y del siguiente.
    LaunchedEffect(index, items) {
        for (x in listOf(items[index], items[(index + 1) % n])) {
            if (!HeroState.headers.containsKey(x.key)) HeroState.headers[x.key] = loadHeader(x, withLogo = true).copy(logoChecked = true)
        }
    }
    // Avance automático; se para mientras tienes el foco en la portada.
    val progress = remember(index) { Animatable(0f) }
    // Con «n» en la clave: mientras se buscan los títulos con logo la portada empieza con uno solo, y al pasar de
    // 1 a 1 el índice no cambiaba, así que el temporizador no volvía a arrancar y la portada se quedaba parada.
    LaunchedEffect(index, focused, n) {
        if (focused) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        // Con un reloj propio (no una animación): si el aparato tiene las animaciones desactivadas
        // (opciones de desarrollador), una animación dura 0 s y los destacados pasaban a toda velocidad.
        val start = android.os.SystemClock.elapsedRealtime()
        while (true) {
            val f = (android.os.SystemClock.elapsedRealtime() - start).toFloat() / SLIDE_MS
            progress.snapTo(f.coerceAtMost(1f))
            if (f >= 1f) break
            delay(if (com.suso.miiptv.data.Perf.light) 200 else 50)
        }
        HeroState.index = (index + 1) % n
    }

    val h = HeroState.headers[item.key]
    val image = h?.image ?: item.image
    // Con el foco en la portada, se ve entera (el título no queda cortado por arriba).
    LaunchedEffect(focused) {
        if (focused) {
            delay(40)
            runCatching { scrollHomeToTop() }
        }
    }

    val heroAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (HomeFocus.row != null) 0.5f else 1f, tween(420), label = "heroa",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 300.dp)
            .onPreviewKeyEvent { e ->
                if (!focused || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.key == Key.DirectionLeft && firstFocused -> {
                        HeroState.index = (index - 1 + n) % n
                        true
                    }
                    e.key == Key.DirectionRight && lastFocused -> {
                        HeroState.index = (index + 1) % n
                        true
                    }
                    else -> false
                }
            },
    ) {
        // Como en Pepino+: la imagen ocupa toda la portada y se oscurece solo donde hace falta para leer: a la izquierda
        // (bajo el texto) y un poco arriba; se funde con el fondo por abajo. Velos encima, sin máscaras (más ligero).
        val compact = isNarrowTouch()
        val page = C.bg
        // La imagen baja HERO_BLEED por debajo de la portada, por detrás del principio de la primera fila («Seguir
        // viendo»), sin mover nada: la portada parece más grande. La fila se pinta encima (va después en la lista).
        val bleed = if (compact) 0.dp else HERO_BLEED
        Box(
            Modifier.matchParentSize().layout { m, c ->
                val extra = bleed.roundToPx()
                val p = m.measure(c.copy(minHeight = c.maxHeight + extra, maxHeight = c.maxHeight + extra))
                layout(c.maxWidth, c.maxHeight) { p.place(0, 0) }
            }
        ) {
        Crossfade(
            targetState = image,
            animationSpec = tween(700),
            label = "heroimg",
            modifier = Modifier.fillMaxSize(),
        ) { u ->
            if (u != null) {
                // Encuadre hacia arriba: la franja es muy ancha y recorta la imagen por arriba y por abajo; centrada, a
                // veces cortaba la cabeza del protagonista (las caras suelen ir en el tercio de arriba).
                AsyncImage(
                    model = u, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = androidx.compose.ui.BiasAlignment(0f, -0.7f),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            Modifier.matchParentSize().background(
                if (compact) Brush.horizontalGradient(0f to page.copy(alpha = 0.7f), 1f to page.copy(alpha = 0.55f))
                else Brush.horizontalGradient(
                    0f to page,
                    0.3f to page.copy(alpha = 0.85f),
                    0.55f to page.copy(alpha = 0.4f),
                    0.8f to Color.Transparent,
                )
            )
        )
        Box(
            Modifier.matchParentSize().background(
                // Abajo, donde va la primera fila, más oscuro para que su título y sus carátulas se lean bien.
                if (bleed > 0.dp) Brush.verticalGradient(
                    // Arriba también se funde con el fondo (antes, borde recto bajo el menú).
                    0f to page, 0.06f to page.copy(alpha = 0.6f), 0.18f to Color.Transparent, 0.45f to Color.Transparent,
                    0.72f to page.copy(alpha = 0.6f), 0.88f to page.copy(alpha = 0.88f), 1f to page,
                )
                else Brush.verticalGradient(0f to page.copy(alpha = 0.6f), 0.18f to Color.Transparent, 0.5f to Color.Transparent, 1f to page)
            )
        )
        // Con el cursor en las filas, la portada se apaga cubriéndola con el color del fondo, no con transparencia:
        // con transparencia se veía el borde de abajo de la imagen como un corte seco a negro.
        Box(Modifier.fillMaxSize().drawBehind { drawRect(page.copy(alpha = 1f - heroAlpha)) })
        }

        Column(
            Modifier
                .align(Alignment.TopStart)
                .graphicsLayer { alpha = heroAlpha }
                .padding(start = sideGap(), end = sideGap(), top = 14.dp, bottom = 8.dp)
                .fillMaxWidth(if (compact) 1f else 0.52f),
        ) {
            AnimatedContent(
                targetState = item.key,
                transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(200)) },
                label = "herotext",
            ) { key ->
                val it2 = items.firstOrNull { it.key == key } ?: item
                val hh = HeroState.headers[key]
                Column {
                    // Solo el título y, debajo, «Serie/Película · año · género · ★ nota». Sin duración, sin sinopsis y
                    // sin las etiquetas NUEVO o FHD, para una portada más limpia (a petición de Suso).
                    // Como en Pepino+: el logo del título (TMDB) si lo hay; si no, o si no carga, el título en texto.
                    var logoFailed by remember(key) { mutableStateOf(false) }
                    val logo = hh?.logo
                    // Siempre la misma altura (logo alto, bajito o título en texto), pegado abajo: la nota y los botones no
                    // suben ni bajan al pasar de un destacado a otro.
                    Box(Modifier.height(96.dp), contentAlignment = Alignment.BottomStart) {
                        if (logo != null && !logoFailed) {
                            AsyncImage(
                                model = logo,
                                contentDescription = hh?.title,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.BottomStart,
                                onError = { logoFailed = true },
                                modifier = Modifier.heightIn(max = 96.dp).widthIn(max = 340.dp),
                            )
                        } else Text(
                            hh?.title ?: displayTitle(it2.name),
                            color = C.gold, fontSize = Sz.title, fontWeight = FontWeight.ExtraBold,
                            lineHeight = 35.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val rating = ratingOf(it2) ?: hh?.rating?.replace(',', '.')?.toFloatOrNull()?.takeIf { it > 0 }
                        ?.let { String.format(java.util.Locale("es", "ES"), "%.1f", if (it > 10) it / 10 else it) }
                    val kindWord = if (it2.kind == Kind.SERIES) "Serie" else "Película"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOfNotNull(kindWord, (hh?.shortMeta ?: hh?.meta)?.takeIf { it.isNotBlank() }).joinToString(" · "),
                            color = C.text2, fontSize = Sz.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        // La nota al final, en el mismo gris (sin verde, a petición de Suso).
                        // Edad recomendada (TMDB, España) y nota al final.
                        val tail = listOfNotNull(hh?.age, rating?.let { "★ $it" }).joinToString(" · ")
                        if (tail.isNotEmpty()) Text(" · $tail", color = C.text2, fontSize = Sz.body, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            val playFr = remember { androidx.compose.ui.focus.FocusRequester() }
            Row(
                // Al bajar desde el menú (o subir desde las filas) el cursor entra siempre por «Reproducir».
                Modifier
                    .focusProperties { enter = { playFr.orDefault() } }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // «Ver», o «Continuar» si ya la empezaste (película a medias o serie con algún episodio en curso).
                val started = remember(Repo.prefs.version, item.key) {
                    if (item.kind == Kind.SERIES) Repo.prefs.progressList().any { it.play.key.startsWith("EP|${item.id}|") }
                    else Repo.prefs.progress(item.key) != null
                }
                val playLabel = if (started) "Continuar" else "Ver"
                Box(Modifier.trackFocus { f -> firstFocused = f }) {
                    TvButton(playLabel, "hero_play", icon = Icons.Filled.PlayArrow, filled = true, focusRequester = playFr) {
                        if (item.kind == Kind.MOVIE) playMovie(ctx, item, h) else Actions.open(item)
                    }
                }
                Box(Modifier.trackFocus { f -> lastFocused = f }) {
                    TvButton("Más info", "hero_info") { Actions.open(item) }
                }
            }
            Spacer(Modifier.height(18.dp))
            // Indicador de páginas: solo puntitos quietos (la actual en verde), sin la barrita que se iba llenando con el
            // tiempo (a petición de Suso: lo que se mueve distrae de la imagen). Dicen que hay más títulos y en cuál estás.
            if (n > 1) Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until n) {
                    Box(
                        Modifier.size(5.dp).background(
                            if (i == index) C.gold else Color.White.copy(alpha = 0.35f),
                            androidx.compose.foundation.shape.CircleShape,
                        )
                    )
                }
            }
        }
    }
}

private fun playMovie(ctx: android.content.Context, item: Item, h: HeaderInfo?) {
    try {
        val pos = Repo.prefs.progress(item.key)?.pos ?: 0L
        PlayQueue.start(
            ctx,
            listOf(PlayItem(item.key, h?.title ?: item.name, h?.meta?.ifBlank { null }, item.image, Repo.streamUrl(item), false)),
            0,
            pos,
        )
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Actions.toast(ctx, e.message ?: "No se puede reproducir")
    }
}

/** Avisa cuando algo dentro de este bloque gana o pierde el foco. */
private fun Modifier.trackFocus(onChange: (Boolean) -> Unit): Modifier =
    this.onFocusChanged { s -> onChange(s.hasFocus) }
