package com.suso.miiptv.ui

import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import com.suso.miiptv.data.Category
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.Repo

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen() {
    val dv = Repo.dataVersion
    val hv = Repo.prefs.hiddenVersion
    val pv = Repo.prefs.version
    val ver = "$dv-$hv"
    var base by remember { mutableStateOf(if (UiState.homeVer == ver) UiState.homeCache else null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ver) {
        if (UiState.homeVer == ver && UiState.homeCache != null) {
            base = UiState.homeCache
            return@LaunchedEffect
        }
        base = null
        error = null
        try {
            val rows = mutableListOf<HomeRow>()
            val defs = listOf(
                Triple(Kind.LIVE, "TV en directo", true),
                Triple(Kind.MOVIE, "Películas", false),
                Triple(Kind.SERIES, "Series", false),
            )
            for ((kind, label, required) in defs) {
                val cats: List<Category> = try {
                    Repo.categories(kind)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (required) throw e else emptyList()
                }
                // La primera categoría (en tu orden) que tenga algo; si la primera viene vacía o falla, la siguiente.
                for (c in cats.take(5)) {
                    val list: List<Item> = try {
                        Repo.items(kind, c.id)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        com.suso.miiptv.data.ErrorLog.add("Inicio: no se pudo cargar «${c.name}» (${e.message})")
                        emptyList()
                    }
                    if (list.isNotEmpty()) {
                        rows.add(HomeRow("home_${kind.name}", "$label · ${catLabel(c.name, kind)}", kind, list.take(40)))
                        break
                    }
                }
            }
            UiState.homeCache = rows
            UiState.homeVer = ver
            base = rows
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.message ?: "No se pudo cargar la lista"
        }
    }

    val extra = remember(pv, hv) {
        buildList<HomeRow> {
            val prog = Repo.prefs.progressList()
            if (prog.isNotEmpty()) add(HomeRow("home_cont", "Continuar viendo", null, emptyList(), prog))
            listOf(
                Kind.LIVE to "Canales favoritos · ahora en directo",
                Kind.MOVIE to "Películas favoritas",
                Kind.SERIES to "Series favoritas",
            ).forEach { (k, t) ->
                val l = Repo.favorites(k)
                if (l.isNotEmpty()) add(HomeRow("home_fav_${k.name}", t, k, l))
            }
        }
    }

    // Con mando: al subir al menú de arriba (Atrás desde una fila), Inicio vuelve a la portada con el movimiento suave
    // de siempre. Así se ve la portada mientras estás en el menú y, al volver de otra pestaña, Inicio empieza arriba
    // (antes seguía en la fila donde lo dejaste). Al volver de una ficha o del reproductor no pasa: no se sube al menú.
    val topBar = UiState.topBarFocused
    LaunchedEffect(topBar) {
        if (topBar && !com.suso.miiptv.data.Device.touch && UiState.tab == Tab.HOME && UiState.stack.isEmpty()) {
            HomeFocus.row = null
            runCatching { scrollHomeToTop() }
        }
    }

    // Aviso cuando a la suscripción le quedan 7 días o menos (la fecha está en Ajustes › Cuenta).
    var expiresIn by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(dv) {
        val exp = Repo.subscriptionExpiry() ?: return@LaunchedEffect
        val left = exp - System.currentTimeMillis()
        expiresIn = if (left < 7 * 86_400_000L) exp else null
    }

    val err = error
    val b = base
    when {
        err != null -> ErrorBox(err) { Repo.reload() }
        b == null -> SkeletonHome()
        else -> {
            val rows = extra + b
            val hero = rememberHeroItems(b)
            if (rows.isEmpty()) {
                EmptyText("La lista no tiene contenido")
            } else {
                // Con mando, la lista no se mueve sola al cambiar el cursor: cada fila se coloca ella misma con un único
                // desplazamiento (`HomeRowView`) y la portada, con el suyo. Antes se sumaban dos movimientos seguidos
                // (el de la carátula y el de la fila entera) y se notaba un tirón en dos tiempos.
                CompositionLocalProvider(LocalBringIntoViewSpec provides if (com.suso.miiptv.data.Device.touch) RevealBringIntoView else NoBringIntoView) {
                // Con mando, la lista se mide más alta que la pantalla (lo de abajo no se ve): así las filas siguientes ya
                // están preparadas antes de llegar. Antes se preparaban a mitad del desplazamiento y la Mi Box se paraba
                // medio segundo (bajando a «TV en directo»): parecían dos saltos.
                val tvPre = !com.suso.miiptv.data.Device.touch
                LazyColumn(
                    state = UiState.homeList,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (!tvPre) Modifier else Modifier.clipToBounds().layout { m, c ->
                                val h = c.maxHeight + HOME_PRECOMPOSE.roundToPx()
                                HomeViewport.height = c.maxHeight
                                val p = m.measure(c.copy(minHeight = h, maxHeight = h))
                                layout(c.maxWidth, c.maxHeight) { p.place(0, 0) }
                            }
                        ),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp + if (tvPre) HOME_PRECOMPOSE else 0.dp),
                ) {
                    if (expiresIn != null) item(key = "expiry") { ExpiryNotice(expiresIn!!) }
                    if (hero.isNotEmpty()) item(key = "hero") { HeroCarousel(hero) }
                    val first = (if (expiresIn != null) 1 else 0) + (if (hero.isNotEmpty()) 1 else 0)
                    itemsIndexed(rows, key = { _, r -> r.key }) { i, row ->
                        // Las filas horizontales mantienen el desplazamiento normal de TV.
                        CompositionLocalProvider(LocalBringIntoViewSpec provides TvBringIntoView) { HomeRowView(row, first + i) }
                    }
                }
                }
            }
        }
    }
}

/** Franja con la fecha en que caduca la suscripción. No coge el cursor: solo informa. */
@Composable
private fun ExpiryNotice(exp: Long) {
    val days = ((exp - System.currentTimeMillis()) / 86_400_000L).toInt()
    val fecha = java.text.SimpleDateFormat("d 'de' MMMM", java.util.Locale("es", "ES")).format(java.util.Date(exp))
    val text = when {
        days < 0 -> "Tu suscripción caducó el $fecha"
        days == 0 -> "Tu suscripción caduca hoy ($fecha)"
        days == 1 -> "Tu suscripción caduca mañana ($fecha)"
        else -> "Tu suscripción caduca en $days días ($fecha)"
    }
    Row(
        Modifier
            .padding(horizontal = sideGap(), vertical = 6.dp)
            .background(Color(0x33E0A030), RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⚠", color = Color(0xFFFFC857), fontSize = Sz.body)
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = Sz.body)
    }
}

/** Qué fila de Inicio tiene el foco (para atenuar las demás). */
object HomeFocus {
    var row by mutableStateOf<String?>(null)
}

/** Fila horizontal con título, como en la pantalla de Inicio de las capturas. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
/** [listIndex]: posición en la lista de Inicio (allí se coloca sola, ver [revealRow]); null en otras pantallas. */
fun HomeRowView(row: HomeRow, listIndex: Int? = null) {
    val ctx = LocalContext.current
    // La fila con el foco se ve entera; las demás se atenúan un poco, con transición suave.
    val active = HomeFocus.row
    val dim = active != null && active != row.key
    val alpha by animateFloatAsState(if (dim) 0.55f else 1f, tween(420), label = "rowa")
    val shift by animateFloatAsState(if (active == row.key) 1f else 0f, tween(420), label = "rows")
    // Al entrar en la fila (desde arriba o desde abajo) se coloca entera a la vista: título, carátulas y la línea
    // de debajo del título (p. ej. el episodio en «Continuar viendo»), igual en las dos direcciones.
    val rowView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val hadFocus = remember { booleanArrayOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(rowView)
            .padding(bottom = 22.dp)
            .onFocusChanged { s ->
                if (s.hasFocus) HomeFocus.row = row.key
                else if (HomeFocus.row == row.key) HomeFocus.row = null
                if (s.hasFocus && !hadFocus[0] && !com.suso.miiptv.data.Device.touch) {
                    // Sin esperar y en el mismo instante que el desplazamiento propio del cursor (que solo enseña la
                    // carátula): así la lista hace un único movimiento hasta la fila entera. Antes, con 30 ms de espera,
                    // eran dos movimientos seguidos y se notaba un tirón en dos tiempos (p. ej. de «Ver» a «Continuar viendo»).
                    if (listIndex != null) scope.launch { revealRow(row.key, listIndex) }
                    else scope.launch { kotlinx.coroutines.delay(30); rowView.bringIntoView() }
                }
                hadFocus[0] = s.hasFocus
            }
            .graphicsLayer {
                this.alpha = alpha
                // Atenúa cada cosa al dibujarla, sin pintar la fila entera en una imagen aparte (caro en la Mi Box).
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            },
    ) {
        // Título de la fila con el cursor, en verde.
        SectionTitle(
            row.title,
            color = if (active == row.key) C.gold else Color.White,
            modifier = Modifier
                // Con mando la carátula con el cursor crece: más aire para que no toque el título.
                .padding(start = sideGap(), bottom = if (com.suso.miiptv.data.Device.touch) 10.dp else 24.dp)
                .graphicsLayer { translationX = shift * 6.dp.toPx() },
        )
        val rowSt = UiState.rowState(row.key)
        val bring = remember(rowSt) { rowBringIntoView(rowSt) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides bring) {
        LazyRow(
            // ▶ en la última carátula de la fila no hace nada (antes saltaba a Ajustes, arriba a la derecha).
            modifier = Modifier.focusProperties {
                exit = { d ->
                    if (d == androidx.compose.ui.focus.FocusDirection.Right) androidx.compose.ui.focus.FocusRequester.Cancel
                    else androidx.compose.ui.focus.FocusRequester.Default
                }
            },
            state = rowSt,
            contentPadding = PaddingValues(horizontal = sideGap(), vertical = 8.dp),
            // 24 dp: la carátula con el cursor crece y, con 16, casi tocaba a sus vecinas (se veía apelmazado).
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val prog = row.progress
            if (prog != null) {
                val pk = uniqueKeys(prog) { it.play.key }
                itemsIndexed(prog, key = { i, _ -> pk[i] }) { _, p ->
                    PosterCard(
                        title = p.play.title,
                        image = p.play.image,
                        focusKey = "${row.key}:${p.play.key}",
                        modifier = Modifier.width(130.dp),
                        progress = if (p.dur > 0) p.pos.toFloat() / p.dur else null,
                        // Solo la barra y el título debajo (más limpio, a petición de Suso). En series, además, el episodio
                        // corto («T2 E9»), sin su nombre; «Siguiente · T2 E10» si es el siguiente a uno terminado.
                        subtitle = episodeCode(p.play)?.let { if (p.pos == 0L) "Siguiente · $it" else it },
                        onLong = { ItemMenu.open(p) },
                    ) { Actions.resume(ctx, p) }
                }
            } else {
                val rk = uniqueKeys(row.items) { it.key }
                itemsIndexed(row.items, key = { i, _ -> rk[i] }) { i, x ->
                    val fk = "${row.key}:${x.key}"
                    if (x.kind == Kind.LIVE) {
                        // Del mismo tamaño que en la sección TV (tele y móvil).
                        val tv = !com.suso.miiptv.data.Device.touch
                        val phone = isCompactPhone()
                        // Favoritos: debajo del nombre, lo que se emite ahora.
                        val nowTitle = if (row.key == "home_fav_LIVE") {
                            androidx.compose.runtime.produceState<String?>(null, x.key, Repo.dataVersion) {
                                val t = System.currentTimeMillis()
                                value = runCatching { Repo.epg(x).firstOrNull { it.start <= t && it.end > t }?.title }.getOrNull()
                            }.value
                        } else null
                        ChannelCard(
                            x.name, x.image, fk, Modifier.width(if (tv) 100.dp else if (phone) 112.dp else 130.dp), onLong = { ItemMenu.open(x) },
                            nameSize = if (tv) (Sz.body.value - 1.5f).sp else if (phone) Sz.small else Sz.body,
                            subtitle = nowTitle,
                            greenName = true,
                        ) {
                            Actions.playLive(ctx, row.items, i)
                        }
                    } else {
                        PosterCard(
                            x.name, x.image, fk, Modifier.width(130.dp), item = x, onLong = { ItemMenu.open(x) },
                            onFocus = { f -> if (f) DetailPrefetch.focus(x) },
                        ) {
                            Actions.open(x)
                        }
                    }
                }
            }
        }
        }
    }
}

/** La lista vertical de Inicio no se desplaza sola (con mando): ver [revealRow]. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private val NoBringIntoView = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override val scrollAnimationSpec = TvBringIntoView.scrollAnimationSpec
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * Coloca la fila entera a la vista con un solo movimiento suave, con el mismo margen que antes (14 % de la pantalla):
 * al bajar queda abajo, al subir queda arriba; si ya se ve entera, no se mueve.
 */
private suspend fun revealRow(key: Any, index: Int) {
    val st = UiState.homeList
    // Primero se deja pasar el fotograma del cambio de cursor (la carátula crece, la portada se oscurece…), que en la
    // Mi Box tarda ~0,1 s: si la animación ya contara, ese primer fotograma se comía medio movimiento de golpe.
    androidx.compose.runtime.withFrameNanos { }
    androidx.compose.runtime.withFrameNanos { }
    val info = st.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key }
    if (item == null) {
        // Aún fuera de la pantalla (se ha bajado muy deprisa): se va a ella directamente, arriba con su margen.
        st.animateScrollToItem(index, -((HomeViewport.height.takeIf { it > 0 } ?: info.viewportSize.height) * 0.14f).toInt())
        // (salto excepcional: se ha bajado muy deprisa)
        return
    }
    // La pantalla de verdad (la lista se mide más alta para preparar las filas siguientes).
    val container = (HomeViewport.height.takeIf { it > 0 } ?: info.viewportSize.height).toFloat()
    val size = item.size.toFloat()
    val offset = item.offset.toFloat()
    val margin = (container * 0.14f).coerceAtMost(container - size).coerceAtLeast(0f)
    val delta = when {
        offset < margin -> offset - margin
        offset + size > container - margin -> offset + size - (container - margin)
        else -> 0f
    }
    if (delta != 0f) smoothScroll { st.animateScrollBy(delta, ROW_SCROLL) }
}

/**
 * Los desplazamientos de Inicio duran siempre lo mismo, aunque el aparato tenga las animaciones aceleradas (la Mi Box
 * de Suso las tiene a 0,5x: el movimiento duraba la mitad y se veía a saltos). El resto de animaciones respeta el ajuste.
 */
internal suspend fun smoothScroll(block: suspend () -> Unit) =
    kotlinx.coroutines.withContext(object : androidx.compose.ui.MotionDurationScale {
        override val scaleFactor = 1f
    }) { block() }

/** Vuelve arriba del todo (la portada), con el mismo movimiento suave que entre filas. */
internal suspend fun scrollHomeToTop() {
    val st = UiState.homeList
    if (st.firstVisibleItemIndex == 0) smoothScroll { st.animateScrollBy(-st.firstVisibleItemScrollOffset.toFloat(), ROW_SCROLL) }
    else st.animateScrollToItem(0)
}

/** Cambio de fila en Inicio: arranca despacio, acelera y frena despacio, en 0,6 s (antes salía disparado). */
private val ROW_SCROLL = androidx.compose.animation.core.tween<Float>(
    600, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f),
)

/** «S2E9 - Nombre» → «T2 E9» en los episodios de «Continuar viendo»; null en películas. */
private fun episodeCode(p: com.suso.miiptv.data.PlayItem): String? {
    if (!p.key.startsWith("EP|")) return null
    val m = Regex("""[Ss](\d+)\s*[Ee](\d+)""").find(p.subtitle ?: return null) ?: return null
    return "T${m.groupValues[1].toInt()} E${m.groupValues[2].toInt()}"
}

/** Alto de lista que se prepara por debajo de la pantalla (no se ve), para que bajar no se pare a medio camino. */
private val HOME_PRECOMPOSE = 700.dp

/** Alto real de la pantalla de Inicio y lo que la lista sobresale por arriba, en píxeles (la lista se mide más alta). */
private object HomeViewport {
    var height = 0
}
