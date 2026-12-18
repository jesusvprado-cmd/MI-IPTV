package com.suso.miiptv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.Normalizer

data class SearchResult(val live: List<Item>, val movies: List<Item>, val series: List<Item>)

/** Punto único de acceso a los datos. Se usa siempre desde el hilo principal. */
object Repo {
    lateinit var prefs: Prefs
        private set
    var config: Config? = null
        private set
    var source: Source? = null
        private set

    /** Cambia al recargar o cambiar de lista, para que las pantallas vuelvan a cargar. */
    var dataVersion by mutableIntStateOf(0)
        private set

    private val catCache = HashMap<Kind, List<Category>>()
    private val itemCache = HashMap<String, List<Item>>()
    /** Guía de cada canal: como mucho la de los últimos 150 canales vistos (antes crecía sin límite). */
    private val epgCache = lru<String, Pair<Long, List<EpgEntry>>>(150)
    private var searchIndex: List<SearchEntry>? = null
    private val searchMutex = Mutex()

    private val ADULT = Regex(
        "(adult|adulto|xxx|\\+ ?18|18 ?\\+|\\bporn|erotic|erótic|erotik|\\bsexy?\\b|\\bhot\\b|playboy|hustler|brazzers|onlyfans)",
        RegexOption.IGNORE_CASE,
    )

    fun isAdult(name: String): Boolean = ADULT.containsMatchIn(name)

    fun isReady() = ::prefs.isInitialized

    fun init(ctx: Context) {
        if (isReady()) return
        DiskCache.init(ctx.applicationContext)
        prefs = Prefs(ctx.applicationContext)
        prefs.loadConfig()?.let {
            // La lista que ya había antes de existir «Mis listas» también queda guardada.
            if (prefs.savedLists().none { s -> prefs.isCurrentList(s, it) }) prefs.rememberList(it)
            activate(it, createSource(it))
        }
    }

    fun createSource(cfg: Config): Source = if (cfg.type == "xtream") XtreamSource(cfg) else M3uSource(cfg)

    private fun activate(cfg: Config, src: Source) {
        config = cfg
        Http.userAgent = cfg.userAgent.ifBlank { Http.DEFAULT_UA }
        source = src
        clear()
    }

    fun save(cfg: Config, src: Source = createSource(cfg)) {
        // Lista nueva o cambiada: lo guardado de la anterior ya no sirve.
        DiskCache.clear()
        refreshEpg()
        prefs.saveConfig(cfg)
        prefs.rememberList(cfg)
        activate(cfg, src)
    }

    /** Vuelve a descargar la lista desde cero (también lo guardado en el aparato). */
    private var expiryAt: Pair<Long, Long?>? = null

    /**
     * Fecha de caducidad de la suscripción (o null si no tiene o no se sabe). Se pregunta al servidor como mucho
     * una vez cada 6 horas.
     */
    suspend fun subscriptionExpiry(): Long? {
        val now = System.currentTimeMillis()
        expiryAt?.let { (t, v) -> if (now - t < 6 * 3600_000L) return v }
        val v = runCatching { source?.check()?.expiry }.getOrNull()
        expiryAt = now to v
        return v
    }

    fun reload() {
        DiskCache.clear()
        refreshEpg()
        config?.let { activate(it, createSource(it)) }
    }

    private fun clear() {
        catCache.clear()
        itemCache.clear()
        itemsInFlight.clear()
        epgCache.clear()
        searchIndex = null
        dataVersion++
    }

    private fun src(): Source = source ?: throw IOException("No hay ninguna lista configurada.")

    /** Todas las categorías, incluidas las ocultas (para la pantalla de Ajustes). */
    suspend fun allCategories(kind: Kind): List<Category> {
        // Lo guardado en memoria es el orden de la lista: el tuyo se aplica siempre al devolverlo.
        catCache[kind]?.let { return orderCategories(it, prefs.catOrder(orderKey(kind))) }
        val l = src().categories(kind)
        // Las categorías nuevas con nombre de adultos se ocultan solas (una única vez).
        val keys = l.map { prefs.catKey(kind, it.id) }
        val fresh = prefs.unseen(keys).toSet()
        if (fresh.isNotEmpty()) {
            val adult = l.filter { prefs.catKey(kind, it.id) in fresh && isAdult(it.name) }.map { prefs.catKey(kind, it.id) }
            if (adult.isNotEmpty()) prefs.setHidden(adult, true)
            prefs.markSeen(fresh)
        }
        catCache[kind] = l
        return orderCategories(l, prefs.catOrder(orderKey(kind)))
    }

    /** Orden propio de las categorías, por lista (cada lista tiene sus categorías) y por tipo. */
    private fun orderKey(kind: Kind): String =
        "catOrder_${kind.name}_" + (config?.let { Prefs.listKey(it).hashCode().toUInt().toString(16) } ?: "")

    /** Guarda el orden (ids de las categorías visibles; vacío = el de la lista). Las ocultas van detrás. */
    fun setCategoryOrder(kind: Kind, ids: List<String>) {
        val all = catCache[kind]?.let { orderCategories(it, prefs.catOrder(orderKey(kind))) }.orEmpty()
        val full = if (ids.isEmpty()) emptyList() else ids + all.map { it.id }.filter { it !in ids }
        prefs.setCatOrder(orderKey(kind), full)
    }

    /** Categorías visibles. */
    suspend fun categories(kind: Kind): List<Category> =
        allCategories(kind).filter { !prefs.isHidden(kind, it.id) }

    fun visible(item: Item): Boolean =
        (item.categoryId.isEmpty() || !prefs.isHidden(item.kind, item.categoryId)) &&
            !(item.kind == Kind.LIVE && prefs.isChannelHidden(item.key))

    /**
     * Títulos de una categoría. Los canales ocultos uno a uno (Ajustes › Canales ocultos) no salen en TV, la guía ni
     * Inicio; con [withHidden] sí (para buscar un canal por su clave o para la propia pantalla de ocultarlos).
     */
    suspend fun items(kind: Kind, cat: String?, withHidden: Boolean = false): List<Item> {
        val l = allItems(kind, cat)
        if (withHidden || kind != Kind.LIVE || !prefs.hasHiddenChannels()) return l
        return withContext(Dispatchers.Default) { l.filter { !prefs.isChannelHidden(it.key) } }
    }

    private suspend fun allItems(kind: Kind, cat: String?): List<Item> {
        val k = "${kind.name}|${cat ?: "*"}"
        itemCache[k]?.let { return it }
        val version = dataVersion
        val everything = itemCache["${kind.name}|*"]
        // Filtrar el catálogo entero (decenas de miles de títulos) se hace fuera de la pantalla: en la Mi Box daba un tirón.
        val raw = if (cat != null && everything != null) withContext(Dispatchers.Default) { everything.filter { it.categoryId == cat } }
        else fetchOnce(k) { withContext(Dispatchers.Default) { src().items(kind, cat) } }
        // Mientras se descargaba se cambió o recargó la lista: esto es de la anterior, no se guarda.
        if (version != dataVersion) return raw
        // Canales: nombre sin «Movistar» delante de los autonómicos y familias numeradas en orden (1, 2, 3...).
        val l = if (kind == Kind.LIVE) withContext(Dispatchers.Default) { ChannelNames.tidy(raw, sortGroups = cat != null) } else raw
        // Sección de cada canal: algunos logos se retocan según la sección (Liga RFEF, Fanplay...).
        if (kind == Kind.LIVE) runCatching {
            val names = allCategories(kind).associate { it.id to it.name }
            Logos.setSections(l.associate { it.name to (names[it.categoryId] ?: "") })
        }
        itemCache[k] = l
        // Logos de la categoría calculados por adelantado, en segundo plano: al pintar las tarjetas ya están
        // (en la Mi Box se notaba un tirón al abrir categorías grandes).
        if (kind == Kind.LIVE && cat != null) repoScope.launch(Dispatchers.Default) {
            for (it in l) runCatching { Logos.url(it.name, it.image) }
        }
        return l
    }

    private val itemsInFlight = HashMap<String, kotlinx.coroutines.Deferred<List<Item>>>()

    /**
     * Una sola descarga por lista a la vez: si Inicio, Buscar y la guía piden el catálogo completo al mismo tiempo,
     * esperan todos a la misma (antes se descargaba dos o tres veces, muy lento en la Mi Box con catálogos grandes).
     */
    private suspend fun fetchOnce(k: String, block: suspend () -> List<Item>): List<Item> {
        itemsInFlight[k]?.let { return it.await() }
        val job = repoScope.async {
            try {
                block()
            } finally {
                itemsInFlight.remove(k)
            }
        }
        itemsInFlight[k] = job
        return job.await()
    }

    suspend fun latest(kind: Kind): List<Item> {
        val k = "${kind.name}|__recent"
        val sorted = itemCache[k] ?: run {
            allCategories(kind)
            val everything = allItems(kind, null)
            val s = withContext(Dispatchers.Default) { everything.sortedByDescending { it.added } }
            itemCache[k] = s
            s
        }
        return withContext(Dispatchers.Default) { sorted.asSequence().filter { visible(it) }.take(300).toList() }
    }

    fun favorites(kind: Kind): List<Item> = prefs.favorites().filter { it.kind == kind && visible(it) }
        .map { if (it.kind == Kind.LIVE) it.copy(name = ChannelNames.display(it.name)) else it }

    /**
     * Fichas ya pedidas, en memoria unos minutos: al abrir un título relacionado (ya cargado al pasar por su carátula)
     * sale al momento, sin volver a pedirlo. Va por lista (`src()`), para no mezclar listas distintas.
     */
    private class CachedDetail(val src: Any, val at: Long, val value: Any)
    private val detailCache = object : LinkedHashMap<String, CachedDetail>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedDetail>?) = size > 80
    }
    private const val DETAIL_TTL_MS = 10 * 60_000L

    private suspend fun <T : Any> cachedDetail(item: Item, load: suspend () -> T): T {
        val s = src()
        val now = System.currentTimeMillis()
        synchronized(detailCache) { detailCache[item.key] }?.let { c ->
            @Suppress("UNCHECKED_CAST")
            if (c.src === s && now - c.at < DETAIL_TTL_MS) (c.value as? T)?.let { return it }
        }
        val v = load()
        synchronized(detailCache) { detailCache[item.key] = CachedDetail(s, now, v) }
        return v
    }

    /** La ficha si ya está en memoria (sin pedir nada): la pantalla sale entera desde el primer momento. */
    fun peekDetail(item: Item): Any? {
        val c = synchronized(detailCache) { detailCache[item.key] } ?: return null
        return c.value.takeIf { c.src === source && System.currentTimeMillis() - c.at < DETAIL_TTL_MS }
    }

    suspend fun movieDetail(item: Item): MovieDetail = cachedDetail(item) { src().movieDetail(item) }

    suspend fun seriesDetail(item: Item): SeriesDetail = cachedDetail(item) { src().seriesDetail(item) }

    suspend fun epg(item: Item): List<EpgEntry> {
        if (!prefs.epgEnabled || item.kind != Kind.LIVE) return emptyList()
        val now = System.currentTimeMillis()
        val c = epgCache[item.key]
        val raw = if (c != null && now - c.first < 10 * 60_000L) {
            c.second
        } else {
            val provider = suspend {
                try {
                    // Primero la guía completa (un solo archivo para todos los canales); si el proveedor no la da,
                    // la de cada canal, salvo si el servidor ha pedido esperar.
                    providerXml(item)?.filter { it.end > now }
                        ?: if (Http.busy()) emptyList() else src().epg(item)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    ErrorLog.once("epg-proveedor", "Guía del proveedor: ${e.message ?: e.javaClass.simpleName}")
                    emptyList()
                }
            }
            val external = suspend {
                try {
                    ExternalEpg.epg(item)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    ErrorLog.once("epg-externa", "Guía externa: ${e.message ?: e.javaClass.simpleName}")
                    emptyList()
                }
            }
            val l = when (prefs.epgMode) {
                "external" -> external()
                "both" -> provider().ifEmpty { external() }
                else -> provider()
            }
            epgCache[item.key] = now to l
            l
        }
        // Ajuste de hora elegido en Ajustes → Guía.
        val shift = prefs.epgOffset * 60_000L
        val l = if (shift == 0L) raw else raw.map { it.copy(start = it.start + shift, end = it.end + shift) }
        return l.filter { it.end > now }
    }

    /** Guía completa del proveedor para este canal; null si no está disponible. */
    private suspend fun providerXml(item: Item): List<EpgEntry>? {
        val url = src().xmltvUrl() ?: return null
        return ProviderEpg.entries(item, url)
    }

    /** Vuelve a pedir la guía (Ajustes → Guía → Actualizar). */
    fun refreshEpg() {
        epgCache.clear()
        ExternalEpg.reset()
        ProviderEpg.reset()
        synchronized(guideCache) { guideCache.clear() }
    }

    fun streamUrl(item: Item): String = item.url ?: src().streamUrl(item)

    private val guideCache = lru<String, Pair<Long, List<EpgEntry>>>(400)

    /** Programación para la guía en parrilla: la completa del proveedor (si la da) o, si no, la de siempre. */
    suspend fun guideEpg(item: Item): List<EpgEntry> {
        if (!prefs.epgEnabled || item.kind != Kind.LIVE) return emptyList()
        val now = System.currentTimeMillis()
        synchronized(guideCache) { guideCache[item.key] }?.let { if (now - it.first < 15 * 60_000L) return it.second }
        // Si ya se está pidiendo (la carga anticipada de la guía y la fila en pantalla a la vez), se espera a esa.
        val running = guideInFlight[item.key]
        if (running != null) return running.await()
        val job = repoScope.async {
            try {
                loadGuide(item)
            } finally {
                guideInFlight.remove(item.key)
            }
        }
        guideInFlight[item.key] = job
        return job.await()
    }

    private val guideInFlight = HashMap<String, kotlinx.coroutines.Deferred<List<EpgEntry>>>()

    /** Para las cargas compartidas: siguen aunque la pantalla que las pidió ya no esté (el resultado queda guardado). */
    private val repoScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

    private suspend fun loadGuide(item: Item): List<EpgEntry> {
        val now = System.currentTimeMillis()
        val full = try {
            when {
                prefs.epgMode == "external" -> emptyList()
                // Guía completa en un solo archivo; si no la hay, la de cada canal (salvo si el servidor pide esperar).
                else -> providerXml(item) ?: if (Http.busy()) emptyList() else src().fullEpg(item)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ErrorLog.once("guia-completa", "Guía en parrilla: ${e.message ?: e.javaClass.simpleName}")
            emptyList()
        }
        val shift = prefs.epgOffset * 60_000L
        val l = (if (full.isNotEmpty()) full.map { it.copy(start = it.start + shift, end = it.end + shift) } else epg(item))
            .filter { it.end > now - 26 * 3600_000L }
        synchronized(guideCache) { guideCache[item.key] = now to l }
        return l
    }

    /**
     * ¿Guarda de verdad el servidor lo emitido en este canal? Lo dice la guía completa: si el proveedor marca
     * cada programa (has_archive) y ninguno de los ya emitidos está grabado, no lo guarda aunque el canal diga
     * que sí. null = el proveedor no lo indica (entonces se hace caso a lo que dice el canal).
     */
    suspend fun archiveWorks(ch: Item): Boolean? {
        if (ch.archive <= 0) return false
        val now = System.currentTimeMillis()
        // La guía completa (XMLTV) no dice qué está grabado: se mira la de este canal (una sola petición, guardada 2 h).
        val flags = try {
            src().fullEpg(ch).filter { it.end <= now }.mapNotNull { it.archived }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return null
        }
        return if (flags.isEmpty()) null else flags.any { it }
    }

    /** Dirección para ver un programa ya emitido o empezar uno desde el principio (null si no se puede). */
    fun catchupUrl(item: Item, e: EpgEntry): String? {
        val shift = prefs.epgOffset * 60_000L
        val start = e.start - shift
        val minutes = ((e.end - e.start) / 60_000L).toInt() + 2
        val all = try {
            src().catchupUrls(item, start, minutes)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ErrorLog.add("Ver desde el principio: ${e.message ?: e.javaClass.simpleName}")
            emptyList()
        }
        // Si el servidor rechaza una, el reproductor prueba la siguiente (ver [nextCatchup]).
        if (catchupNext.size > 500) catchupNext.clear()
        for (i in 0 until all.size - 1) catchupNext[all[i]] = all[i + 1]
        return all.firstOrNull()
    }

    private val catchupNext = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Siguiente dirección que probar para un programa emitido cuando el servidor rechaza [url]. */
    fun nextCatchup(url: String): String? = catchupNext[url]

    fun playItem(item: Item): PlayItem = PlayItem(
        key = item.key,
        title = item.name,
        image = item.image,
        url = streamUrl(item),
        live = item.kind == Kind.LIVE,
        channel = if (item.kind == Kind.LIVE) item else null,
    )

    private val ACCENTS = Regex("\\p{Mn}+")

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")

    /**
     * Android pide memoria (la Mi Box va justa): se suelta lo que se puede volver a calcular —
     * el índice de búsqueda, las guías y las listas por categoría (se sacan al momento del catálogo completo).
     */
    fun trimMemory(level: Int) {
        if (!isReady()) return
        if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return
        searchIndex = null
        epgCache.clear()
        synchronized(guideCache) { guideCache.clear() }
        catchupNext.clear()
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            itemCache.keys.filter { !it.endsWith("|*") }.forEach { itemCache.remove(it) }
        }
    }

    /** Prepara el índice de búsqueda en segundo plano (al abrir Buscar, mientras escribes). */
    suspend fun warmSearch() {
        runCatching { searchIndex() }
    }

    private suspend fun searchIndex(): List<SearchEntry> =
        searchMutex.withLock {
            searchIndex ?: run {
                val everything = ArrayList<Item>()
                for (k in Kind.values()) {
                    try {
                        allCategories(k)
                        everything.addAll(allItems(k, null))
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        // Si un tipo falla, se busca en los demás.
                    }
                }
                val built = withContext(Dispatchers.Default) { everything.map { SearchEntry(searchKey(it.name), it) } }
                searchIndex = built
                built
            }
        }

    suspend fun search(q: String): SearchResult {
        val nq = searchKey(q)
        // Sin texto no se busca (antes recorría y devolvía todo el catálogo).
        if (nq.replace(" ", "").length < 2) return SearchResult(emptyList(), emptyList(), emptyList())
        val idx = searchIndex()
        val found = withContext(Dispatchers.Default) {
            val exact = idx.filter { it.matches(nq) && visible(it.item) }
            // Sin nada: se perdona una letra de más, de menos o cambiada en cada palabra («brakin bad»).
            val words = nq.split(' ').filter { it.isNotEmpty() }
            (if (exact.isEmpty() && words.any { it.length >= 4 }) idx.filter { it.fuzzy(words) && visible(it.item) } else exact)
                // Primero los que empiezan por lo buscado, luego los que lo tienen en medio.
                .sortedBy { if (it.key.startsWith(nq) || it.compact.startsWith(nq.replace(" ", ""))) 0 else 1 }
                .map { it.item }
        }
        return SearchResult(
            live = found.filter { it.kind == Kind.LIVE }.take(60),
            movies = found.filter { it.kind == Kind.MOVIE }.take(60),
            series = found.filter { it.kind == Kind.SERIES }.take(60),
        )
    }
}

/**
 * Texto para buscar: minúsculas, sin acentos y sin signos («Spider-Man: No Way Home» → «spider man no way home»).
 */
internal fun searchKey(s: String): String = Repo.norm(s).replace(NOT_WORD, " ").trim()

private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

/** Un título en el índice de búsqueda, con su texto normalizado y el mismo sin espacios. */
internal class SearchEntry(val key: String, val item: Item) {
    val compact: String = key.replace(" ", "")

    /**
     * Vale si están todas las palabras buscadas, en cualquier orden («rey perdido» encuentra «El rey perdido»
     * y «perdido rey»), o si coincide quitando espacios («spiderman» encuentra «Spider-Man»).
     */
    fun matches(q: String): Boolean {
        if (key.contains(q)) return true
        val words = q.split(' ')
        if (words.size > 1 && words.all { key.contains(it) }) return true
        return compact.contains(q.replace(" ", ""))
    }

    private val words: List<String> by lazy { key.split(' ') }

    /** Cada palabra buscada está en el título o se parece a una de sus palabras (una letra de diferencia). */
    fun fuzzy(q: List<String>): Boolean = q.all { w ->
        key.contains(w) || (w.length >= 4 && words.any { near(w, it) || (it.length > w.length && near(w, it.take(w.length + 1))) })
    }
}

/** ¿Se diferencian en una sola letra (sobra, falta o cambia)? */
internal fun near(a: String, b: String): Boolean {
    if (kotlin.math.abs(a.length - b.length) > 1) return false
    var i = 0
    var j = 0
    var edits = 0
    while (i < a.length && j < b.length) {
        if (a[i] == b[j]) {
            i++; j++
            continue
        }
        if (++edits > 1) return false
        when {
            a.length > b.length -> i++
            a.length < b.length -> j++
            else -> { i++; j++ }
        }
    }
    return edits + (a.length - i) + (b.length - j) <= 1
}

/** Mapa que guarda como mucho [max] elementos: al pasar, se va el que hace más tiempo que no se usa. */
private fun <K, V> lru(max: Int): LinkedHashMap<K, V> = object : LinkedHashMap<K, V>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > max
}


/**
 * Pone las categorías en el orden guardado. Las que no están en él (nuevas en la lista) quedan justo detrás
 * de la que tenían delante en la lista del proveedor, para que no acaben todas al final.
 */
fun orderCategories(provider: List<Category>, saved: List<String>): List<Category> {
    if (saved.isEmpty()) return provider
    val byId = provider.associateBy { it.id }
    val out = saved.mapNotNull { byId[it] }.distinctBy { it.id }.toMutableList()
    val placed = out.mapTo(HashSet()) { it.id }
    for ((i, c) in provider.withIndex()) {
        if (c.id in placed) continue
        val prev = (i - 1 downTo 0).map { provider[it].id }.firstOrNull { it in placed }
        val at = if (prev == null) 0 else out.indexOfFirst { it.id == prev } + 1
        out.add(at, c)
        placed.add(c.id)
    }
    return out
}
