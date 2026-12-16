package com.suso.miiptv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suso.miiptv.data.Kind
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen() {
    // Si volvemos de una ficha, el foco lo recupera la tarjeta; si no, va a la pestaña.
    val restoring = remember { FocusMemory.restore != null }
    Box(Modifier.fillMaxSize().background(C.bg)) {
    // Un solo fondo liso en todas las pantallas, como en Pepino+ (sin el fondo difuminado con la carátula).
    val mainCtx = androidx.compose.ui.platform.LocalContext.current
    // Móvil o tablet en vertical: secciones abajo, como en cualquier app de móvil.
    val compact = com.suso.miiptv.data.Device.touch && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 700
    Column(Modifier.fillMaxSize()) {
        TopBar(restoring, compact)
        Box(
            Modifier.fillMaxWidth().weight(1f)
                // ▲ desde el contenido sube siempre a la sección abierta del menú, aunque la carátula esté a la
                // derecha (antes caía en la rueda de Ajustes, que queda justo encima).
                .focusProperties {
                    exit = { d ->
                        if (d == androidx.compose.ui.focus.FocusDirection.Up) UiState.tabRequester(UiState.tab).orDefault()
                        else FocusRequester.Default
                    }
                }
                .focusGroup()
                .fadeInOnChange(UiState.tab),
        ) {
            when (UiState.tab) {
                Tab.HOME -> HomeScreen()
                Tab.LIVE -> BrowseScreen(Kind.LIVE)
                Tab.GUIDE -> GuideScreen()
                Tab.MOVIES -> BrowseScreen(Kind.MOVIE)
                Tab.SERIES -> BrowseScreen(Kind.SERIES)
                Tab.SEARCH -> SearchScreen()
            }
        }
        if (compact) BottomNav()
    }
    // Aviso de programas con recordatorio.
    ReminderPopup { r -> Actions.playLive(mainCtx, listOf(r.channel), 0) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TopBar(restoring: Boolean, compact: Boolean = false) {
    // La sección cambia sola al ponerse encima (con una pausa corta para poder pasar de largo).
    var hovered by remember { mutableStateOf<Tab?>(null) }
    LaunchedEffect(hovered) {
        val h = hovered ?: return@LaunchedEffect
        delay(Motion.DWELL_MS)
        if (UiState.tab != h) UiState.tab = h
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(68.dp)
                // Móvil en horizontal: el menú se aparta de la cámara de la pantalla.
                .then(if (com.suso.miiptv.data.Device.touch) Modifier.displayCutoutPadding() else Modifier)
                .padding(horizontal = 24.dp)
                .onFocusChanged { UiState.topBarFocused = it.hasFocus },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Solo el logo, sin el nombre (como en Pepino+): el menú queda más despejado.
            Logo(34.dp)
            Spacer(Modifier.width(12.dp))
            if (compact) Spacer(Modifier.weight(1f))
            if (!compact) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        // Al subir al menú desde el contenido, el foco entra por la sección actual.
                        .focusProperties { enter = { UiState.tabRequester(UiState.tab).orDefault() } }
                        .focusGroup()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Tab.values().forEach { t ->
                                TopTab(
                                    text = t.label,
                                    // Buscar: solo la lupa.
                                    icon = if (t == Tab.SEARCH) Icons.Filled.Search else null,
                                    selected = UiState.tab == t,
                                    menuFocused = hovered != null,
                                    focusKey = "tab_${t.name}",
                                    focusRequester = UiState.tabRequester(t),
                                    requestInitial = !restoring && UiState.tab == t,
                                    onFocusChange = { f ->
                                        if (f) hovered = t else if (hovered == t) hovered = null
                                    },
                                ) {
                                    hovered = null
                                    if (UiState.tab != t) UiState.tab = t
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            // Perfil en uso (solo si hay varios).
            val profPv = com.suso.miiptv.data.Repo.prefs.version
            val profs = remember(profPv) { com.suso.miiptv.data.Repo.prefs.profiles() }
            if (profs.size > 1) {
                ProfileAvatar(com.suso.miiptv.data.Repo.prefs.currentProfile(), 26.dp)
                Spacer(Modifier.width(12.dp))
            }
            // Hora discreta: más pequeña y en gris tenue.
            // En el móvil en horizontal la hora quitaba sitio a las pestañas (se cortaba «Series»).
            if (!com.suso.miiptv.data.Device.touch) {
                Clock(fontSize = 14, color = C.textFaint)
                Spacer(Modifier.width(14.dp))
            }
            // Con la VPN conectada, el círculo del centro de la rueda pasa a ser un punto verde.
            val vpnOn = com.suso.miiptv.vpn.VpnManager.state == com.suso.miiptv.vpn.VpnManager.State.ON
            TopIcon(SettingsGear, "Ajustes", "tab_settings", centerDot = if (vpnOn) C.greenStrong else null) { UiState.push(Screen.Settings) }
        }
    }
}

/** Hora en la esquina, como en las apps de TV. */
@Composable
fun Clock(fontSize: Int = 17, color: androidx.compose.ui.graphics.Color = C.textInactive) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 50)
        }
    }
    androidx.compose.material3.Text(
        // Mismo estilo que las secciones del menú (Inicio, TV en directo...).
        hm(now), color = color, fontSize = fontSize.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontFamily = Manrope, maxLines = 1,
    )
}

/**
 * Sección del menú superior: la activa en dorado y negrita; la que tiene el cursor del mando
 * se agranda un poco con un brillo suave detrás (sin recuadro blanco).
 */
@Composable
private fun TopTab(
    text: String,
    icon: ImageVector? = null,
    selected: Boolean,
    menuFocused: Boolean,
    focusKey: String,
    focusRequester: FocusRequester,
    requestInitial: Boolean,
    onFocusChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (requestInitial) {
            delay(80)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // Como en Pepino+: la sección resaltada lleva un recuadro redondeado tenue detrás y el texto en verde.
    // Con el cursor en el menú solo se resalta la del cursor; si estás abajo, la sección activa.
    // Verde = la sección en la que estás; recuadro (globo) = dónde está el cursor.
    // Moviéndote por las pestañas solo va en verde la del cursor (la sección cambia un instante después).
    val color = if (focused || (selected && !menuFocused)) C.gold else C.textInactive
    Box(
        Modifier
            .focusRequester(focusRequester)
            .memFocus(focusKey) {
                focused = it
                onFocusChange(it)
            }
            .tvClick(onClick = onClick)
            .background(if (focused) C.focusFill else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            // Hueco fijo: el menú no se mueve aunque la lupa crezca un poco con el cursor.
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = text, tint = iconTint(color), modifier = Modifier.size(25.dp))
            }
        } else {
            // Texto invisible en negrita: reserva el ancho para que el menú no se mueva al cambiar el grosor.
            Text(text, color = Color.Transparent, fontSize = Sz.emph, maxLines = 1, fontWeight = FontWeight.ExtraBold)
            Text(
                text, color = color, fontSize = Sz.emph, maxLines = 1,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * En un icono de trazo fino, el verde claro de las palabras se ve casi gris en la tele: los iconos usan
 * un verde algo más intenso para que se vean del mismo verde que las palabras del menú.
 */
private fun iconTint(c: Color): Color = if (c == C.gold) C.greenIcon else c

/**
 * Rueda de Ajustes de líneas finas, como los iconos de Ajustes y del reproductor: dientes redondeados y un círculo
 * en el centro (con la VPN conectada se convierte en un punto verde). Trazado de Lucide (licencia ISC).
 */
private val SettingsGear: ImageVector by lazy {
    lineIcon(
        "l_ajustes",
        "M12.22,2h-0.44a2,2 0 0,0 -2,2v0.18a2,2 0 0,1 -1,1.73l-0.43,0.25a2,2 0 0,1 -2,0l-0.15,-0.08a2,2 0 0,0 -2.73,0.73" +
            "l-0.22,0.38a2,2 0 0,0 0.73,2.73l0.15,0.1a2,2 0 0,1 1,1.72v0.51a2,2 0 0,1 -1,1.74l-0.15,0.09a2,2 0 0,0 -0.73,2.73" +
            "l0.22,0.38a2,2 0 0,0 2.73,0.73l0.15,-0.08a2,2 0 0,1 2,0l0.43,0.25a2,2 0 0,1 1,1.73V20a2,2 0 0,0 2,2h0.44" +
            "a2,2 0 0,0 2,-2v-0.18a2,2 0 0,1 1,-1.73l0.43,-0.25a2,2 0 0,1 2,0l0.15,0.08a2,2 0 0,0 2.73,-0.73l0.22,-0.39" +
            "a2,2 0 0,0 -0.73,-2.73l-0.15,-0.08a2,2 0 0,1 -1,-1.74v-0.5a2,2 0 0,1 1,-1.74l0.15,-0.09a2,2 0 0,0 0.73,-2.73" +
            "l-0.22,-0.38a2,2 0 0,0 -2.73,-0.73l-0.15,0.08a2,2 0 0,1 -2,0l-0.43,-0.25a2,2 0 0,1 -1,-1.73V4a2,2 0 0,0 -2,-2Z " +
            "M15,12A3,3 0 1,1 9,12A3,3 0 1,1 15,12Z",
    )
}

/** Icono del menú superior (Ajustes) con el mismo estilo que las secciones. */
@Composable
private fun TopIcon(icon: ImageVector, label: String, focusKey: String, centerDot: Color? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Igual que las secciones del menú: con el cursor, verde y el mismo recuadro tenue detrás (aquí redondo).
    val color = if (focused) C.gold else C.textInactive
    Box(
        Modifier
            .memFocus(focusKey) { focused = it }
            .tvClick(onClick = onClick)
            .background(if (focused) C.focusFill else Color.Transparent, androidx.compose.foundation.shape.CircleShape)
            .padding(9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = iconTint(color), modifier = Modifier.size(26.dp))
        // Punto del centro de la rueda: tapa el círculo de radio 3 y su trazo (6 + 1,6 de 24 unidades).
        if (centerDot != null) Box(Modifier.size(26.dp * 7.6f / 24f).clip(androidx.compose.foundation.shape.CircleShape).background(centerDot))
    }
}


/** Iconos de las secciones (barra de abajo en el móvil). */
/** Iconos del menú de abajo (móvil en vertical): de líneas finas, como los de Ajustes y del reproductor. */
private val TAB_ICONS: Map<Tab, ImageVector> by lazy {
    mapOf(
        Tab.HOME to lineIcon("l_inicio", "M4,10.5L12,4L20,10.5V19a1,1 0,0 1,-1,1H15V14.5H9V20H5a1,1 0,0 1,-1,-1Z"),
        Tab.LIVE to lineIcon("l_tv", "M4,7.5H20a1,1 0,0 1,1,1V18a1,1 0,0 1,-1,1H4a1,1 0,0 1,-1,-1V8.5a1,1 0,0 1,1,-1Z M8.5,3.5L12,7.5L15.5,3.5"),
        Tab.GUIDE to SetIcons.guide,
        Tab.MOVIES to lineIcon(
            "l_peliculas",
            "M4,4H20a1,1 0,0 1,1,1V19a1,1 0,0 1,-1,1H4a1,1 0,0 1,-1,-1V5a1,1 0,0 1,1,-1Z M7,4V20 M17,4V20 " +
                "M3,8.5H7 M3,15.5H7 M17,8.5H21 M17,15.5H21",
        ),
        Tab.SERIES to lineIcon(
            "l_series",
            "M8,8H19a1,1 0,0 1,1,1V18a1,1 0,0 1,-1,1H8a1,1 0,0 1,-1,-1V9a1,1 0,0 1,1,-1Z M4,15V5a1,1 0,0 1,1,-1H16 M12,11V16L16,13.5Z",
        ),
        Tab.SEARCH to lineIcon("l_buscar", "M17.5,10.5A7,7 0,1 1,3.5,10.5A7,7 0,1 1,17.5,10.5Z M15.5,15.5L20.5,20.5"),
    )
}

/** Barra de secciones abajo (móvil y tablet en vertical). */
@Composable
private fun BottomNav() {
    Column(Modifier.fillMaxWidth().background(C.bg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
        Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.values().forEach { t ->
                val sel = UiState.tab == t
                val col = if (sel) C.gold else C.text2
                androidx.compose.foundation.layout.Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { if (UiState.tab != t) UiState.tab = t },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Solo iconos, todos a la misma altura (con el nombre bajo la activa, su icono subía y quedaba
                    // descolocado). La sección activa: icono verde sobre el globo tenue, como en la tele.
                    Box(
                        Modifier
                            .background(if (sel) C.focusFill else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(TAB_ICONS.getValue(t), contentDescription = if (t == Tab.SEARCH) "Buscar" else t.label, tint = iconTint(col), modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}
