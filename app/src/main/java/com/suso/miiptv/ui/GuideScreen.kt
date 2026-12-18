package com.suso.miiptv.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateDecay
import androidx.compose.foundation.clickable
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suso.miiptv.data.Category
import com.suso.miiptv.data.EpgEntry
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.Logos
import com.suso.miiptv.data.PlayItem
import com.suso.miiptv.data.Prefs
import com.suso.miiptv.data.Repo
import com.suso.miiptv.player.PlayQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Categoría abierta en la guía (se recuerda al volver). */
internal object GuideState {
    var sel: String? = null
}

private const val WIN_MIN = 150L // minutos visibles a la vez
private const val HALF_HOUR = 30 * 60_000L

private fun floorHalfHour(t: Long): Long = t - (t % HALF_HOUR)

private val HM = SimpleDateFormat("HH:mm", Locale("es", "ES"))
private val DAY = SimpleDateFormat("EEE d", Locale("es", "ES"))

/** Programa con el cursor, para el panel de arriba. */
private data class Focused(val ch: Item, val e: EpgEntry?, val loading: Boolean = false)

/** Canales de la categoría cuya guía se carga por adelantado (los demás, al aparecer en pantalla). */
private const val PREFETCH_MAX = 150

/**
 * Guía en parrilla: canales en filas y programas a lo largo del tiempo.
 * OK sobre lo que se emite ahora = ver el canal; sobre algo futuro = recordatorio; sobre algo pasado = verlo (si el canal lo guarda).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun GuideScreen() {
    val ctx = LocalContext.current
    var cats by remember { mutableStateOf<List<Category>>(emptyList()) }
    LaunchedEffect(Repo.prefs.hiddenVersion) {
        cats = listOf(Category(FAV, "Favoritos")) + runCatching { Repo.categories(Kind.LIVE) }.getOrDefault(emptyList())
        if (GuideState.sel == null) GuideState.sel = cats.getOrNull(1)?.id ?: FAV
    }
    var sel by remember { mutableStateOf(GuideState.sel) }
    LaunchedEffect(cats) { if (sel == null) sel = GuideState.sel }
    var channels by remember { mutableStateOf<List<Item>?>(null) }
    // Con «hiddenVersion»: al ocultar un canal en Ajustes, desaparece de la guía al volver.
    LaunchedEffect(sel, Repo.prefs.hiddenVersion) {
        val s = sel ?: return@LaunchedEffect
        GuideState.sel = s
        channels = null
        channels = runCatching { if (s == FAV) Repo.favorites(Kind.LIVE) else Repo.items(Kind.LIVE, s) }.getOrDefault(emptyList())
    }
    // La guía de todos los canales de la categoría se pide por adelantado, de 3 en 3 y de arriba abajo:
    // al bajar rápido las filas ya están listas, en vez de pedirse una a una al aparecer en pantalla.
    LaunchedEffect(channels) {
        val l = channels ?: return@LaunchedEffect
        val permits = kotlinx.coroutines.sync.Semaphore(2)
        kotlinx.coroutines.coroutineScope {
            l.take(PREFETCH_MAX).forEach { ch ->
                launch {
                    permits.acquire()
                    try {
                        // Si el servidor ha pedido esperar (HTTP 429), no se adelanta nada más.
                        if (!com.suso.miiptv.data.Http.busy()) Repo.guideEpg(ch)
                    } finally {
                        permits.release()
                    }
                }
            }
        }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    var winStart by remember { mutableLongStateOf(floorHalfHour(System.currentTimeMillis())) }
    // Táctil: canal cuya programación del día se muestra en lista (al tocar su logo o nombre).
    var dayCh by remember { mutableStateOf<Pair<List<Item>, Int>?>(null) }
    var focused by remember { mutableStateOf<Focused?>(null) }
    var catsFocused by remember { mutableStateOf(false) }
    // Como en TV en directo: la categoría se abre al ponerse encima (con una pausa corta para poder pasar de largo).
    var pending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        delay(Motion.DWELL_MS)
        sel = p
    }
    val pv = Repo.prefs.version
    val touch = com.suso.miiptv.data.Device.touch
    // Número de canal tecleado con el mando: al dejar de pulsar un momento, se salta a ese canal.
    var typed by remember { mutableStateOf("") }
    val jumpTo = remember { arrayOfNulls<(Int) -> Boolean>(1) }
    val focusNow = remember { arrayOfNulls<() -> Unit>(1) }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        delay(1300)
        val n = typed.toIntOrNull()
        typed = ""
        if (n != null && jumpTo[0]?.invoke(n) != true) Actions.toast(ctx, "El canal $n no está en esta categoría")
    }
    // Atrás con la parrilla movida a otra hora: primero vuelve a la hora actual (con otra pulsación, sale).
    androidx.activity.compose.BackHandler(enabled = !touch && winStart != floorHalfHour(now)) {
        winStart = floorHalfHour(now)
        focusNow[0]?.invoke()
    }
    // Móvil, o tablet en vertical: categorías como píldoras arriba y la parrilla a todo el ancho.
    val gcfg = androidx.compose.ui.platform.LocalConfiguration.current
    val compact = touch && (gcfg.screenWidthDp < 600 || gcfg.screenHeightDp > gcfg.screenWidthDp)

    // Volver al menú de grupos: siempre al grupo abierto, no al que quede a la altura del cursor.
    val catsState = rememberLazyListState()
    val catReqs = remember { HashMap<String, androidx.compose.ui.focus.FocusRequester>() }
    val menuScope = rememberCoroutineScope()
    // ▶ desde el menú: a la fila del último canal usado si se ve, si no a la primera visible (no a la que quede a la misma altura).
    val gridEntry = remember { arrayOfNulls<() -> androidx.compose.ui.focus.FocusRequester>(1) }
    fun toMenu() {
        val i = cats.indexOfFirst { it.id == sel }
        menuScope.launch {
            if (i >= 0 && catsState.layoutInfo.visibleItemsInfo.none { it.index == i }) catsState.scrollToItem(maxOf(0, i - 3))
            kotlinx.coroutines.delay(30)
            catReqs[sel]?.let { runCatching { it.requestFocus() } }
        }
    }
    dayCh?.let { (l, i) ->
        ChannelDaySheet(l[i], now, pv, onPick = { e -> pick(ctx, l, i, l[i], e, now); if (e == null || (e.start <= now && e.end > now)) dayCh = null }) { dayCh = null }
    }
    Row(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val d = digitOf(e.nativeKeyEvent.keyCode) ?: return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) typed = (typed + d).takeLast(4)
            true
        },
    ) {
        // Categorías (en el móvil, como píldoras arriba)
        if (!compact) LazyColumn(
            state = catsState,
            // Con mando, 240 dp como en TV (antes 280): mismo ancho en las dos pantallas y más sitio para la parrilla.
            modifier = Modifier.width(if (com.suso.miiptv.data.Device.touch) railWidth() else 240.dp).fillMaxHeight().onFocusChanged { catsFocused = it.hasFocus }
                // Tras saltar al menú manteniendo ◀, las repeticiones de ◀ no hacen nada.
                .onPreviewKeyEvent { e ->
                    e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0
                },
            contentPadding = PaddingValues(start = 22.dp, end = 6.dp, top = 14.dp, bottom = 24.dp),
        ) {
            val ck = uniqueKeys(cats) { it.id }
            itemsIndexed(cats, key = { i, _ -> ck[i] }) { _, c ->
                val cfr = remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.DisposableEffect(c.id, cfr) {
                    catReqs[c.id] = cfr
                    onDispose { if (catReqs[c.id] === cfr) catReqs.remove(c.id) }
                }
                Box(Modifier.focusRequester(cfr).focusProperties {
                    right = gridEntry[0]?.invoke().orDefault()
                }) {
                CategoryRow(
                    name = catLabel(c.name),
                    selected = c.id == sel,
                    focusKey = "guide_cat_${c.id}",
                    onFocused = { pending = c.id },
                    cursorInMenu = catsFocused,
                    onLongClick = { ItemMenu.openCat(Kind.LIVE, c) },
                ) { sel = c.id }
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxHeight().padding(end = if (compact) 6.dp else 24.dp)) {
            if (compact) CategoryChips(cats, sel, Kind.LIVE) { id -> sel = id }
            // Móvil (y tablet en vertical): sin título, para que quepan más canales; la información del programa
            // tocado sale en una tarjeta flotante abajo, así la parrilla no se mueve al tocar.
            if (!compact) InfoPanel(focused, now, touch)
            else Text(
                "Toca un programa para ver su información", color = C.text2, fontSize = Sz.small, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 4.dp),
            )
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val card = if (compact) focused else null
                if (card != null) Box(
                    Modifier.align(Alignment.BottomCenter).zIndex(3f).padding(start = 8.dp, end = 8.dp, bottom = 10.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp)).background(Color(0xF2141F16))
                        .border(1.dp, C.divider, RoundedCornerShape(14.dp)),
                ) {
                    InfoPanel(card, now, touch = true, card = true)
                    Text(
                        "✕", color = C.text2, fontSize = 16.sp,
                        modifier = Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(20.dp))
                            .semantics { contentDescription = "Cerrar" }
                            .clickable { focused = null }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                // Número de canal que se está tecleando.
                if (typed.isNotEmpty()) Text(
                    "Canal $typed", color = Color.White, fontSize = Sz.sub, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).zIndex(3f).padding(top = 8.dp, end = 14.dp)
                        .clip(RoundedCornerShape(12.dp)).background(C.card).padding(horizontal = 18.dp, vertical = 10.dp),
                )
                // Con mando: aviso de que Atrás vuelve a la hora actual, solo cuando te has alejado de ella.
                if (!touch) androidx.compose.animation.AnimatedVisibility(
                    visible = winStart != floorHalfHour(now),
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                    modifier = Modifier.align(Alignment.BottomEnd).zIndex(2f).padding(end = 14.dp, bottom = 18.dp),
                ) {
                    Text(
                        "Atrás: volver a ahora", color = Color.Black, fontSize = Sz.small, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(C.gold)
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
                // Táctil: «Ahora» flotante, solo cuando te has alejado de la hora actual.
                if (touch) androidx.compose.animation.AnimatedVisibility(
                    visible = winStart != floorHalfHour(now),
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                    modifier = Modifier.align(Alignment.BottomEnd).zIndex(2f).padding(end = 14.dp, bottom = if (compact && focused != null) 150.dp else 18.dp),
                ) {
                    Text(
                        "Ahora", color = Color.Black, fontSize = Sz.small, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(C.gold)
                            .clickable { winStart = floorHalfHour(now) }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
                // Solo el logo (el nombre completo sale arriba, junto al horario): más ancho para los programas.
                val chW = if (compact) 66.dp else 86.dp
                val areaW = maxWidth - chW
                val perMin: Dp = areaW / WIN_MIN.toFloat()
                val perMinPx = with(androidx.compose.ui.platform.LocalDensity.current) { perMin.toPx() }
                // Táctil: toda la parrilla se desliza con el dedo, con inercia al soltar.
                val flingScope = rememberCoroutineScope()
                val flingJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
                fun moveBy(px: Float): Boolean {
                    val arch = channels.orEmpty().maxOfOrNull { it.archive } ?: 0
                    val base = floorHalfHour(System.currentTimeMillis())
                    val min = if (arch > 0) base - minOf(arch, 1) * 24 * 3600_000L else base
                    val n = (winStart - (px / perMinPx * 60_000f).toLong()).coerceIn(min, base + 24 * 3600_000L)
                    val moved = n != winStart
                    winStart = n
                    return moved
                }
                val dragMod = if (!touch) Modifier else Modifier.pointerInput(perMinPx, channels) {
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = { flingJob[0]?.cancel(); tracker.resetTracking() },
                        onDragEnd = {
                            val v = tracker.calculateVelocity().x
                            flingJob[0] = flingScope.launch {
                                var last = 0f
                                androidx.compose.animation.core.AnimationState(0f, v).animateDecay(androidx.compose.animation.core.exponentialDecay(frictionMultiplier = 1.5f)) {
                                    val d = value - last
                                    last = value
                                    if (!moveBy(d)) cancelAnimation()
                                }
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        moveBy(amount)
                    }
                }
                val winEnd = winStart + WIN_MIN * 60_000L
                Column(Modifier.fillMaxSize().then(dragMod)) {
                    TimeHeader(winStart, chW, perMin, now)
                    val list = channels
                    when {
                        list == null -> SkeletonGrid(Kind.LIVE)
                        list.isEmpty() -> EmptyText("No hay canales en esta categoría.")
                        else -> {
                            val state = rememberLazyListState()
                            // Casilla «en emisión» de cada fila: al subir o bajar, el cursor va siempre a lo que se emite ahora.
                            val liveFrs = remember(list) { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
                            val lastRow = remember(list) { intArrayOf(-1) }
                            gridEntry[0] = {
                                val vis = state.layoutInfo.visibleItemsInfo.map { it.index }
                                val i = if (lastRow[0] in vis) lastRow[0] else vis.firstOrNull()
                                i?.let { liveFrs[it] } ?: androidx.compose.ui.focus.FocusRequester.Default
                            }
                            fun jump(to: Int): Boolean {
                                val fr = liveFrs[to] ?: return false
                                return runCatching { fr.requestFocus() }.isSuccess
                            }
                            // Salto por número de canal y vuelta a la hora actual (con el mando).
                            jumpTo[0] = { n ->
                                val i = list.indexOfFirst { it.num == n }
                                if (i < 0) {
                                    false
                                } else {
                                    menuScope.launch {
                                        if (state.layoutInfo.visibleItemsInfo.none { it.index == i }) state.scrollToItem(maxOf(0, i - 2))
                                        delay(80)
                                        jump(i)
                                    }
                                    true
                                }
                            }
                            focusNow[0] = {
                                menuScope.launch {
                                    delay(80)
                                    runCatching { gridEntry[0]?.invoke()?.requestFocus() }
                                }
                            }
                            LazyColumn(
                                state = state,
                                contentPadding = PaddingValues(bottom = if (compact) 150.dp else if (touch) 70.dp else 0.dp),
                                modifier = Modifier.fillMaxSize().focusProperties {
                                    exit = { d ->
                                        if (d == androidx.compose.ui.focus.FocusDirection.Left) catReqs[sel].orDefault()
                                        else androidx.compose.ui.focus.FocusRequester.Default
                                    }
                                },
                            ) {
                                itemsIndexed(list, key = { _, ch -> ch.key }) { i, ch ->
                                    GuideRow(
                                        ch = ch,
                                        chW = chW,
                                        compact = compact,
                                        perMin = perMin,
                                        winStart = winStart,
                                        winEnd = winEnd,
                                        onChannelTap = if (touch) ({ dayCh = list to i }) else null,
                                        now = now,
                                        pv = pv,
                                        onFocus = { e, loading -> focused = Focused(ch, e, loading); lastRow[0] = i },
                                        onShift = { delta ->
                                            val min = minWindow(ch, now)
                                            val max = floorHalfHour(now) + 24 * 3600_000L
                                            val n = (winStart + delta).coerceIn(min, max)
                                            if (n != winStart) {
                                                winStart = n
                                                true
                                            } else {
                                                false
                                            }
                                        },
                                        onPick = { e -> pick(ctx, list, i, ch, e, now) },
                                        toMenu = { if (!compact) toMenu() },
                                        liveFr = remember(ch.key) { androidx.compose.ui.focus.FocusRequester() }.also { liveFrs[i] = it },
                                        // Mantener ▲ en la primera fila no se sale al menú de arriba (una pulsación suelta, sí).
                                        onVertical = { d, repeat -> jump(i + d) || (repeat && i + d < 0) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Hasta dónde se puede ir hacia atrás: lo que guarde el canal (máx. 1 día) o, si no guarda nada, hasta ahora. */
private fun minWindow(ch: Item, now: Long): Long {
    val base = floorHalfHour(now)
    return if (ch.archive > 0) base - minOf(ch.archive, 1) * 24 * 3600_000L else base
}

private fun pick(ctx: Context, list: List<Item>, i: Int, ch: Item, e: EpgEntry?, now: Long) {
    when {
        e == null || (e.start <= now && e.end > now) -> Actions.playLive(ctx, list, i)
        e.start > now -> {
            val on = Repo.prefs.toggleReminder(Prefs.Reminder(ch, e.title, e.start))
            if (on) com.suso.miiptv.data.ReminderAlarms.askPermission(ctx)
            Actions.toast(ctx, if (on) "Te avisaré cuando empiece «${e.title}»" else "Recordatorio quitado")
        }
        // El proveedor dice que ese programa no está grabado: no se intenta (daría error 404).
        e.archived == false -> Actions.toast(ctx, "Este programa no está grabado en el servidor")
        else -> {
            val url = Repo.catchupUrl(ch, e)
            if (url == null) {
                Actions.toast(ctx, "Este canal no guarda los programas ya emitidos")
            } else {
                PlayQueue.start(
                    ctx,
                    listOf(PlayItem("CU|${ch.key}|${e.start}", e.title, "${ch.name} · ${HM.format(Date(e.start))}", ch.image, url, false)),
                    0, 0,
                )
            }
        }
    }
}

@Composable
private fun InfoPanel(f: Focused?, now: Long, touch: Boolean = false, card: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().then(if (card) Modifier.padding(bottom = 10.dp) else Modifier.height(if (touch) 104.dp else 118.dp))
            .padding(start = 14.dp, top = if (touch) 8.dp else 14.dp, end = if (card) 40.dp else 10.dp),
    ) {
        if (f == null) {
            Text("Guía de programación", color = Color.White, fontSize = if (touch) Sz.sub else Sz.title, fontWeight = FontWeight.Bold)
            // Sin línea de ayuda («OK sobre lo que se emite ahora…»): «▶ Ver», «↺ Ver» y el aviso del recordatorio ya lo
            // dicen (a petición de Suso, como en Pepino+).
            return@Column
        }
        val e = f.e
        Text(e?.title ?: catLabel(f.ch.name), color = C.gold, fontSize = if (card) Sz.emph else Sz.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        val whenTxt = if (e == null) (if (f.loading) "Cargando la guía…" else "Sin guía") else {
            val day = if (DAY.format(Date(e.start)) != DAY.format(Date(now))) DAY.format(Date(e.start)) + " · " else ""
            val state = when {
                e.start <= now && e.end > now -> "  ·  en emisión"
                e.end <= now && f.ch.archive > 0 && e.archived == false -> "  ·  ya emitido · no está grabado"
                e.end <= now && f.ch.archive > 0 -> "  ·  ya emitido"
                e.end <= now -> "  ·  ya emitido"
                Repo.prefs.hasReminder("${f.ch.key}@${e.start}") -> "  ·  con recordatorio"
                else -> ""
            }
            "$day${HM.format(Date(e.start))} – ${HM.format(Date(e.end))}  ·  ${catLabel(f.ch.name)}$state"
        }
        Text(whenTxt, color = Color.White, fontSize = if (card) Sz.small else Sz.body, maxLines = if (card) 2 else 1, overflow = TextOverflow.Ellipsis)
        e?.desc?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = C.text2, fontSize = Sz.small, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // Tarjeta del móvil: qué hace el segundo toque sobre ese programa.
        if (card && e != null) {
            val hint = when {
                e.start <= now && e.end > now -> "Tócalo otra vez para ver el canal"
                e.end <= now && f.ch.archive > 0 && e.archived != false -> "Tócalo otra vez para verlo desde el principio"
                e.end <= now -> null
                else -> "Tócalo otra vez para poner o quitar el aviso"
            }
            if (hint != null) {
                Spacer(Modifier.height(4.dp))
                Text(hint, color = C.gold, fontSize = Sz.small, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun TimeHeader(winStart: Long, chW: Dp, perMin: Dp, now: Long) {
    Box(Modifier.fillMaxWidth().height(30.dp)) {
        Text(
            relDay(winStart + WIN_MIN * 30_000L), color = C.text2, fontSize = Sz.small,
            modifier = Modifier.padding(start = 14.dp, top = 6.dp),
        )
        // Marcas cada media hora (en táctil la franja puede empezar a cualquier minuto al deslizarla).
        Box(Modifier.padding(start = chW).fillMaxWidth().height(30.dp).clipToBounds()) {
            var t = floorHalfHour(winStart)
            while (t < winStart + WIN_MIN * 60_000L) {
                val m = (t - winStart) / 60_000f
                // A medianoche, el nombre del día en verde para que se note el cambio.
                val midnight = HM.format(Date(t)) == "00:00"
                if (m > -20f) Text(
                    if (midnight && perMin * 30f >= 120.dp) "${relDay(t)} 00:00" else HM.format(Date(t)),
                    color = if (midnight) C.gold else Color.White, fontSize = Sz.small, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.offset(x = perMin * m + 6.dp, y = 6.dp),
                )
                t += HALF_HOUR
            }
        }
    }
}

@Composable
private fun GuideRow(
    ch: Item,
    chW: Dp,
    compact: Boolean,
    perMin: Dp,
    winStart: Long,
    winEnd: Long,
    now: Long,
    pv: Int,
    onFocus: (EpgEntry?, Boolean) -> Unit,
    onShift: (Long) -> Boolean,
    onPick: (EpgEntry?) -> Unit,
    liveFr: androidx.compose.ui.focus.FocusRequester,
    onVertical: (Int, Boolean) -> Boolean,
    onChannelTap: (() -> Unit)? = null,
    toMenu: () -> Unit,
) {
    var epg by remember(ch.key) { mutableStateOf<List<EpgEntry>?>(null) }
    // ¿Está el cursor en esta fila? Si estaba en la casilla «Cargando…» cuando llega la guía, pasa a lo que se emite ahora.
    var rowFocused by remember { mutableStateOf(false) }
    LaunchedEffect(ch.key) {
        val l = Repo.guideEpg(ch)
        val had = rowFocused
        epg = l
        if (had) {
            delay(60)
            runCatching { liveFr.requestFocus() }
        }
    }
    val logo = remember(ch.key, Logos.version) { Logos.url(ch.name, ch.image) }
    Row(Modifier.fillMaxWidth().height(58.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        // Canal: solo el logo
        Row(
            Modifier.width(chW).fillMaxHeight()
                .then(if (onChannelTap != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable { onChannelTap() } else Modifier)
                .padding(start = if (compact) 8.dp else 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Mismo fondo que en la lista de canales: blanco para los marcados, claro para los logos oscuros
            // y, si no, el de las tarjetas (antes era un gris translúcido para todos los demás).
            var shown by remember(logo) { mutableStateOf(logo) }
            val white = LogoTone.wantsWhite(logo) && shown?.substringBefore('#') == logo?.substringBefore('#')
            val bg = if (logo != null) Color.White else C.card
            Box(
                Modifier.width(if (compact) 48.dp else 62.dp).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                if (logo != null) ChannelLogoImage(logo, Modifier.fillMaxSize().padding(5.dp), fallback = ch.image) { shown = it }
                // Sin logo: el nombre dentro del recuadro, para que la fila no quede en blanco.
                else Text(
                    remember(ch.name) { catLabel(ch.name) }, color = C.text3, fontSize = Sz.label, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, lineHeight = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 3.dp),
                )
            }
        }
        // Programas
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).onFocusChanged { rowFocused = it.hasFocus }) {
            val l = epg
            val visible = l?.filter { it.end > winStart && it.start < winEnd }.orEmpty()
            // Casilla a la que va el cursor al subir o bajar: lo que se emite ahora o, si no está en la franja, la primera.
            val target = visible.firstOrNull { it.start <= now && it.end > now } ?: visible.firstOrNull()
            if (l == null || visible.isEmpty()) {
                // Cargando, o sin guía en esta franja: una sola casilla, para que el cursor pueda pasar por la fila
                // (antes, mientras cargaba, la fila no tenía dónde ponerse y el cursor se iba lejos o al menú).
                ProgramCell(
                    title = when {
                        l == null -> "Cargando la guía…"
                        l.isEmpty() -> "Sin guía"
                        else -> "Sin programación en esta franja"
                    },
                    x = 0.dp, w = perMin * WIN_MIN.toFloat(), live = false, past = l != null, reminder = false, archived = false,
                    onFocus = { onFocus(null, l == null) },
                    onLeft = { onShift(-60 * 60_000L) },
                    onRight = { onShift(60 * 60_000L) },
                    leftToMenu = true,
                    toMenu = toMenu,
                    onClick = { onPick(null) },
                    liveFr = liveFr,
                    onVertical = onVertical,
                )
            }
            visible.forEachIndexed { idx, e ->
                key(e.start) {
                    val s = maxOf(e.start, winStart)
                    val en = minOf(e.end, winEnd)
                    val x = perMin * ((s - winStart) / 60_000f)
                    val w = perMin * ((en - s) / 60_000f)
                    val past = e.end <= now
                    val live = e.start <= now && e.end > now
                    ProgramCell(
                        title = e.title,
                        x = x, w = w,
                        live = live,
                        past = past,
                        nowX = if (live) perMin * ((now - s) / 60_000f) else null,
                        reminder = remember(pv, e.start) { Repo.prefs.hasReminder("${ch.key}@${e.start}") },
                        // ↺ solo si el programa está grabado (o si el proveedor no lo indica y el canal guarda lo emitido).
                        archived = past && ch.archive > 0 && e.archived != false,
                        onFocus = { onFocus(e, false) },
                        // En el primero/último visible, ◀ ▶ mueven la franja horaria en lugar de salir de la fila.
                        onLeft = { if (idx == 0) onShift(-60 * 60_000L) else false },
                        leftToMenu = idx == 0,
                        toMenu = toMenu,
                        onRight = { if (idx == visible.lastIndex) onShift(60 * 60_000L) || true else false },
                        onClick = { onPick(e) },
                        liveFr = if (e === target) liveFr else null,
                        onVertical = onVertical,
                    )
                }
            }
            // Sin línea de «ahora»: la marca el cambio de tono dentro del programa en emisión (ver ProgramCell).
        }
    }
}

@Composable
private fun ProgramCell(
    title: String,
    x: Dp,
    w: Dp,
    live: Boolean,
    past: Boolean,
    reminder: Boolean,
    archived: Boolean,
    onFocus: () -> Unit,
    onLeft: () -> Boolean,
    onRight: () -> Boolean,
    onClick: () -> Unit,
    liveFr: androidx.compose.ui.focus.FocusRequester? = null,
    leftToMenu: Boolean = false,
    toMenu: () -> Unit = {},
    onVertical: (Int, Boolean) -> Boolean = { _, _ -> false },
    /** En el programa en emisión: dónde cae la hora actual, desde el borde izquierdo de la casilla. */
    nowX: Dp? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var leftArmed by remember { mutableStateOf(false) }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    val click by androidx.compose.runtime.rememberUpdatedState(onClick)
    val bg = when {
        // Como los menús: el cursor es un recuadro más claro con el texto en verde; el resto, grises neutros.
        focused -> Color.White.copy(alpha = 0.22f)
        live -> GUIDE_LIVE
        past -> GUIDE_PAST
        else -> Color.White.copy(alpha = 0.06f)
    }
    Box(
        Modifier
            .offset(x = x)
            .width((w - 3.dp).coerceAtLeast(6.dp))
            .fillMaxHeight()
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus() else pressed = false
            }
            .onPreviewKeyEvent { e ->
                when {
                    // Primera casilla: ◀ corto retrocede una hora (o, si no hay más atrás, va al menú de grupos);
                    // ◀ mantenido va directo al menú de grupos.
                    // ◀ mantenido, en cualquier casilla: al menú de grupos (una sola vez; el resto de repeticiones no hacen nada).
                    e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0 -> {
                        leftArmed = false
                        if (e.nativeKeyEvent.repeatCount == 1) toMenu()
                        true
                    }
                    leftToMenu && e.key == Key.DirectionLeft -> {
                        if (e.type == KeyEventType.KeyDown) leftArmed = true
                        else if (e.type == KeyEventType.KeyUp && leftArmed) {
                            leftArmed = false
                            if (!onLeft()) toMenu()
                        }
                        true
                    }
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft -> onLeft()
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight -> onRight()
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown -> onVertical(1, e.nativeKeyEvent.repeatCount > 0)
                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp -> onVertical(-1, e.nativeKeyEvent.repeatCount > 0)
                    e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) pressed = true
                        if (e.type == KeyEventType.KeyUp && pressed) {
                            pressed = false
                            onClick()
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusRequester(fr)
            .then(if (liveFr != null) Modifier.focusRequester(liveFr) else Modifier)
            .focusable()
            // Táctil: el primer toque lo selecciona (se ve su información), el segundo hace lo mismo que OK.
            .pointerInput(Unit) {
                detectTapGestures { if (focused) click() else runCatching { fr.requestFocus() } }
            }
            .clip(RoundedCornerShape(6.dp))
            .then(
                // En emisión: lo ya emitido con el gris oscuro de lo pasado y lo que falta más claro. El cambio de tono
                // marca la hora actual sin ninguna línea encima del texto (a petición de Suso).
                if (nowX != null && !focused) Modifier.drawBehind {
                    val cut = nowX.toPx().coerceIn(0f, size.width)
                    drawRect(GUIDE_PAST, size = androidx.compose.ui.geometry.Size(cut, size.height))
                    drawRect(
                        GUIDE_LIVE, topLeft = androidx.compose.ui.geometry.Offset(cut, 0f),
                        size = androidx.compose.ui.geometry.Size(size.width - cut, size.height),
                    )
                } else Modifier.background(bg)
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (reminder) {
                MiniClock(C.gold, 13.dp)
                Spacer(Modifier.width(6.dp))
            }
            if (archived) Text("↺ ", fontSize = Sz.small, fontWeight = FontWeight.Bold, color = C.gold)
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = Sz.small,
                fontWeight = if (live) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    focused -> C.gold
                    past -> C.text2
                    else -> Color.White
                },
            )
        }
    }
}

/** Gris de lo ya emitido (también la parte emitida del programa actual) y del programa en emisión. */
private val GUIDE_PAST = Color.White.copy(alpha = 0.035f)
private val GUIDE_LIVE = Color.White.copy(alpha = 0.10f)

/** Aviso de recordatorio: cuando está a punto de empezar un programa marcado, permite verlo con OK. */
@Composable
fun ReminderPopup(onVisible: (Boolean) -> Unit = {}, onWatch: (Prefs.Reminder) -> Unit) {
    var current by remember { mutableStateOf<Prefs.Reminder?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            if (current == null) {
                val now = System.currentTimeMillis()
                current = Repo.prefs.reminders().firstOrNull { it.start - now <= 60_000L && now - it.start < 10 * 60_000L }
                if (current != null) onVisible(true)
            }
            delay(15_000)
        }
    }
    val r = current ?: return
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(r.id) {
        delay(80)
        runCatching { fr.requestFocus() }
        delay(45_000)
        if (current?.id == r.id) {
            Repo.prefs.removeReminder(r.id)
            current = null
            onVisible(false)
        }
    }
    Box(Modifier.fillMaxSize().padding(30.dp), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.width(420.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xF20B140D))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniClock(C.gold, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("Empieza ahora", color = C.gold, fontSize = Sz.body, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text(r.title, color = Color.White, fontSize = Sz.sub, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(r.channel.name, color = C.text2, fontSize = Sz.body)
            Spacer(Modifier.height(14.dp))
            Row {
                TvButton("Ver ahora", "rem_watch", filled = true, focusRequester = fr) {
                    Repo.prefs.removeReminder(r.id)
                    current = null
                    onVisible(false)
                    onWatch(r)
                }
                Spacer(Modifier.width(10.dp))
                TvButton("Cerrar", "rem_close") {
                    Repo.prefs.removeReminder(r.id)
                    current = null
                    onVisible(false)
                }
            }
        }
    }
}


/** «Hoy», «Mañana», «Ayer» o el día de la semana con el número. */
private fun relDay(t: Long): String {
    fun dayNum(x: Long): Long {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = x }
        return c.get(java.util.Calendar.YEAR) * 1000L + c.get(java.util.Calendar.DAY_OF_YEAR)
    }
    val today = System.currentTimeMillis()
    return when (t) {
        in 0..Long.MAX_VALUE -> when {
            dayNum(t) == dayNum(today) -> "Hoy"
            dayNum(t) == dayNum(today + 24 * 3600_000L) -> "Mañana"
            dayNum(t) == dayNum(today - 24 * 3600_000L) -> "Ayer"
            else -> DAY.format(Date(t)).replaceFirstChar { it.uppercase() }
        }
        else -> ""
    }
}

/** Táctil: programación del día de un canal en lista vertical (se abre tocando su logo o nombre en la guía). */
@Composable
private fun ChannelDaySheet(ch: Item, now: Long, pv: Int, onPick: (EpgEntry?) -> Unit, onClose: () -> Unit) {
    var epg by remember(ch.key) { mutableStateOf<List<EpgEntry>?>(null) }
    LaunchedEffect(ch.key) { epg = runCatching { Repo.guideEpg(ch) }.getOrDefault(emptyList()) }
    val logo = remember(ch.key, Logos.version) { Logos.url(ch.name, ch.image) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF0C140E)),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(54.dp).height(38.dp).clip(RoundedCornerShape(6.dp)).background(if (logo != null) Color.White else C.card),
                    contentAlignment = Alignment.Center,
                ) { if (logo != null) ChannelLogoImage(logo, Modifier.fillMaxSize().padding(4.dp), fallback = ch.image) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(catLabel(ch.name), color = Color.White, fontSize = Sz.body, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Programación", color = C.text2, fontSize = Sz.small)
                }
                Text(
                    "✕", color = C.text3, fontSize = 20.sp,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { onClose() }.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
            val l = epg
            val base = floorHalfHour(now)
            val items = l?.filter { it.end > minWindow(ch, now) && it.start < base + 24 * 3600_000L }.orEmpty()
            when {
                l == null -> EmptyText("Cargando la guía…")
                items.isEmpty() -> EmptyText("Este canal no tiene guía")
                else -> {
                    val liveIdx = items.indexOfFirst { it.start <= now && it.end > now }.coerceAtLeast(0)
                    val st = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, liveIdx - 1))
                    LazyColumn(state = st, contentPadding = PaddingValues(vertical = 8.dp)) {
                        itemsIndexed(items, key = { k, e -> "$k:${e.start}" }) { k, e ->
                            val prevDay = if (k == 0) null else relDay(items[k - 1].start)
                            val day = relDay(e.start)
                            if (day != prevDay) Text(
                                day, color = C.gold, fontSize = Sz.small, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 16.dp, top = if (k == 0) 4.dp else 14.dp, bottom = 4.dp),
                            )
                            DayRow(ch, e, now, pv) { onPick(e) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayRow(ch: Item, e: EpgEntry, now: Long, pv: Int, onClick: () -> Unit) {
    val live = e.start <= now && e.end > now
    val past = e.end <= now
    val archived = past && ch.archive > 0 && e.archived != false
    val reminder = remember(pv, e.start) { Repo.prefs.hasReminder("${ch.key}@${e.start}") }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp))
            .background(if (live) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(enabled = live || archived || !past) { onClick() }
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            HM.format(Date(e.start)), color = if (past && !archived) C.text2.copy(alpha = 0.6f) else if (live) C.gold else C.text3,
            fontSize = Sz.small, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                e.title, color = if (past && !archived) C.text2.copy(alpha = 0.7f) else Color.White,
                fontSize = Sz.small, fontWeight = if (live) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (live) {
                val p = ((now - e.start).toFloat() / (e.end - e.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                ProgramBar(p, Modifier.padding(top = 3.dp).fillMaxWidth())
            }
        }
        val tag = when {
            live -> "▶ Ver"
            archived -> "↺ Ver"
            else -> null
        }
        if (reminder && tag == null) Box(Modifier.padding(start = 8.dp, top = 2.dp)) { MiniClock(C.gold, 14.dp) }
        if (tag != null) Text(tag, color = C.gold, fontSize = Sz.small, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
}


/** Reloj minimalista (círculo fino y dos agujas) para los programas con aviso. */
@Composable
private fun MiniClock(color: Color, size: Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val stroke = this.size.minDimension * 0.11f
        val r = this.size.minDimension / 2f - stroke / 2f
        val c = center
        drawCircle(color, radius = r, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        // Agujas a las 10 y 10 (minutero arriba, horario hacia la derecha).
        drawLine(color, c, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.62f), stroke, cap)
        drawLine(color, c, androidx.compose.ui.geometry.Offset(c.x + r * 0.45f, c.y), stroke, cap)
    }
}

/** Número 0-9 de una tecla del mando o del teclado numérico; null si no es un número. */
private fun digitOf(keyCode: Int): Int? = when (keyCode) {
    in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> keyCode - android.view.KeyEvent.KEYCODE_0
    in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - android.view.KeyEvent.KEYCODE_NUMPAD_0
    else -> null
}
