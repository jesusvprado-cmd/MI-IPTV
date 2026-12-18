package com.suso.miiptv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/** Número de TMDB válido (solo cifras, distinto de 0), o null. */
fun tmdbIdOf(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.trimStart('0').isNotEmpty() }

/**
 * Logos de películas y series desde TMDB, para la portada de Inicio (como en Pepino+). Hace falta la clave de TMDB
 * en Ajustes; sin ella, o si el título no tiene logo, se usa el título en texto. Cada logo se busca una sola vez y
 * se guarda en el aparato.
 */
object Tmdb {
    private val memory = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** El logo si ya se buscó antes (sin pedir nada), para enseñarlo desde el primer momento. */
    fun cached(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        if (Repo.prefs.tmdbKey.isBlank()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        return (memory[ck] ?: stored(ck))?.ifEmpty { null }
    }

    /** Sin logo: se apunta la fecha y se vuelve a mirar pasada una semana (TMDB los va añadiendo). */
    private const val NONE = "none:"
    private const val RETRY_MS = 7L * 24 * 3600_000

    /** Lo guardado en el aparato: la dirección, "" si no tiene logo (hace menos de una semana) o null si hay que buscarlo. */
    private fun stored(ck: String): String? {
        val v = Repo.prefs.tmdbLogo(ck) ?: return null
        if (v.startsWith("http")) return v
        // "" (versiones anteriores, que solo miraban español e inglés) o "none:fecha" ya pasada: se vuelve a buscar.
        val at = v.removePrefix(NONE).toLongOrNull() ?: return null
        return if (System.currentTimeMillis() - at < RETRY_MS) "" else null
    }

    /** Dirección del logo (primero en español, si no en inglés o sin idioma), o null. */
    suspend fun logo(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        val key = Repo.prefs.tmdbKey.trim()
        if (key.isEmpty()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        (memory[ck] ?: stored(ck))?.let { memory[ck] = it; return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            try {
                // Clave v3 (32 letras y cifras) en la dirección; el token de lectura (empieza por «eyJ») en la cabecera.
                val bearer = key.startsWith("eyJ")
                // Todos los idiomas: si no hay en español ni en inglés, vale el del idioma original (p. ej. italiano).
                val url = "https://api.themoviedb.org/3/$ck/images" + if (bearer) "" else "?api_key=$key"
                val req = Request.Builder().url(url).apply { if (bearer) header("Authorization", "Bearer $key") }.build()
                val body = Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null // clave mal puesta o sin red: se vuelve a intentar otro día
                    r.body?.string() ?: ""
                }
                val logos = JSONObject(body).optJSONArray("logos")
                var best: String? = null
                var bestRank = Int.MAX_VALUE
                if (logos != null) for (i in 0 until logos.length()) {
                    val o = logos.optJSONObject(i) ?: continue
                    val path = o.optString("file_path")
                    // Solo PNG: los SVG no se pueden pintar.
                    if (!path.endsWith(".png", ignoreCase = true)) continue
                    val rank = when (if (o.isNull("iso_639_1")) null else o.optString("iso_639_1")) {
                        "es" -> 0
                        "en" -> 1
                        null, "" -> 2
                        else -> 3
                    }
                    if (rank < bestRank) {
                        bestRank = rank
                        best = path
                    }
                }
                val found = best?.let { "https://image.tmdb.org/t/p/w500$it" } ?: ""
                memory[ck] = found
                Repo.prefs.setTmdbLogo(ck, found.ifEmpty { NONE + System.currentTimeMillis() })
                found.ifEmpty { null }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
        }
    }
}
