package com.suso.miiptv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.suso.miiptv.data.Category
import com.suso.miiptv.data.ChannelNames
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.Repo
import kotlinx.coroutines.delay

/** Pestaña con los canales ya ocultos (la primera). */
private const val HIDDEN_TAB = "__ocultos"

/**
 * Ajustes › Canales ocultos: canales sueltos que no se quieren ver (p. ej. «Portada» en Movistar España). No salen en
 * TV, la guía, Inicio ni el buscador. Arriba, «Ocultos» y las categorías de canales; OK sobre un canal lo oculta o lo
 * vuelve a mostrar. Con el estilo de Pepino+: el cursor es el velo tenue con texto verde, sin títulos ni explicaciones.
 */
@Composable
fun HiddenChannelsScreen() {
    val prefs = Repo.prefs
    val hv = prefs.hiddenVersion
    var cats by remember { mutableStateOf<List<Category>>(emptyList()) }
    LaunchedEffect(Repo.dataVersion) {
        cats = runCatching { Repo.allCategories(Kind.LIVE) }.getOrDefault(emptyList())
    }
    var sel by remember { mutableStateOf(if (prefs.hasHiddenChannels()) HIDDEN_TAB else null) }
    LaunchedEffect(cats) { if (sel == null) sel = cats.firstOrNull()?.id }

    var channels by remember { mutableStateOf<List<Item>?>(null) }
    // En «Ocultos» no se recarga al mostrar uno: así no salta la lista bajo el cursor (se ve como «Visible»).
    LaunchedEffect(sel, Repo.dataVersion, if (sel == HIDDEN_TAB) -1 else hv) {
        val s = sel ?: return@LaunchedEffect
        channels = null
        channels = runCatching {
            if (s == HIDDEN_TAB) Repo.items(Kind.LIVE, null, withHidden = true).filter { prefs.isChannelHidden(it.key) }
            else Repo.items(Kind.LIVE, s, withHidden = true)
        }.getOrDefault(emptyList())
    }

    val firstFr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { firstFr.requestFocus() }
    }

    val touch = com.suso.miiptv.data.Device.touch
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = if (touch) 16.dp else 48.dp, vertical = if (touch) 20.dp else 28.dp)) {
        Text("Canales ocultos", color = Color.White, fontSize = Sz.title)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (prefs.hasHiddenChannels() || sel == HIDDEN_TAB) {
                TabChip("Ocultos", sel == HIDDEN_TAB, "hch_tab_hidden", focusRequester = firstFr) { sel = HIDDEN_TAB }
            }
            cats.forEachIndexed { i, c ->
                TabChip(
                    catLabel(c.name, Kind.LIVE), sel == c.id, "hch_tab_${c.id}",
                    focusRequester = if (i == 0 && !(prefs.hasHiddenChannels() || sel == HIDDEN_TAB)) firstFr else null,
                ) { sel = c.id }
            }
        }
        Spacer(Modifier.height(12.dp))
        val l = channels
        when {
            l == null -> Loading()
            l.isEmpty() -> EmptyText(if (sel == HIDDEN_TAB) "No hay canales ocultos" else "No hay canales")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
                items(l, key = { it.key }) { ch ->
                    val hidden = remember(ch.key, hv) { prefs.isChannelHidden(ch.key) }
                    ChannelToggleRow(ChannelNames.display(ch.name), hidden, "hch_${ch.key}") {
                        prefs.setChannelHidden(ch.key, !hidden)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelToggleRow(name: String, hidden: Boolean, focusKey: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .memFocus(focusKey) { focused = it }
            .tvClick(onClick = onClick)
            .focusVeil(focused)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            color = when {
                focused -> C.gold
                hidden -> C.text2
                else -> Color.White
            },
            fontSize = Sz.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        // Solo se marca lo oculto, en gris (un solo verde: el del cursor).
        if (hidden) Text("Oculto", color = C.text2, fontSize = Sz.body)
    }
}
