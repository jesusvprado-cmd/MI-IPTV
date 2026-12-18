package com.suso.miiptv.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Logos
import com.suso.miiptv.data.Repo
import kotlinx.coroutines.delay

@Composable
fun Logo(dp: Dp) {
    BrandMark(dp)
}

/** Pestaña del menú superior: con borde si está elegida, blanca si tiene el foco. */
@Composable
fun TabChip(
    text: String,
    selected: Boolean,
    focusKey: String,
    focusRequester: FocusRequester? = null,
    requestInitial: Boolean = false,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(if (focused) Color.White else Color.Transparent, Motion.focusSpec(), label = "tabbg")
    val fr = focusRequester ?: remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (requestInitial) {
            delay(80)
            runCatching { fr.requestFocus() }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .focusRequester(fr)
            .memFocus(focusKey) {
                focused = it
                onFocusChange?.invoke(it)
            }
            .tvClick(onClick = onClick)
            .clip(shape)
            .background(bgColor)
            .then(if (selected && !focused) Modifier.border(1.5.dp, Color.White, shape) else Modifier)
            .padding(horizontal = if (icon != null) 10.dp else 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = text, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(24.dp))
        }
        if (text.isNotEmpty() && icon == null) {
            Text(
                text,
                color = if (focused) Color.Black else Color.White,
                fontSize = Sz.emph,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/** Botón de las fichas (REPRODUCIR, corazón, TRÁILER...). */
@Composable
fun TvButton(
    text: String?,
    focusKey: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    filled: Boolean = false,
    focusRequester: FocusRequester? = null,
    vertical: Boolean = false,
    /** Nombre del botón para el lector de pantalla cuando solo lleva icono (p. ej. el corazón de favoritos). */
    description: String? = null,
    /** Globo tenue siempre puesto y texto blanco sin cursor (el «Reproducir» del móvil, que no tiene cursor). */
    pill: Boolean = false,
    onClick: () -> Unit,
) {
    // Botones en fila (horizontal): como las pestañas de arriba (y Pepino+), el de con el cursor va sobre un globo
    // redondeado tenue y transparente (`C.focusFill`) con el texto en verde; los demás, en gris y sin fondo.
    // Botones en columna (vertical): el mismo recuadro tenue de los menús que bajan.
    // «Reproducir» se comporta como los demás.
    var focused by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val principal = filled // «Reproducir» se comporta como los demás.
    // Verde vivo para el botón con el cursor (el verde pastel se veía apagado sobre fondo oscuro).
    val fg = if (focused) C.gold else if (pill) Color.White else C.textInactive // el mismo verde suave de toda la app
    Row(
        modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .memFocus(focusKey) { focused = it }
            .tvClick(onClick = onClick)
            .then(
                if (vertical) Modifier.focusVeil(focused)
                else Modifier.background(if (focused || pill) C.focusFill else Color.Transparent, RoundedCornerShape(50))
            )
            .height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Margen del globo: algo más a los lados si lleva texto; solo el icono (corazón) queda casi redondo.
        val side = if (vertical) 0.dp else if (text != null) 16.dp else 11.dp
        if (vertical) FocusBar(focused) else Spacer(Modifier.width(side))
        if (icon != null) Icon(icon, contentDescription = text ?: description, tint = iconTint ?: fg, modifier = Modifier.size(24.dp))
        if (icon != null && text != null) Spacer(Modifier.width(8.dp))
        if (text != null) {
            Box {
                // Texto invisible en negrita: reserva el ancho para que los botones no se muevan al pasar el cursor.
                Text(text, color = Color.Transparent, fontWeight = FontWeight.ExtraBold, fontSize = Sz.emph, maxLines = 1)
                Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = Sz.emph, maxLines = 1)
            }
        }
        Spacer(Modifier.width(if (vertical) 10.dp else side))
    }
}

/**
 * Margen a la izquierda de las opciones de los menús que bajan (antes llevaba la línea verde del cursor;
 * ahora el cursor se marca con [focusVeil], el recuadro gris tenue de Pepino+).
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun FocusBar(active: Boolean, height: androidx.compose.ui.unit.Dp = 26.dp, color: Color = C.greenSoft) {
    Spacer(Modifier.width(14.dp))
}

/** Recuadro gris tenue y redondeado detrás de la opción con el cursor (como en Ajustes y en el menú de arriba). */
fun Modifier.focusVeil(on: Boolean, radius: androidx.compose.ui.unit.Dp = 10.dp): Modifier =
    background(if (on) C.focusFill else Color.Transparent, RoundedCornerShape(radius))

/**
 * Título sin el año del final: «La otra madre (2026)» → «La otra madre» (también «[2026]»). Los números que son
 * parte del nombre se quedan: «1917», «Blade Runner 2049».
 */
fun displayTitle(name: String): String =
    name.replace(LIST_PREFIX, "").replace(TRAILING_YEAR, "").trim().ifBlank { name }

/** Prefijos de idioma o calidad que ponen algunas listas delante del título: «ES - », «4K-ES-HD - », «[ES] », «ES| ». */
private val LIST_PREFIX = Regex(
    """^\s*(?:[\[(]$TAG(?:[\s._|/-]*$TAG)*[\])]\s*[-|:]?\s*|$TAG(?:[\s._|/-]*$TAG)*\s*[-|:]\s*)"""
)
private const val TAG = "(?:ES|ESP|SP|EN|ENG|US|UK|LAT|LATAM|MX|AR|FR|DE|PT|CAT|VO|VOS|VOSE|SUB|MULTI|DUAL|4K|8K|UHD|FHD|HD|SD|HDR|HEVC|H265|X265|3D)"

private val TRAILING_YEAR = Regex("""\s*[(\[]\s*(19|20)\d{2}\s*[)\]]\s*$""")

/** Aumento de la carátula con el cursor (antes 1,08 con marco verde). */
const val POSTER_FOCUS_SCALE = 1.15f

/** Carátula vertical de película o serie. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    image: String?,
    focusKey: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    subtitle: String? = null,
    item: Item? = null,
    onFocus: ((Boolean) -> Unit)? = null,
    onLong: (() -> Unit)? = null,
    favBadge: Boolean = true,
    /** Título debajo de la carátula. Sin él donde ya sale arriba (títulos relacionados de una ficha). */
    caption: Boolean = true,
    onClick: () -> Unit,
) {
    // Sin el año del final, en todas las carátulas (Películas, Series, Inicio, búsqueda, relacionados).
    val shownTitle = remember(title) { displayTitle(title) }
    var focused by remember { mutableStateOf(false) }
    val light = com.suso.miiptv.data.Perf.light
    // En modo ligero no hay brillo de espera: no hace falta saber cuándo termina de cargar (evita recomponer cada carátula).
    var loaded by remember(image) { mutableStateOf(light) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val req = remember(image) {
        // Carátulas opacas: en modo ligero, colores de 16 bits (la mitad de memoria; no se nota en una foto).
        coil.request.ImageRequest.Builder(ctx).data(image).allowRgb565(light).build()
    }
    // Como en Pepino+: sin marco; la carátula con el cursor crece bastante y queda por encima de las vecinas. Solo crece
    // la imagen: el título de debajo no cambia de tamaño, bajan lo que crece la carátula para que no los tape.
    val scale by animateFloatAsState(if (focused) POSTER_FOCUS_SCALE else 1f, Motion.focusSpec(), label = "poster")
    val shape = RoundedCornerShape(8.dp)
    var widthPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Column(modifier.zIndex(if (focused) 1f else 0f)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onSizeChanged { widthPx = it.width }
                .memFocus(focusKey) {
                    focused = it
                    onFocus?.invoke(it)
                }
                .tvClick(onLong, onClick)
                // El foco va antes que la escala (como en Pepino+): así la fila no da saltitos al crecer la carátula.
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape)
                .background(C.card)
        ) {
            if (image != null) {
                if (!loaded) Box(Modifier.fillMaxSize().shimmer(RoundedCornerShape(0.dp)))
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onState = if (light) null else { st -> loaded = st !is AsyncImagePainter.State.Loading && st !is AsyncImagePainter.State.Empty },
                )
            } else {
                Text(
                    shownTitle,
                    color = C.text2,
                    fontSize = Sz.small,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp),
                )
            }
            // Carátula limpia, como en Pepino+: nada encima (ni ✓ de vista ni corazón de favoritos).
            if (progress != null) {
                // Como en Pepino+: abajo, sobre un degradado oscuro, el episodio (si lo hay) y la barra fina
                // (2 dp, verde sobre blanco tenue) con un margen a los lados, no pegada al borde.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.42f)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.45f to Color.Black.copy(alpha = 0.75f),
                                1f to Color.Black.copy(alpha = 0.95f),
                            )
                        )
                )
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(8.dp),
                ) {
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            subtitle, color = Color.White, fontSize = Sz.label, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(5.dp))
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color.White.copy(alpha = 0.3f))
                    ) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(C.gold))
                    }
                }
            }
        }
        // Debajo, solo el título (sin el año: pantallas más limpias, a petición de Suso) y, si se pasa, una línea
        // útil como «Siguiente · T1 E4» en «Seguir viendo».
        val details = if (progress != null) null else subtitle?.takeIf { it.isNotBlank() }
        if (caption) Column(
            Modifier
                .graphicsLayer {
                    translationY = (scale - 1f) * widthPx * 1.5f / 2f
                    translationX = -(scale - 1f) * widthPx / 2f
                }
                .padding(top = 8.dp),
        ) {
            Text(
                shownTitle,
                color = if (focused) C.gold else Color.White,
                // En el móvil, un punto menos: el título no le quita protagonismo a la carátula.
                fontSize = if (isCompactPhone()) (Sz.small.value - 1f).sp else Sz.small,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = safeMarquee(focused),
            )
            if (details != null) {
                Text(details, color = C.text2, fontSize = Sz.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Tarjeta de canal: logo sobre gris oscuro y nombre debajo. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelCard(
    title: String,
    image: String?,
    focusKey: String,
    modifier: Modifier = Modifier,
    onFocus: ((Boolean) -> Unit)? = null,
    onLong: (() -> Unit)? = null,
    nameSize: androidx.compose.ui.unit.TextUnit = Sz.body,
    /** Línea pequeña bajo el nombre (p. ej. el programa que se emite ahora). */
    subtitle: String? = null,
    /** Nombre en verde con el cursor (en Inicio; en la sección TV, no). */
    greenName: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Con el cursor, la tarjeta crece bastante: con eso ya se ve qué canal está seleccionado.
    val scale by animateFloatAsState(if (focused) 1.2f else 1f, Motion.focusSpec(), label = "chan")
    val borderA by animateFloatAsState(if (focused) 1f else 0f, Motion.focusSpec(), label = "cb")
    val shape = RoundedCornerShape(8.dp)
    // Logo en alta calidad si se encuentra; el nombre de debajo se deja tal cual.
    val sv = Repo.prefs.settingsVersion
    val lv = Logos.version
    val logo = remember(title, image, sv, lv) { Logos.url(title, image) }
    // Los logos oscuros (Telecinco, La 1...) van sobre un fondo claro para que se vean bien.
    var shownLogo by remember(logo) { mutableStateOf(logo) }
    // Todos los canales sobre blanco (el logo se retoca solo para verse bien sobre él).
    val cardBg = if (logo != null) Color.White else C.card
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10.5f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .memFocus(focusKey) {
                    focused = it
                    onFocus?.invoke(it)
                }
                .tvClick(onLong, onClick)
                .clip(shape)
                .background(cardBg)
                // Sin logo (fondo oscuro), un marco para ver la selección; con logo basta con que la tarjeta crezca.
                .then(if (logo == null) Modifier.border(2.dp, focusFrame(borderA), shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                ChannelLogoImage(logo, Modifier.fillMaxSize().padding(10.dp), fallback = image) { shownLogo = it }
            } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color(0xFF4A4A4A), modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            title,
            color = if (focused) (if (greenName) C.gold else Color.White) else C.text3,
            fontSize = nameSize,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = safeMarquee(focused),
        )
        if (subtitle != null) {
            Text(
                subtitle, color = if (focused) C.gold else C.text2, fontSize = Sz.small,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Fila de la columna de categorías de la izquierda. */
@Composable
fun CategoryRow(
    name: String,
    selected: Boolean,
    focusKey: String,
    onFocused: () -> Unit,
    cursorInMenu: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Como en Ajustes y en Pepino+: recuadro redondeado tenue detrás. Con el cursor en la lista solo se marca
    // la categoría con el cursor (nunca dos a la vez); si estás en la cuadrícula, la categoría abierta, en verde más intenso.
    // Verde = la categoría abierta; recuadro = dónde está el cursor.
    // Moviéndote por la lista solo va en verde la del cursor (nunca dos a la vez).
    val active = focused || (selected && !cursorInMenu)
    val accent = C.gold // el mismo verde suave de toda la app
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .memFocus(focusKey) {
                focused = it
                if (it) onFocused()
            }
            .tvClick(onLongClick = onLongClick, onClick = onClick)
            .background(if (focused) C.focusFill else Color.Transparent, RoundedCornerShape(10.dp))
            .height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(14.dp))
        Text(
            name,
            color = if (active) accent else C.text2,
            fontSize = Sz.body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Loading(text: String = "Cargando…") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = C.gold)
            Spacer(Modifier.height(14.dp))
            Text(text, color = C.text2, fontSize = Sz.body)
        }
    }
}

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(message, color = Color.White, fontSize = Sz.emph, textAlign = TextAlign.Center)
            TvButton("Reintentar", "err_retry", filled = true, onClick = onRetry)
        }
    }
}

@Composable
fun EmptyText(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, hint: String? = null) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = C.textFaint, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(14.dp))
            }
            Text(text, color = C.text2, fontSize = Sz.emph, textAlign = TextAlign.Center)
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(hint, color = C.textFaint, fontSize = Sz.small, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = Color.White) {
    // En el móvil, más pequeño: así los títulos de las filas de Inicio caben en una línea.
    val phone = isCompactPhone()
    Text(
        text, color = color, fontSize = if (phone) Sz.emph else Sz.sub, fontWeight = FontWeight.SemiBold,
        maxLines = if (phone) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

/** Marco de la miniatura con el cursor: degradado en diagonal del verde claro (arriba a la izquierda) a blanco,
 *  para que abajo no se confunda con la barra verde de lo ya visto. */
fun focusFrame(alpha: Float): androidx.compose.ui.graphics.Brush =
    androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(C.gold.copy(alpha = alpha), Color.White.copy(alpha = alpha)),
    )


/**
 * Título que se desplaza cuando no cabe (sustituye a basicMarquee, que en listas largas a veces cerraba la app
 * con «LayoutNode should be attached to an owner» al dibujar una tarjeta que ya se había retirado).
 */
@Composable
fun safeMarquee(on: Boolean): Modifier {
    if (!on) return Modifier
    val s = androidx.compose.foundation.rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(s.maxValue) {
        val max = s.maxValue
        if (max <= 0) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(if (com.suso.miiptv.data.Perf.light) 2500 else 1200)
            s.animateScrollTo(max, androidx.compose.animation.core.tween(max * 16, easing = androidx.compose.animation.core.LinearEasing))
            kotlinx.coroutines.delay(1500)
            s.scrollTo(0)
        }
    }
    return Modifier.clipToBounds().horizontalScroll(s, enabled = false)
}


/**
 * Destino de foco seguro para focusProperties: si la tarjeta o fila ya no está en pantalla, su FocusRequester
 * no está enganchado y Compose cerraría la app («FocusRequester is not initialized»); entonces se usa el normal.
 */
fun androidx.compose.ui.focus.FocusRequester?.orDefault(): androidx.compose.ui.focus.FocusRequester {
    val fr = this ?: return androidx.compose.ui.focus.FocusRequester.Default
    if (fr === androidx.compose.ui.focus.FocusRequester.Default || fr === androidx.compose.ui.focus.FocusRequester.Cancel) return fr
    // freeFocus() no mueve nada (no usamos captureFocus) y lanza error si el requester no está enganchado.
    return if (runCatching { fr.freeFocus() }.isSuccess) fr else androidx.compose.ui.focus.FocusRequester.Default
}

/**
 * Claves para las listas: la de cada elemento y, si se repite, con «#2», «#3»… Antes llevaban la posición delante:
 * al entrar o salir un elemento cambiaban todas las de detrás y se redibujaba la lista entera (y se perdía el cursor).
 */
fun <T> uniqueKeys(list: List<T>, key: (T) -> String): List<String> {
    val seen = HashMap<String, Int>()
    return list.map { x ->
        val k = key(x)
        val n = (seen[k] ?: 0) + 1
        seen[k] = n
        if (n == 1) k else "$k#$n"
    }
}
