package com.suso.miiptv.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.suso.miiptv.data.Item
import com.suso.miiptv.data.Kind
import com.suso.miiptv.data.PlayItem
import com.suso.miiptv.data.Prefs
import com.suso.miiptv.data.Repo
import com.suso.miiptv.player.PlayQueue
import kotlinx.coroutines.launch

object Actions {
    @Suppress("UNUSED_PARAMETER")
    fun toast(ctx: Context, msg: String) = AppToast.show(msg)

    /** replace: abre en lugar de la ficha actual (títulos relacionados), así «Atrás» sale de una vez. */
    fun open(item: Item, replace: Boolean = false) {
        val s = when (item.kind) {
            Kind.MOVIE -> Screen.Movie(item)
            Kind.SERIES -> Screen.Series(item)
            Kind.LIVE -> return
        }
        if (replace) UiState.replaceTop(s) else UiState.push(s)
    }

    /**
     * Abre un título relacionado (OK o ▲ desde su carátula). Desde la ficha original se apila, para que Atrás vuelva
     * a ella; saltando de relacionado en relacionado cada uno sustituye al anterior: un solo Atrás vuelve a la original.
     */
    fun openRelated(item: Item) {
        val s = when (item.kind) {
            Kind.MOVIE -> Screen.Movie(item, related = true)
            Kind.SERIES -> Screen.Series(item, related = true)
            Kind.LIVE -> return
        }
        val top = UiState.stack.lastOrNull()
        val fromRelated = (top as? Screen.Movie)?.related == true || (top as? Screen.Series)?.related == true
        if (fromRelated) UiState.replaceTop(s) else UiState.push(s, returnFocus = false)
    }

    fun playLive(ctx: Context, list: List<Item>, index: Int, fromPreview: Boolean = false) {
        try {
            PlayQueue.start(ctx, list.map { Repo.playItem(it) }, index, 0, fromPreview)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            toast(ctx, e.message ?: "No se puede reproducir")
        }
    }

    /** Todos los episodios de la serie en orden (todas las temporadas), para pasar de uno al siguiente. */
    fun episodeQueue(seriesId: String, m: com.suso.miiptv.data.SeriesDetail, fallbackImage: String?): List<com.suso.miiptv.data.PlayItem> =
        m.seasons.flatMap { it.second }.map { ep ->
            com.suso.miiptv.data.PlayItem(
                key = "EP|$seriesId|${ep.id}",
                title = m.title,
                subtitle = "S${ep.season}E${ep.number} - ${sentenceLabel(ep.title)}",
                image = m.poster ?: fallbackImage,
                url = ep.url,
                live = false,
            )
        }

    private val scope = kotlinx.coroutines.MainScope()

    /**
     * OK en un título relacionado: lo reproduce sin abrir su ficha (arriba ya se veía su información).
     * Película: donde se dejó. Serie: el último episodio empezado o, si no, el primero. Si falla, abre la ficha.
     */
    fun playRelated(ctx: Context, item: Item) {
        if (item.kind == Kind.SERIES) {
            Repo.prefs.progressList().firstOrNull { it.play.key.startsWith("EP|${item.id}|") }?.let { return resume(ctx, it) }
        }
        scope.launch {
            val ok = runCatching {
                if (item.kind == Kind.SERIES) {
                    val m = Repo.seriesDetail(item)
                    val q = episodeQueue(item.id, m, item.image)
                    if (q.isEmpty()) return@runCatching false
                    PlayQueue.start(ctx, q, 0, Repo.prefs.progress(q[0].key)?.pos ?: 0L)
                } else {
                    val m = Repo.movieDetail(item)
                    val sub = listOfNotNull(m.year, m.genre).joinToString(" · ").ifBlank { null }
                    val p = PlayItem(item.key, m.title, sub, m.poster ?: item.image, Repo.streamUrl(m.item), false)
                    PlayQueue.start(ctx, listOf(p), 0, Repo.prefs.progress(item.key)?.pos ?: 0L)
                }
                true
            }.getOrElse { e -> if (e is kotlinx.coroutines.CancellationException) throw e; false }
            if (!ok) openRelated(item)
        }
    }

    fun resume(ctx: Context, p: Prefs.Progress) {
        val k = p.play.key
        // Episodio a medias («Continuar viendo»): se carga la serie entera para que al terminar siga el siguiente.
        if (k.startsWith("EP|")) {
            // «EP|serie|episodio»: el id de la serie puede llevar «|» (listas M3U).
            val seriesId = k.removePrefix("EP|").substringBeforeLast('|').takeIf { it.isNotEmpty() }
            if (seriesId != null) {
                scope.launch {
                    // Si la serie tarda en cargar, se avisa (antes no se veía nada durante unos segundos).
                    val hint = scope.launch {
                        kotlinx.coroutines.delay(800)
                        toast(ctx, "Cargando la serie…")
                    }
                    val m = kotlinx.coroutines.withTimeoutOrNull(5000) {
                        runCatching { Repo.seriesDetail(Item(Kind.SERIES, seriesId, p.play.title, image = p.play.image)) }.getOrNull()
                    }
                    hint.cancel()
                    val q = m?.let { episodeQueue(seriesId, it, p.play.image) }.orEmpty()
                    val i = q.indexOfFirst { it.key == k }
                    if (i >= 0) PlayQueue.start(ctx, q, i, p.pos) else PlayQueue.start(ctx, listOf(p.play), 0, p.pos)
                }
                return
            }
        }
        PlayQueue.start(ctx, listOf(p.play), 0, p.pos)
    }

    fun toggleFav(ctx: Context, item: Item) {
        val added = Repo.prefs.toggleFavorite(item)
        toast(ctx, if (added) "Añadido a favoritos" else "Quitado de favoritos")
    }

    fun openTrailer(ctx: Context, t: String) {
        val url = if (t.startsWith("http")) t else "https://www.youtube.com/watch?v=$t"
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast(ctx, "No hay ninguna app para ver el tráiler (instala YouTube)")
        }
    }
}
