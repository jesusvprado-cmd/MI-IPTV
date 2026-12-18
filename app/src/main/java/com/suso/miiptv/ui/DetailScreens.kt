package com.suso.miiptv.ui

import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.suso.miiptv.data.Episode
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.MovieDetail
import com.suso.miiptv.data.PlayItem
import com.suso.miiptv.data.Prefs
import com.suso.miiptv.data.Repo
import com.suso.miiptv.data.SeriesDetail
import com.suso.miiptv.player.PlayQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------- Piezas comunes ----------------

/** Lo que se muestra en la cabecera de una ficha (la película o serie, o un título relacionado). */
internal data class HeaderInfo(
    val key: String,
    val title: String,
    val meta: String,
    val rating: String?,
    val plot: String?,
    val director: String?,
    val cast: String?,
    val image: String?,
    /** «año · género», sin la duración: para la portada de Inicio. */
    val shortMeta: String? = null,
    /** Logo del título (TMDB), para la portada de Inicio en lugar del título en texto. */
    val logo: String? = null,
    /** La imagen es la carátula vertical (no hay fondo horizontal): se enseña entera a la derecha, sin ampliarla. */
    val poster: Boolean = false,
    /** Aún se está buscando el logo (solo la primera vez, como mucho 1,5 s): el hueco del título se queda vacío. */
    val logoPending: Boolean = false,
    /** Edad recomendada en España («+16», «TP»), de TMDB. */
    val age: String? = null,
    /** Ya se ha buscado el logo (aunque no lo tenga), para no volver a pedirlo. */
    val logoChecked: Boolean = false,
)

private fun plotLines(text: String?): String? = text?.replace("\\n", "\n")

private fun MovieDetail.header() = HeaderInfo(
    key = item.key,
    title = withoutYear(title, year),
    meta = listOfNotNull(year, duration, genre?.replace(",", " /")).joinToString(" · "),
    rating = rating?.takeIf { it != "0" && it != "0.0" },
    plot = plotLines(plot),
    director = director,
    cast = cast,
    image = backdrop ?: poster ?: item.image,
    poster = backdrop == null,
    shortMeta = listOfNotNull(year, genre?.replace(",", " /")).joinToString(" · "),
)

// Si el proveedor no da el año pero va en el nombre («Suits… (2011)»), se pasa a la línea de datos.
private fun SeriesDetail.header() = HeaderInfo(
    key = item.key,
    title = withoutYear(title, year ?: tmdbYear(null, title)),
    meta = listOfNotNull(year ?: tmdbYear(null, title), genre?.replace(",", " /")).joinToString(" · "),
    rating = rating?.takeIf { it != "0" && it != "0.0" },
    plot = plotLines(plot),
    director = null,
    cast = cast,
    image = backdrop ?: poster ?: item.image,
    poster = backdrop == null,
)

/** «La otra madre (2026)» → «La otra madre» cuando el año ya sale debajo («2026 · Terror»). */
internal fun withoutYear(title: String, year: String?): String {
    if (year.isNullOrBlank()) return title
    val t = title.replace(Regex("""\s*[(\[]\s*""" + Regex.escape(year.trim()) + """\s*[)\]]\s*$"""), "").trimEnd()
    return t.ifBlank { title }
}

private fun basicHeader(item: Item) = HeaderInfo(item.key, displayTitle(item.name), "", item.rating, null, null, null, item.image, poster = true)

/**
 * Con el cursor parado en una carátula (medio segundo), se prepara su ficha: datos, logo, edad y, si el proveedor no
 * manda imagen de fondo, la de TMDB. Así, al pulsar OK, sale todo a la primera (antes el fondo cambiaba al llegar).
 */
internal object DetailPrefetch {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var job: kotlinx.coroutines.Job? = null

    fun focus(item: Item) {
        if (item.kind == Kind.LIVE || com.suso.miiptv.data.Device.touch) return
        job?.cancel()
        job = scope.launch {
            delay(500)
            runCatching { loadHeader(item, withLogo = true) }
        }
    }
}

/** Nombre para buscar en TMDB: sin prefijos de lista ni nada entre paréntesis («Suits: la clave del éxito»). */
internal fun tmdbQuery(name: String): String =
    displayTitle(name).replace(Regex("""\s*[(\[][^)\]]*[)\]]\s*"""), " ").trim()

/** Año para afinar la búsqueda: el del proveedor o el del nombre («(2011)»). */
internal fun tmdbYear(year: String?, name: String): String? =
    year?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        ?: Regex("""[(\[]\s*((?:19|20)\d{2})\s*[)\]]""").find(name)?.groupValues?.get(1)

/** Estado inicial del logo: ya guardado (sale al momento), sin clave (no hay que esperar) o aún por buscar. */
private fun logoStart(id: String?, tv: Boolean): Pair<Boolean, String?> {
    if (com.suso.miiptv.data.Repo.prefs.tmdbKey.isBlank()) return Pair(true, null)
    val c = com.suso.miiptv.data.Tmdb.cached(id, tv)
    return if (c != null || com.suso.miiptv.data.Tmdb.knownNoLogo(id, tv)) Pair(true, c) else Pair(false, null)
}

/** Sin fondo del proveedor: el de TMDB, si lo hay. */
private fun HeaderInfo.withBackdrop(url: String?) = if (url != null && poster) copy(image = url, poster = false) else this

/** [withLogo]: busca también el logo en TMDB (solo la portada de Inicio; si no hay clave, no se pide nada). */
internal suspend fun loadHeader(item: Item, withLogo: Boolean = false): HeaderInfo = try {
    if (item.kind == Kind.SERIES) {
        val d = Repo.seriesDetail(item)
        val id = if (withLogo) d.tmdbId ?: com.suso.miiptv.data.Tmdb.findId(tmdbQuery(d.title), tmdbYear(d.year, d.title), tv = true) else null
        d.header().let {
            if (withLogo) it.copy(logo = com.suso.miiptv.data.Tmdb.logo(id, tv = true), age = com.suso.miiptv.data.Tmdb.age(id, tv = true))
                .withBackdrop(if (d.backdrop == null) com.suso.miiptv.data.Tmdb.backdrop(id, tv = true) else null)
            else it
        }
    } else {
        val d = Repo.movieDetail(item)
        val id = if (withLogo) d.tmdbId ?: com.suso.miiptv.data.Tmdb.findId(tmdbQuery(d.title), tmdbYear(d.year, d.title), tv = false) else null
        d.header().let {
            if (withLogo) it.copy(logo = com.suso.miiptv.data.Tmdb.logo(id, tv = false), age = com.suso.miiptv.data.Tmdb.age(id, tv = false))
                .withBackdrop(if (d.backdrop == null) com.suso.miiptv.data.Tmdb.backdrop(id, tv = false) else null)
            else it
        }
    }
} catch (e: Exception) {
    if (e is kotlinx.coroutines.CancellationException) throw e
    basicHeader(item)
}

/**
 * Imagen de fondo; cambia con un fundido. En la tele, a pantalla completa (como la portada de Inicio), encuadrada
 * hacia arriba y oscurecida solo donde hay texto: a la izquierda (logo, sinopsis, botones) y abajo (relacionados).
 */
@Composable
private fun BoxScope.HeroImage(url: String?, poster: Boolean = false) {
    val compact = compactDetail()
    // Solo hay carátula vertical (ni fondo del proveedor ni de TMDB): entera a la derecha, fundida a la izquierda,
    // en vez de ampliarla a toda la pantalla (se veía enorme).
    if (poster && !compact) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().aspectRatio(2f / 3f)) {
            Crossfade(targetState = url, animationSpec = tween(400), label = "heroposter") { u ->
                if (u != null) AsyncImage(model = u, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to C.bg, 0.45f to C.bg.copy(alpha = 0.6f), 1f to C.bg.copy(alpha = 0.25f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to C.bg)))
        }
        return
    }
    // Teléfono en horizontal: la pantalla es mucho más alargada que la imagen; a pantalla completa se ampliaba y solo
    // se veía la parte de arriba. Va a la derecha (dos tercios del ancho, todo el alto) y se funde hacia la izquierda.
    val side = !compact && isPhone()
    Box(
        when {
            compact -> Modifier.align(Alignment.TopEnd).fillMaxWidth().fillMaxHeight(0.5f)
            side -> Modifier.align(Alignment.TopEnd).fillMaxWidth(0.66f).fillMaxHeight()
            else -> Modifier.fillMaxSize()
        }
    ) {
        Crossfade(targetState = url, animationSpec = tween(400), label = "hero") { u ->
            if (u != null) {
                AsyncImage(
                    model = u, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = if (compact || side) Alignment.Center else androidx.compose.ui.BiasAlignment(0f, -0.7f),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (compact) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, C.bg.copy(alpha = 0.7f), C.bg))))
        } else if (side) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to C.bg, 0.3f to C.bg.copy(alpha = 0.75f), 0.6f to Color.Transparent)
                )
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to C.bg.copy(alpha = 0.3f), 0.12f to Color.Transparent, 0.8f to Color.Transparent, 1f to C.bg.copy(alpha = 0.7f))
                )
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to C.bg, 0.3f to C.bg.copy(alpha = 0.9f), 0.55f to C.bg.copy(alpha = 0.5f), 0.8f to Color.Transparent,
                    )
                )
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to C.bg.copy(alpha = 0.35f), 0.15f to Color.Transparent, 0.42f to Color.Transparent,
                        0.6f to C.bg.copy(alpha = 0.8f), 0.8f to C.bg,
                    )
                )
            )
        }
        // En el móvil el texto va encima de la imagen: se oscurece para que se lea.
        if (compact) Box(Modifier.fillMaxSize().background(C.bg.copy(alpha = 0.55f)))
    }
}

/**
 * Ficha de película en el móvil (o tablet) en vertical: imagen arriba con el logo encima de su parte de abajo, debajo
 * la nota, 3 líneas de sinopsis y los botones, y justo después los relacionados. Todo se desliza; lo que sobre queda
 * abajo del todo (antes, con el diseño de la tele, quedaba un gran hueco negro en medio).
 */
@Composable
private fun CompactDetail(shown: HeaderInfo, ownKey: String, hs: HeaderState, item: Item, buttons: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 38 % del alto: así la ficha cabe entera sin deslizar en un teléfono normal (S23).
        val imgH = minOf(maxHeight * 0.38f, maxWidth * 1.1f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(imgH)) {
                    Crossfade(targetState = shown.image, animationSpec = tween(400), label = "heroc") { u ->
                        if (u != null) AsyncImage(
                            model = u, contentDescription = null, contentScale = ContentScale.Crop,
                            alignment = androidx.compose.ui.BiasAlignment(0f, -0.6f), modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 0.8f to C.bg.copy(alpha = 0.85f), 1f to C.bg)
                        )
                    )
                }
                // El logo (o el título) sobre la parte de abajo de la imagen, ya fundida con el fondo.
                Column(Modifier.padding(start = detailStart(), end = 18.dp, top = (imgH - TITLE_BOX_H - 8.dp).coerceAtLeast(0.dp))) {
                    // Alto máximo para que la sinopsis (que reparte el sitio con `weight`) se pueda medir dentro de lo que se desliza.
                    HeaderText(shown, C.gold, PLOT_LINES_PHONE, Modifier.fillMaxWidth().heightIn(max = 420.dp), ownKey = ownKey) { k, o ->
                        if (k == ownKey) hs.overflow = o
                    }
                    Spacer(Modifier.height(20.dp))
                    buttons()
                }
            }
            Spacer(Modifier.height(28.dp))
            RelatedRow(item, hs)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Líneas de sinopsis en el móvil en vertical (hay sitio de sobra). */
private const val PLOT_LINES_PHONE = 3

/** Iconos de líneas finas de los botones de la ficha en el teléfono. */
private object DetailIcons {
    val plot = lineIcon("sinopsis", "M5 7h14M5 12h14M5 17h9")
    val trailer = lineIcon("trailer", "M3.5 6.5h17v11h-17zM10.5 9.5v5l4-2.5z")
    val restart = lineIcon("empezar", "M5 12a7 7 0 1 0 2.1-5M5 4.5v3.5h3.5")
}

/**
 * Teléfono en horizontal: texto y botones a unos dos tercios de su tamaño (con los tamaños del vertical llenaban casi
 * todo el alto de la pantalla). En el resto de aparatos no cambia nada.
 */
@Composable
private fun PhoneLandscapeScale(content: @Composable () -> Unit) {
    if (!isPhone() || compactDetail()) return content()
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density * 0.72f, d.fontScale), content = content)
}

/** Teléfono (en vertical o en horizontal), no tablet ni tele. */
@Composable
private fun isPhone(): Boolean {
    if (!com.suso.miiptv.data.Device.touch) return false
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    return minOf(c.screenWidthDp, c.screenHeightDp) < 600
}

/** Móvil en vertical: la ficha ocupa todo el ancho. */
@Composable
internal fun compactDetail(): Boolean = isNarrowTouch() // móvil, o tablet en vertical

/** Ancho del texto de la ficha (62 % en TV, todo en el móvil). */
@Composable
private fun detailFrac() = if (compactDetail()) 1f else 0.62f

@Composable
private fun detailStart() = if (compactDetail()) 18.dp else 48.dp

/** Fila de botones: en el móvil se puede deslizar si no caben. */
@Composable
private fun buttonsScroll(): Modifier =
    if (compactDetail()) Modifier.horizontalScroll(rememberScrollState()) else Modifier

/** Líneas de sinopsis en las fichas (películas y series); el botón «Sinopsis» la enseña entera con el reparto. */
private const val PLOT_LINES = 2

/** Hueco fijo del logo o del título de la ficha (cabe un título de dos líneas). */
private val TITLE_BOX_H = 88.dp

/**
 * Fila de títulos relacionados. Al pasar por encima de uno se avisa con [onPreview]
 * para que la cabecera muestre sus datos sin pulsar OK.
 */
@Composable
private fun RelatedRow(item: Item, hs: HeaderState) {
    val onPreview: (Item) -> Unit = { x -> hs.previewItem = x }
    val ctx = LocalContext.current
    var related by remember(item.key) { mutableStateOf<List<Item>>(emptyList()) }
    LaunchedEffect(item.key) {
        if (item.categoryId.isBlank()) return@LaunchedEffect
        related = try {
            // Sin la propia película (aunque esté repetida en la lista con otra clave) y sin títulos repetidos.
            val own = displayTitle(item.name).lowercase()
            Repo.items(item.kind, item.categoryId)
                .filter { it.key != item.key && Repo.visible(it) && displayTitle(it.name).lowercase() != own }
                .distinctBy { displayTitle(it.name).lowercase() }
                .take(30)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            emptyList()
        }
    }
    LaunchedEffect(related) { if (related.isNotEmpty()) hs.prefetch(related) }
    if (related.isEmpty()) return
    // Mismo margen que el resto de la ficha (en el móvil y la tablet es más estrecho que en la tele).
    val side = detailStart()
    Column(Modifier.fillMaxWidth().fadeInOnChange(related.size)) {
        Text(
            "Títulos relacionados", color = Color.White, fontSize = Sz.emph, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = side, bottom = 4.dp),
        )
        // Arriba más aire (24 dp): la carátula con el cursor crece y no debe tocar el título de la fila.
        LazyRow(
            contentPadding = PaddingValues(start = side, end = side, top = 24.dp, bottom = 8.dp),
            // 24 dp, como en Inicio: la del cursor crece y con 14 casi tocaba a sus vecinas.
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val rk = uniqueKeys(related) { it.key }
            itemsIndexed(related, key = { i, _ -> rk[i] }) { _, x ->
                PosterCard(
                    x.name, x.image, "rel_${x.key}",
                    Modifier
                        .width(105.dp)
                        // ▲ desde un relacionado lo abre (como OK), con el cursor en Reproducir: arriba ya se veía su
                        // información y lo natural era darle a Reproducir (antes volvía a la película original).
                        .onPreviewKeyEvent { e ->
                            if (e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown) {
                                if (e.nativeKeyEvent.repeatCount == 0) Actions.openRelated(x)
                                true
                            } else false
                        },
                    // Sin el título debajo: al pasar el cursor ya sale arriba, en grande, con el resto de datos.
                    caption = false,
                    onFocus = { f -> if (f) onPreview(x) },
                ) {
                    // Con mando, OK reproduce (arriba ya se veía su información). Con el dedo no hay cursor que la
                    // enseñe antes: se abre su ficha.
                    if (com.suso.miiptv.data.Device.touch) Actions.openRelated(x) else Actions.playRelated(ctx, x)
                }
            }
        }
    }
}

/**
 * Cabecera con título, datos y sinopsis. Cambia con un fundido cuando se pasa por un
 * título relacionado. [onPlotOverflow] avisa si la sinopsis no cabe entera.
 */
@Composable
private fun HeaderText(
    info: HeaderInfo,
    titleColor: Color,
    maxPlotLines: Int,
    modifier: Modifier,
    /** Clave de la ficha abierta: si lo que se ve es otro título (un relacionado), se rotula «Vista previa». */
    ownKey: String? = null,
    onPlotOverflow: (String, Boolean) -> Unit,
) {
    AnimatedContent(
        targetState = info,
        transitionSpec = { fadeIn(tween(Motion.FADE_MS)) togetherWith fadeOut(tween(Motion.FADE_MS / 2)) },
        contentKey = { it.key },
        label = "header",
        modifier = modifier,
    ) { h ->
        Column(Modifier.fillMaxWidth()) {
            // Primero el logo de TMDB (como en Inicio) o, si no hay, el título; debajo, la nota con el año y el género.
            var logoFailed by remember(h.logo) { mutableStateOf(false) }
            // Siempre la misma altura (logo alto o bajito, o título en texto): los botones no suben ni bajan al pasar
            // por los relacionados. El logo o el título, pegados abajo, junto a la nota.
            Box(Modifier.height(TITLE_BOX_H), contentAlignment = Alignment.BottomStart) {
                if (h.logo != null && !logoFailed) {
                    AsyncImage(
                        model = h.logo, contentDescription = h.title, contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                        onError = { logoFailed = true },
                        modifier = Modifier.heightIn(max = TITLE_BOX_H).widthIn(max = 340.dp),
                    )
                } else if (!h.logoPending) {
                    Text(
                        h.title, color = titleColor, fontSize = Sz.title, fontWeight = FontWeight.Bold,
                        lineHeight = 36.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val shownRating = remember(h.rating) { ratingText(h.rating) }
            if (shownRating != null || h.meta.isNotBlank() || h.age != null) Row(verticalAlignment = Alignment.CenterVertically) {
                // La nota al final y en el mismo gris (sin verde: más limpio, a petición de Suso). Si no cabe todo, se
                // recortan los géneros, nunca la nota.
                if (h.meta.isNotBlank()) Text(
                    h.meta, color = C.text2, fontSize = Sz.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // Edad y nota al final; si no cabe todo, se recortan los géneros, nunca estas.
                val tail = listOfNotNull(h.age, shownRating?.let { "★ $it" }).joinToString(" · ")
                if (tail.isNotEmpty()) Text((if (h.meta.isNotBlank()) " · " else "") + tail, color = C.text2, fontSize = Sz.body, maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            PlotAndCredits(h, maxPlotLines, Modifier.weight(1f, fill = false)) { o -> onPlotOverflow(h.key, o) }
        }
    }
}

/** Sinopsis corta ([maxPlotLines]); la entera, con dirección y reparto, en el botón «Sinopsis». */
@Composable
private fun PlotAndCredits(h: HeaderInfo, maxPlotLines: Int, modifier: Modifier, onOverflow: (Boolean) -> Unit) {
    BoxWithConstraints(modifier) {
        val base = androidx.compose.material3.LocalTextStyle.current
        val plotStyle = base.merge(androidx.compose.ui.text.TextStyle(color = C.textBody, fontSize = Sz.body, lineHeight = 21.sp))
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val p1 = remember(plotStyle) { measurer.measure("Ág", plotStyle, maxLines = 1).size.height }
        val p2 = remember(plotStyle) { measurer.measure("Ág\nÁg", plotStyle, maxLines = 2).size.height }
        val per = (p2 - p1).coerceAtLeast(1)
        // Dirección y reparto ya no salen en la ficha (más limpia, a petición de Suso): están en «Sinopsis».
        val hasCredits = h.director != null || h.cast != null
        val plot = h.plot
        // Líneas que ocupa la sinopsis entera con este ancho.
        val fullLines = remember(plot, constraints.maxWidth) {
            if (plot.isNullOrBlank()) 0 else measurer.measure(plot, plotStyle, constraints = androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth)).lineCount
        }
        fun fit(space: Int): Int = if (space < p1) 0 else 1 + (space - p1) / per
        val maxH = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE / 2
        val lines = minOf(fit(maxH), maxPlotLines, fullLines)
        // «Sinopsis» sale si queda texto por ver o hay reparto.
        val overflow = lines < fullLines || hasCredits
        LaunchedEffect(h.key, overflow) { onOverflow(overflow) }
        // Siempre el hueco de [maxPlotLines] líneas (aunque la sinopsis sea corta o no haya): los botones de debajo
        // quedan a la misma altura en todas las fichas y al pasar por los relacionados.
        val reserve = minOf(maxPlotLines, fit(maxH)).coerceAtLeast(1)
        Text(
            plot.orEmpty(), style = plotStyle, maxLines = maxOf(lines, reserve), minLines = reserve,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Panel con la sinopsis completa, el reparto y la dirección. Se cierra con Atrás. */
@Composable
private fun FullPlotPanel(info: HeaderInfo, onClose: () -> Unit) {
    BackHandler { onClose() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { fr.requestFocus() }
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xF2000000)).fadeInOnChange(info.key),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 32.dp)
                .focusRequester(fr)
                .onPreviewKeyEvent { e ->
                    // OK no hace nada aquí (se cierra solo con Atrás); se consume para que no llegue a los botones de detrás.
                    if (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) return@onPreviewKeyEvent true
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> {
                            scope.launch { scroll.animateScrollBy(180f) }
                            true
                        }
                        Key.DirectionUp -> {
                            scope.launch { scroll.animateScrollBy(-180f) }
                            true
                        }
                        // Izquierda/derecha no salen del panel.
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                }
                .focusable()
                .verticalScroll(scroll),
        ) {
            Text(info.title, color = C.gold, fontSize = Sz.title, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
            if (info.meta.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(info.meta, color = C.text2, fontSize = Sz.body)
            }
            Spacer(Modifier.height(16.dp))
            Text(info.plot ?: "", color = C.textBody, fontSize = Sz.emph, lineHeight = 25.sp)
            info.director?.let {
                Spacer(Modifier.height(14.dp))
                Text("Dirección: $it", color = C.text2, fontSize = Sz.body)
            }
            info.cast?.let {
                Spacer(Modifier.height(6.dp))
                Text("Reparto: $it", color = C.text2, fontSize = Sz.body, lineHeight = 21.sp)
            }
        }
    }
}

/**
 * Lógica común: qué cabecera se ve (la propia o la de un relacionado enfocado)
 * y si la sinopsis propia se ha recortado.
 */
private class HeaderState {
    var previewItem by mutableStateOf<Item?>(null)
    var previewInfo by mutableStateOf<HeaderInfo?>(null)
    var overflow by mutableStateOf(false)
    var fullOpen by mutableStateOf(false)
    val cache = HashMap<String, HeaderInfo>()
    val moreFr = FocusRequester()

    /**
     * Carga por adelantado, de una en una, las fichas de los primeros relacionados, para que al pasar por ellos
     * la información salga al momento (antes se pedía al llegar y tardaba).
     */
    suspend fun prefetch(items: List<Item>) {
        delay(600) // primero la ficha abierta
        for (x in items.take(PREFETCH_COUNT)) {
            if (cache.containsKey(x.key)) continue
            cache[x.key] = loadHeader(x, withLogo = true)
        }
    }
}

/** Relacionados cuya ficha se carga por adelantado al abrir una película o serie. */
private const val PREFETCH_COUNT = 10

@Composable
private fun rememberHeaderState(key: String, initialOverflow: Boolean = false): HeaderState {
    // [initialOverflow]: con la ficha ya en memoria, «Sinopsis» sale desde el principio (antes aparecía un instante
    // después y empujaba el corazón y el tráiler).
    val st = remember(key) { HeaderState().also { it.overflow = initialOverflow } }
    // Al cerrar el panel de la sinopsis, el foco vuelve a «Leer más».
    var wasOpen by remember(key) { mutableStateOf(false) }
    LaunchedEffect(st.fullOpen) {
        if (st.fullOpen) {
            wasOpen = true
        } else if (wasOpen) {
            wasOpen = false
            delay(60)
            runCatching { st.moreFr.requestFocus() }
        }
    }
    LaunchedEffect(st.previewItem?.key) {
        val p = st.previewItem
        if (p == null) {
            st.previewInfo = null
            return@LaunchedEffect
        }
        // Ya cargada por adelantado (ver [prefetch]): sale al instante. Si no, una espera corta para no pedir
        // fichas mientras se pasa deprisa por las carátulas (antes 350 ms).
        st.cache[p.key]?.let { st.previewInfo = it; return@LaunchedEffect }
        delay(150)
        val h = st.cache[p.key] ?: loadHeader(p, withLogo = true).also { st.cache[p.key] = it }
        if (st.previewItem?.key == p.key) st.previewInfo = h
    }
    return st
}

@Composable
private fun SmallLoading() {
    CircularProgressIndicator(color = C.gold, modifier = Modifier.size(32.dp))
}

// ---------------- Ficha de película ----------------

@Composable
fun MovieDetailScreen(item: Item) {
    val ctx = LocalContext.current
    var d by remember(item.key) { mutableStateOf(Repo.peekDetail(item) as? MovieDetail) }
    LaunchedEffect(item.key) {
        d = try {
            Repo.movieDetail(item)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Sin ficha se puede ver igual; se avisa de por qué falta la sinopsis.
            Actions.toast(ctx, e.message ?: "No se pudo cargar la ficha")
            MovieDetail(item, item.name, null, null, null, null, item.image, null, null, null, null, null)
        }
    }
    val pv = Repo.prefs.version
    val fav = remember(pv) { Repo.prefs.isFavorite(item.key) }
    val prog = remember(pv) { Repo.prefs.progress(item.key) }
    val playFr = remember { FocusRequester() }
    val restoring = remember { FocusMemory.restore != null }
    val det = d
    LaunchedEffect(det != null) {
        if (det != null && !restoring) {
            delay(60)
            runCatching { playFr.requestFocus() }
        }
    }
    val hs = rememberHeaderState(item.key, det != null && (!det.plot.isNullOrBlank() || det.director != null || det.cast != null))
    // Logo de TMDB en vez del título (si hay clave en Ajustes y el proveedor da el id); si no, el título en texto.
    // Si ya se buscó (al pasar por su carátula), sale desde el principio: sin el título en texto antes del logo.
    // Número de TMDB: el del proveedor o, si no lo manda (muchas series), buscado por el nombre.
    val tid by androidx.compose.runtime.produceState(
        det?.tmdbId ?: det?.let { com.suso.miiptv.data.Tmdb.cachedFind(tmdbQuery(it.title), tmdbYear(it.year, it.title), tv = false) },
        det?.tmdbId, det == null,
    ) {
        val m = det ?: return@produceState
        value = m.tmdbId ?: runCatching { com.suso.miiptv.data.Tmdb.findId(tmdbQuery(m.title), tmdbYear(m.year, m.title), tv = false) }.getOrNull()
    }
    // Logo: (ya se sabe si hay, dirección). La primera vez (buscar el número por el nombre y luego el logo) el título
    // en texto salía antes y luego cambiaba al logo: ahora el hueco espera vacío hasta 1,5 s.
    val logoState by androidx.compose.runtime.produceState(
        logoStart(det?.tmdbId ?: det?.let { com.suso.miiptv.data.Tmdb.cachedFind(tmdbQuery(it.title), tmdbYear(it.year, it.title), tv = false) }, false),
        det == null,
    ) {
        val m = det ?: return@produceState
        if (value.first) return@produceState
        val id = m.tmdbId ?: runCatching { com.suso.miiptv.data.Tmdb.findId(tmdbQuery(m.title), tmdbYear(m.year, m.title), tv = false) }.getOrNull()
        value = Pair(true, runCatching { com.suso.miiptv.data.Tmdb.logo(id, tv = false) }.getOrNull())
    }
    var logoWait by remember(item.key) { mutableStateOf(com.suso.miiptv.data.Repo.prefs.tmdbKey.isNotBlank()) }
    LaunchedEffect(item.key) { delay(1500); logoWait = false }
    val logo = logoState.second
    val age by androidx.compose.runtime.produceState(com.suso.miiptv.data.Tmdb.cachedAge(tid, tv = false), tid) {
        value = runCatching { com.suso.miiptv.data.Tmdb.age(tid, tv = false) }.getOrNull()
    }
    // Sin fondo del proveedor, el de TMDB (antes salía la carátula vertical ampliada a toda la pantalla).
    // Mientras se espera (solo la primera vez), sin imagen: antes salía la carátula y luego cambiaba al fondo bueno.
    val tmdbBack by androidx.compose.runtime.produceState<Pair<Boolean, String?>>(
        (det?.backdrop == null).let { need ->
            val c = if (need) com.suso.miiptv.data.Tmdb.cachedBackdrop(tid, tv = false) else null
            Pair(!need || c != null || !com.suso.miiptv.data.Tmdb.mayHaveBackdrop(tid, tv = false), c)
        },
        tid, det == null,
    ) {
        val m = det ?: return@produceState
        if (m.backdrop != null) { value = Pair(true, null); return@produceState }
        val c = com.suso.miiptv.data.Tmdb.cachedBackdrop(tid, tv = false)
        if (c != null || !com.suso.miiptv.data.Tmdb.mayHaveBackdrop(tid, tv = false)) { value = Pair(true, c); return@produceState }
        value = Pair(false, null)
        value = Pair(true, runCatching { com.suso.miiptv.data.Tmdb.backdrop(tid, tv = false) }.getOrNull())
    }
    // Hasta saber qué fondo va (ficha aún sin datos, o esperando a TMDB), sin imagen en vez de la carátula.
    val own = (det?.header() ?: basicHeader(item)).copy(logo = logo, age = age, logoPending = logoWait && !logoState.first)
        .withBackdrop(tmdbBack.second)
        .let { if ((det == null || !tmdbBack.first) && it.poster) it.copy(image = null) else it }
    val shown = hs.previewInfo ?: own
    val previewing = hs.previewInfo != null

    fun play(from: Long) {
        val m = d ?: return
        val sub = listOfNotNull(m.year, m.genre).joinToString(" · ").ifBlank { null }
        try {
            PlayQueue.start(
                ctx,
                listOf(PlayItem(item.key, m.title, sub, m.poster ?: item.image, Repo.streamUrl(m.item), false)),
                0,
                from,
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Actions.toast(ctx, e.message ?: "No se puede reproducir")
        }
    }

    val buttons: @Composable () -> Unit = {
        if (det == null) {
            SmallLoading()
        } else {
            Row(
                Modifier
                    .then(buttonsScroll())
                    .graphicsLayer { alpha = if (previewing) 0.35f else 1f }
                    .onFocusChanged { if (it.hasFocus) hs.previewItem = null },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvButton(
                    if (prog != null) "Continuar ${fmtTime(prog.pos)}" else "Reproducir",
                    "d_play",
                    icon = Icons.Filled.PlayArrow,
                    filled = true,
                    focusRequester = playFr,
                ) { play(prog?.pos ?: 0L) }
                if (prog != null) TvButton("Empezar", "d_restart") { play(0L) }
                if (hs.overflow) TvButton("Sinopsis", "d_more", focusRequester = hs.moreFr) { hs.fullOpen = true }
                TvButton(
                    null, "d_fav", icon = if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, iconTint = if (fav) C.fav else null,
                    description = if (fav) "Quitar de favoritos" else "Añadir a favoritos",
                ) {
                    Actions.toggleFav(ctx, item)
                }
                det.trailer?.let { t -> TvButton("Tráiler", "d_trailer") { Actions.openTrailer(ctx, t) } }
            }
        }
    }

    // En el teléfono: «Reproducir» con su texto y el resto solo iconos de líneas finas (sinopsis, ♥, tráiler), para
    // que quepan todos sin deslizar.
    val phoneButtons: @Composable () -> Unit = {
        if (det == null) {
            SmallLoading()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton(
                    if (prog != null) "Continuar ${fmtTime(prog.pos)}" else "Reproducir",
                    "d_play", icon = Icons.Filled.PlayArrow, filled = true, pill = true, focusRequester = playFr,
                ) { play(prog?.pos ?: 0L) }
                if (prog != null) TvButton(null, "d_restart", icon = DetailIcons.restart, description = "Empezar") { play(0L) }
                if (hs.overflow) TvButton(null, "d_more", icon = DetailIcons.plot, description = "Sinopsis", focusRequester = hs.moreFr) { hs.fullOpen = true }
                TvButton(
                    null, "d_fav", icon = if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, iconTint = if (fav) C.fav else null,
                    description = if (fav) "Quitar de favoritos" else "Añadir a favoritos",
                ) { Actions.toggleFav(ctx, item) }
                det.trailer?.let { t -> TvButton(null, "d_trailer", icon = DetailIcons.trailer, description = "Tráiler") { Actions.openTrailer(ctx, t) } }
            }
        }
    }

    if (compactDetail()) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            CompactDetail(shown, own.key, hs, item, phoneButtons)
            if (hs.fullOpen) FullPlotPanel(own) { hs.fullOpen = false }
        }
        return
    }

    // Todo cabe en la pantalla: el foco en «Reproducir» no desplaza la ficha ni corta el título.
    Box(Modifier.fillMaxSize().background(C.bg)) {
        HeroImage(shown.image, shown.poster)
        PhoneLandscapeScale {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val showRelated = maxHeight >= 470.dp
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxWidth(detailFrac())
                        .weight(1f)
                        .padding(start = detailStart(), top = 28.dp, end = 16.dp, bottom = 6.dp),
                ) {
                    HeaderText(shown, C.gold, PLOT_LINES, Modifier.weight(1f, fill = false), ownKey = own.key) { k, o ->
                        if (k == own.key) hs.overflow = o
                    }
                    // 32 dp: los botones quedan casi a medio camino entre la sinopsis y «Títulos relacionados».
                    Spacer(Modifier.height(32.dp))
                    // Teléfono en horizontal: los mismos botones de iconos que en vertical (con texto no cabían: «Trái…»).
                    if (isPhone()) phoneButtons() else buttons()
                }
                if (showRelated) {
                    RelatedRow(item, hs)
                    Spacer(Modifier.height(22.dp))
                }
            }
        }
        }
        if (hs.fullOpen) FullPlotPanel(own) { hs.fullOpen = false }
    }
}

// ---------------- Ficha de serie ----------------

private fun epKey(seriesId: String, ep: Episode) = "EP|$seriesId|${ep.id}"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesDetailScreen(item: Item) {
    val ctx = LocalContext.current
    var d by remember(item.key) { mutableStateOf(Repo.peekDetail(item) as? SeriesDetail) }
    var failed by remember(item.key) { mutableStateOf(false) }
    LaunchedEffect(item.key) {
        d = try {
            Repo.seriesDetail(item)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            failed = true
            SeriesDetail(item, item.name, null, null, null, item.image, null, null, null, emptyList())
        }
    }
    // Todas las temporadas empiezan plegadas; se despliegan con OK.
    var open by remember(item.key) { mutableStateOf<Int?>(null) }
    val seasonList = rememberLazyListState()
    val seasonFrs = remember(item.key) { HashMap<Int, FocusRequester>() }
    // Al abrir una temporada: se cierran las demás, la temporada sube arriba de la lista y conserva el foco.
    LaunchedEffect(open) {
        val o = open ?: return@LaunchedEffect
        val idx = d?.seasons?.indexOfFirst { it.first == o } ?: -1
        if (idx < 0) return@LaunchedEffect
        delay(30)
        runCatching { seasonList.animateScrollToItem(idx) }
        runCatching { seasonFrs[o]?.requestFocus() }
    }
    val det = d
    val pv = Repo.prefs.version
    val fav = remember(pv) { Repo.prefs.isFavorite(item.key) }
    val lastEp: Prefs.Progress? = remember(pv) { Repo.prefs.progressList().firstOrNull { it.play.key.startsWith("EP|${item.id}|") } }
    val firstFr = remember { FocusRequester() }
    val restoring = remember { FocusMemory.restore != null }
    val hs = rememberHeaderState(item.key, det != null && (!det.plot.isNullOrBlank() || det.cast != null))
    // Sin nada empezado: botón para ver el primer episodio de la serie.
    val firstSeason = det?.seasons?.firstOrNull { it.second.isNotEmpty() }
    val hasPlay = lastEp != null || firstSeason != null
    // Cursor al entrar: en el primer botón de la fila («Continuar» / «Reproducir»; si no, «Leer más»; si no, ♥).
    LaunchedEffect(det != null) {
        if (det != null && !restoring) {
            delay(160) // da tiempo a saber si la sinopsis cabe entera (y por tanto si hay «Leer más»)
            val target = if (!hasPlay && hs.overflow) hs.moreFr else firstFr
            runCatching { target.requestFocus() }
        }
    }
    // Logo de TMDB en vez del título (si hay clave en Ajustes y el proveedor da el id); si no, el título en texto.
    // Si ya se buscó (al pasar por su carátula), sale desde el principio: sin el título en texto antes del logo.
    // Número de TMDB: el del proveedor o, si no lo manda (muchas series), buscado por el nombre.
    val tid by androidx.compose.runtime.produceState(
        det?.tmdbId ?: det?.let { com.suso.miiptv.data.Tmdb.cachedFind(tmdbQuery(it.title), tmdbYear(it.year, it.title), tv = true) },
        det?.tmdbId, det == null,
    ) {
        val m = det ?: return@produceState
        value = m.tmdbId ?: runCatching { com.suso.miiptv.data.Tmdb.findId(tmdbQuery(m.title), tmdbYear(m.year, m.title), tv = true) }.getOrNull()
    }
    // Logo: (ya se sabe si hay, dirección). La primera vez (buscar el número por el nombre y luego el logo) el título
    // en texto salía antes y luego cambiaba al logo: ahora el hueco espera vacío hasta 1,5 s.
    val logoState by androidx.compose.runtime.produceState(
        logoStart(det?.tmdbId ?: det?.let { com.suso.miiptv.data.Tmdb.cachedFind(tmdbQuery(it.title), tmdbYear(it.year, it.title), tv = true) }, true),
        det == null,
    ) {
        val m = det ?: return@produceState
        if (value.first) return@produceState
        val id = m.tmdbId ?: runCatching { com.suso.miiptv.data.Tmdb.findId(tmdbQuery(m.title), tmdbYear(m.year, m.title), tv = true) }.getOrNull()
        value = Pair(true, runCatching { com.suso.miiptv.data.Tmdb.logo(id, tv = true) }.getOrNull())
    }
    var logoWait by remember(item.key) { mutableStateOf(com.suso.miiptv.data.Repo.prefs.tmdbKey.isNotBlank()) }
    LaunchedEffect(item.key) { delay(1500); logoWait = false }
    val logo = logoState.second
    val age by androidx.compose.runtime.produceState(com.suso.miiptv.data.Tmdb.cachedAge(tid, tv = true), tid) {
        value = runCatching { com.suso.miiptv.data.Tmdb.age(tid, tv = true) }.getOrNull()
    }
    // Sin fondo del proveedor, el de TMDB (antes salía la carátula vertical ampliada a toda la pantalla).
    // Mientras se espera (solo la primera vez), sin imagen: antes salía la carátula y luego cambiaba al fondo bueno.
    val tmdbBack by androidx.compose.runtime.produceState<Pair<Boolean, String?>>(
        (det?.backdrop == null).let { need ->
            val c = if (need) com.suso.miiptv.data.Tmdb.cachedBackdrop(tid, tv = true) else null
            Pair(!need || c != null || !com.suso.miiptv.data.Tmdb.mayHaveBackdrop(tid, tv = true), c)
        },
        tid, det == null,
    ) {
        val m = det ?: return@produceState
        if (m.backdrop != null) { value = Pair(true, null); return@produceState }
        val c = com.suso.miiptv.data.Tmdb.cachedBackdrop(tid, tv = true)
        if (c != null || !com.suso.miiptv.data.Tmdb.mayHaveBackdrop(tid, tv = true)) { value = Pair(true, c); return@produceState }
        value = Pair(false, null)
        value = Pair(true, runCatching { com.suso.miiptv.data.Tmdb.backdrop(tid, tv = true) }.getOrNull())
    }
    // Hasta saber qué fondo va (ficha aún sin datos, o esperando a TMDB), sin imagen en vez de la carátula.
    val own = (det?.header() ?: basicHeader(item)).copy(logo = logo, age = age, logoPending = logoWait && !logoState.first)
        .withBackdrop(tmdbBack.second)
        .let { if ((det == null || !tmdbBack.first) && it.poster) it.copy(image = null) else it }
    val shown = hs.previewInfo ?: own
    val previewing = hs.previewInfo != null
    val clearPreview = Modifier.onFocusChanged { if (it.hasFocus) hs.previewItem = null }

    // Al volver del reproductor tras ver un episodio, el cursor va al que toca ahora (el siguiente si lo
    // terminaste), abriendo su temporada si hace falta; antes se quedaba en el que acababas de ver.
    var watching by remember { mutableStateOf(false) }
    val epScope = rememberCoroutineScope()
    val lifecycle = (LocalContext.current as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    if (lifecycle != null) androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME && watching) {
                watching = false
                val m = d
                val cur = Repo.prefs.progressList().firstOrNull { it.play.key.startsWith("EP|${item.id}|") }
                val epId = cur?.play?.key?.substringAfterLast('|')
                val season = m?.seasons?.firstOrNull { (_, l) -> l.any { it.id == epId } }?.first
                if (epId != null && season != null) {
                    epScope.launch {
                        if (open != season) {
                            open = season
                            delay(350)
                        }
                        delay(80)
                        FocusMemory.focus("ep_$epId")
                    }
                }
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    fun playEpisodes(eps: List<Episode>, index: Int) {
        watching = true
        val m = d ?: return
        // Toda la serie en la cola (todas las temporadas): al terminar el último de una, sigue la siguiente.
        val list = Actions.episodeQueue(item.id, m, item.image)
        val start = list.indexOfFirst { it.key == epKey(item.id, eps[index]) }.coerceAtLeast(0)
        val pos = Repo.prefs.progress(list[start].key)?.pos ?: 0L
        PlayQueue.start(ctx, list, start, pos)
    }

    fun continueLast() {
        val m = d ?: return
        val p = lastEp ?: return
        for ((_, eps) in m.seasons) {
            val i = eps.indexOfFirst { epKey(item.id, it) == p.play.key }
            if (i >= 0) {
                playEpisodes(eps, i)
                return
            }
        }
        Actions.resume(ctx, p)
    }

    // Cabecera fija arriba; solo se desplaza la lista de temporadas y episodios.
    Box(Modifier.fillMaxSize().background(C.bg)) {
        HeroImage(shown.image, shown.poster)
        PhoneLandscapeScale {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // Cabecera de altura fija: al pasar por los relacionados, la lista de abajo no sube ni baja.
        // 51 % (antes 46 %): con el logo cabía solo una línea de sinopsis; así caben 2, con el mismo hueco que en películas.
        val headerH = (maxHeight * 0.51f).coerceIn(210.dp, 320.dp)
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth(detailFrac()).height(headerH).padding(start = detailStart(), top = 28.dp, end = 16.dp)) {
                HeaderText(shown, C.gold, PLOT_LINES, Modifier.fillMaxWidth().weight(1f), ownKey = own.key) { k, o ->
                    if (k == own.key) hs.overflow = o
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier
                        .then(buttonsScroll())
                        .graphicsLayer { alpha = if (previewing) 0.35f else 1f }
                        .then(clearPreview),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (lastEp != null && det != null) {
                        TvButton(
                            // «Ver» si es el siguiente a uno terminado (aún sin empezar); «Continuar» si va a medias.
                            (if (lastEp.pos > 0L) "Continuar " else "Ver ") + (lastEp.play.subtitle?.substringBefore(" - ") ?: ""),
                            "s_cont",
                            icon = Icons.Filled.PlayArrow,
                            filled = true,
                            pill = isPhone(),
                            focusRequester = firstFr,
                        ) { continueLast() }
                    } else if (firstSeason != null) {
                        val ep = firstSeason.second.first()
                        TvButton(
                            "Reproducir T${firstSeason.first} E${ep.number}",
                            "s_play",
                            icon = Icons.Filled.PlayArrow,
                            filled = true,
                            pill = isPhone(),
                            focusRequester = firstFr,
                        ) { playEpisodes(firstSeason.second, 0) }
                    }
                    if (hs.overflow) {
                        if (isPhone()) TvButton(null, "s_more", icon = DetailIcons.plot, description = "Sinopsis", focusRequester = hs.moreFr) { hs.fullOpen = true }
                        else TvButton("Sinopsis", "s_more", focusRequester = hs.moreFr) { hs.fullOpen = true }
                    }
                    TvButton(
                        null,
                        "s_fav",
                        icon = if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        iconTint = if (fav) C.fav else null,
                        focusRequester = if (!hasPlay) firstFr else null,
                        description = if (fav) "Quitar de favoritos" else "Añadir a favoritos",
                    ) { Actions.toggleFav(ctx, item) }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Solo se desplaza cuando lo que tiene el foco no se ve entero: los relacionados no bailan.
            CompositionLocalProvider(LocalBringIntoViewSpec provides RevealBringIntoView) {
            LazyColumn(
                state = seasonList,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when {
                    det == null -> this.item(key = "loading") {
                        Box(Modifier.padding(start = detailStart())) { SmallLoading() }
                    }
                    det.seasons.isEmpty() -> this.item(key = "empty") {
                        Text(
                            if (failed) "No se pudieron cargar los episodios." else "No se han encontrado episodios.",
                            color = C.text2, fontSize = Sz.body, modifier = Modifier.padding(start = 48.dp),
                        )
                    }
                    else -> det.seasons.forEach { (season, eps) ->
                        this.item(key = "s$season") {
                            val sfr = seasonFrs.getOrPut(season) { FocusRequester() }
                            Box(
                                Modifier.animateItem().fillMaxWidth(detailFrac()).padding(start = detailStart(), end = 16.dp)
                                    .focusRequester(sfr).then(clearPreview)
                            ) {
                                SeasonRow(season, eps.size, open == season) { open = if (open == season) null else season }
                            }
                        }
                        if (open == season) {
                            // Toda la temporada vista (o no vista) de una vez.
                            this.item(key = "sw$season") {
                                val keys = eps.map { epKey(item.id, it) }
                                val all = remember(pv, season) { keys.all { Repo.prefs.isWatched(it) } }
                                Box(Modifier.animateItem().fillMaxWidth(detailFrac()).padding(start = detailStart(), end = 16.dp).then(clearPreview)) {
                                    SeasonWatchedRow(season, all) {
                                        keys.forEach { Repo.prefs.setWatched(it, !all) }
                                        Actions.toast(ctx, if (all) "Temporada $season marcada como no vista" else "Temporada $season marcada como vista")
                                    }
                                }
                            }
                            this.itemsIndexed(eps, key = { _, ep -> "e${ep.id}" }) { i, ep ->
                                val p = Repo.prefs.progress(epKey(item.id, ep))
                                Box(Modifier.animateItem().fillMaxWidth(detailFrac()).padding(start = detailStart(), end = 16.dp).then(clearPreview)) {
                                    val k = epKey(item.id, ep)
                                    EpisodeRow(
                                        ep, p, "ep_${ep.id}",
                                        watched = remember(pv, k) { Repo.prefs.isWatched(k) },
                                        onLong = {
                                            val on = !Repo.prefs.isWatched(k)
                                            Repo.prefs.setWatched(k, on)
                                            Actions.toast(ctx, if (on) "Marcado como visto" else "Marcado como no visto")
                                        },
                                    ) { playEpisodes(eps, i) }
                                }
                            }
                        }
                    }
                }
                this.item(key = "related") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(24.dp))
                        CompositionLocalProvider(LocalBringIntoViewSpec provides TvBringIntoView) {
                            RelatedRow(item, hs)
                        }
                    }
                }
            }
            }
        }
        }
        }
        if (hs.fullOpen) FullPlotPanel(own) { hs.fullOpen = false }
    }
}

@Composable
private fun SeasonRow(season: Int, count: Int, expanded: Boolean, onClick: () -> Unit) {
    // Como los menús que bajan: línea verde a la izquierda con el cursor; la temporada abierta en verde.
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .memFocus("season_$season") { focused = it }
            .tvClick(onClick = onClick)
            .focusVeil(focused)
            .padding(end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusBar(focused)
        val tc = if (expanded || focused) C.gold else Color.White
        Text(if (expanded) "▾" else "▸", color = tc, fontSize = Sz.emph, modifier = Modifier.width(22.dp))
        Text(
            "Temporada $season", color = tc, fontSize = Sz.sub,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
        )
        Text("$count episodios", color = C.text2, fontSize = Sz.small)
    }
}

/** «Marcar la temporada como vista» (o quitar las marcas si ya está toda vista). */
@Composable
private fun SeasonWatchedRow(season: Int, allWatched: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 26.dp)
            .memFocus("season_watched_$season") { focused = it }
            .tvClick(onClick = onClick)
            .focusVeil(focused)
            .padding(end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusBar(focused, height = 22.dp)
        Text("✓", color = if (focused) C.gold else C.text2, fontSize = Sz.body, fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
        Text(
            if (allWatched) "Quitar las marcas de vista de la temporada" else "Marcar toda la temporada como vista",
            color = if (focused) C.gold else C.text2, fontSize = Sz.body,
            fontWeight = FontWeight.Normal,
        )
    }
}

@Composable
private fun EpisodeRow(ep: Episode, progress: Prefs.Progress?, focusKey: String, watched: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 26.dp)
            .memFocus(focusKey) { focused = it }
            .tvClick(onLongClick = onLong, onClick = onClick)
            .focusVeil(focused)
            .padding(end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FocusBar(focused, height = 22.dp)
        Text("${ep.number}", color = C.gold, fontSize = Sz.body, fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sentenceLabel(ep.title), color = when { focused -> C.gold; watched -> C.text2; else -> Color.White }, fontSize = Sz.body, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (watched) Text("  ✓", color = C.gold, fontSize = Sz.body, fontWeight = FontWeight.SemiBold)
            }
            if (progress != null && progress.dur > 0) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.5f).height(3.dp).background(Color(0xFF444444))) {
                    Box(Modifier.fillMaxWidth((progress.pos.toFloat() / progress.dur).coerceIn(0f, 1f)).fillMaxHeight().background(C.gold))
                }
            }
        }
        ep.duration?.let { Text(it, color = C.text2, fontSize = Sz.small) }
    }
}
