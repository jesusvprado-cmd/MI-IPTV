package com.suso.miiptv.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.Prefs

sealed interface Screen {
    /** [related]: abierta desde «Títulos relacionados» de otra ficha (Atrás vuelve a esa ficha). */
    data class Movie(val item: Item, val related: Boolean = false) : Screen
    data class Series(val item: Item, val related: Boolean = false) : Screen
    data object Settings : Screen
    data object HiddenCats : Screen
    data object HiddenChannels : Screen
    data object CatOrder : Screen
    data object Sync : Screen
    data object MissingLogos : Screen
}

enum class Tab(val label: String) {
    HOME("Inicio"),
    LIVE("TV"),
    GUIDE("Guía"),
    MOVIES("Películas"),
    SERIES("Series"),
    SEARCH("Buscar"),
}

data class HomeRow(
    val key: String,
    val title: String,
    val kind: Kind?,
    val items: List<Item>,
    val progress: List<Prefs.Progress>? = null,
)

class BrowseState {
    var selected by mutableStateOf<String?>(null)
    var grid by mutableStateOf(LazyGridState())
    val cats = LazyListState()
    var focused by mutableStateOf<Item?>(null)
    var loadedSel: String? = null
    var lastItems: List<Item>? = null
    /** Última tarjeta de la cuadrícula que tuvo el foco (para volver a ella con ▶ desde las categorías). */
    var lastIdx = -1
    /** Tarjetas de la cuadrícula que están en pantalla, por posición. */
    val reqs = HashMap<Int, androidx.compose.ui.focus.FocusRequester>()
    /** Filas de categorías que están en pantalla. */
    val catReqs = HashMap<String, androidx.compose.ui.focus.FocusRequester>()
}

/** Estado de navegación que sobrevive al ir y volver de las fichas y del reproductor. */
object UiState {
    private var tabState = mutableStateOf(Tab.HOME)

    /** Al salir de Películas o Series a otra pestaña, su cuadrícula vuelve arriba (la categoría elegida se mantiene).
     *  Al ir a una ficha y volver no se cambia de pestaña, así que ahí sí se conserva la posición. */
    var tab: Tab
        get() = tabState.value
        set(v) {
            val old = tabState.value
            if (v != old) {
                val kind = when (old) { Tab.MOVIES -> Kind.MOVIE; Tab.SERIES -> Kind.SERIES; else -> null }
                kind?.let { browseStates[it] }?.let { st ->
                    st.grid = LazyGridState()
                    st.lastIdx = -1
                    st.focused = null
                }
            }
            tabState.value = v
        }

    /** true mientras el cursor está en el menú de arriba (pestañas o ajustes). */
    var topBarFocused by mutableStateOf(false)
    val stack = mutableStateListOf<Screen>()
    private val focusStack = ArrayList<String?>()

    private val browseStates = HashMap<Kind, BrowseState>()
    fun browseState(kind: Kind): BrowseState = browseStates.getOrPut(kind) { BrowseState() }

    var homeList = LazyListState()
        private set
    private val rowStates = HashMap<String, LazyListState>()
    fun rowState(key: String): LazyListState = rowStates.getOrPut(key) { LazyListState() }

    var homeCache: List<HomeRow>? = null
    var homeVer = ""
    var searchQuery = ""

    private val tabRequesters = HashMap<Tab, FocusRequester>()
    fun tabRequester(t: Tab): FocusRequester = tabRequesters.getOrPut(t) { FocusRequester() }

    /**
     * [returnFocus] = false: al volver, la pantalla de debajo coloca el cursor como al abrirla (p. ej. en Reproducir),
     * no donde estaba (desde un título relacionado, volvía a su carátula y arriba se veía otra vez ese título).
     */
    fun push(s: Screen, returnFocus: Boolean = true) {
        focusStack.add(if (returnFocus) FocusMemory.last else null)
        stack.add(s)
    }

    /** Cambia la pantalla de arriba por otra, sin añadir un paso más a «Atrás» (ficha → ficha relacionada). */
    fun replaceTop(s: Screen) {
        if (stack.isEmpty()) return push(s)
        stack[stack.lastIndex] = s
    }

    fun pop() {
        if (stack.isEmpty()) return
        stack.removeAt(stack.lastIndex)
        FocusMemory.restore = if (focusStack.isEmpty()) null else focusStack.removeAt(focusStack.lastIndex)
    }

    fun resetAll() {
        stack.clear()
        focusStack.clear()
        browseStates.clear()
        rowStates.clear()
        homeList = LazyListState()
        homeCache = null
        homeVer = ""
        searchQuery = ""
        tab = Tab.HOME
        FocusMemory.restore = null
    }
}
