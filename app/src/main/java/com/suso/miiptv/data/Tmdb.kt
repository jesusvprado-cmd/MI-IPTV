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

    /** Ya se sabe que no tiene logo (buscado hace menos de una semana): no hay que esperarlo. */
    fun knownNoLogo(id: String?, tv: Boolean): Boolean {
        val tid = tmdbIdOf(id) ?: return false
        val ck = (if (tv) "tv/" else "movie/") + tid
        return (memory[ck] ?: stored(ck)) == ""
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

    // ── Edad recomendada ─────────────────────────────────────────────────────────────────────────────────────────

    private val ages = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Lo guardado: «+16»/«TP», "" si no tiene (hace menos de una semana) o null si hay que buscarla. */
    private fun storedAge(ck: String): String? {
        val v = Repo.prefs.tmdbAge(ck) ?: return null
        if (!v.startsWith(NONE)) return v
        val at = v.removePrefix(NONE).toLongOrNull() ?: return null
        return if (System.currentTimeMillis() - at < RETRY_MS) "" else null
    }

    /** La edad si ya se buscó antes (sin pedir nada). */
    fun cachedAge(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        if (Repo.prefs.tmdbKey.isBlank()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        return (ages[ck] ?: storedAge(ck))?.ifEmpty { null }
    }

    /**
     * Calificación por edades española: «+7», «+12», «+16», «+18» o «TP» (todos los públicos). Solo la de España: las
     * de otros países (PG-13…) no se corresponden con las nuestras, así que si no hay española no se enseña nada.
     */
    suspend fun age(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        val key = Repo.prefs.tmdbKey.trim()
        if (key.isEmpty()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        (ages[ck] ?: storedAge(ck))?.let { ages[ck] = it; return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            try {
                val bearer = key.startsWith("eyJ")
                val path = if (tv) "content_ratings" else "release_dates"
                val url = "https://api.themoviedb.org/3/$ck/$path" + if (bearer) "" else "?api_key=$key"
                val req = Request.Builder().url(url).apply { if (bearer) header("Authorization", "Bearer $key") }.build()
                val body = Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null
                    r.body?.string() ?: ""
                }
                val results = JSONObject(body).optJSONArray("results")
                var raw: String? = null
                if (results != null) for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    if (o.optString("iso_3166_1") != "ES") continue
                    if (tv) {
                        raw = o.optString("rating").takeIf { it.isNotBlank() }
                    } else {
                        // Mejor la del estreno en cines (tipo 3); si no, la primera que tenga calificación.
                        val dates = o.optJSONArray("release_dates") ?: continue
                        var any: String? = null
                        for (j in 0 until dates.length()) {
                            val dd = dates.optJSONObject(j) ?: continue
                            val c = dd.optString("certification").trim()
                            if (c.isEmpty()) continue
                            if (dd.optInt("type") == 3) { raw = c; break }
                            if (any == null) any = c
                        }
                        if (raw == null) raw = any
                    }
                }
                val found = spanishAge(raw) ?: ""
                ages[ck] = found
                Repo.prefs.setTmdbAge(ck, found.ifEmpty { NONE + System.currentTimeMillis() })
                found.ifEmpty { null }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
        }
    }

    /** «16» → «+16»; «TP», «A», «Ai» → «TP»; «X» → «+18»; lo demás, nada. */
    private fun spanishAge(raw: String?): String? {
        val r = raw?.trim()?.uppercase()?.removePrefix("+")?.removeSuffix("+") ?: return null
        r.toIntOrNull()?.let { return if (it in 1..21) "+$it" else null }
        return when (r) {
            "TP", "A", "AI", "APTA" -> "TP"
            "X" -> "+18"
            else -> null
        }
    }

    // ── Imagen de fondo ──────────────────────────────────────────────────────────────────────────────────────────

    private val backs = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun storedBack(ck: String): String? {
        val v = Repo.prefs.tmdbBack(ck) ?: return null
        if (v.startsWith("http")) return v
        val at = v.removePrefix(NONE).toLongOrNull() ?: return null
        return if (System.currentTimeMillis() - at < RETRY_MS) "" else null
    }

    /** Merece la pena esperar al fondo de TMDB: hay clave e id, y no se sabe ya que no lo tiene. */
    fun mayHaveBackdrop(id: String?, tv: Boolean): Boolean {
        val tid = tmdbIdOf(id) ?: return false
        if (Repo.prefs.tmdbKey.isBlank()) return false
        val ck = (if (tv) "tv/" else "movie/") + tid
        return (backs[ck] ?: storedBack(ck)) != ""
    }

    /** El fondo si ya se buscó antes (sin pedir nada). */
    fun cachedBackdrop(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        if (Repo.prefs.tmdbKey.isBlank()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        return (backs[ck] ?: storedBack(ck))?.ifEmpty { null }
    }

    /**
     * Imagen de fondo horizontal para los títulos que el proveedor manda sin ella (p. ej. muchos «Últimos añadidos»):
     * sin ella se usaba la carátula vertical ampliada a toda la pantalla. Mejor sin texto; si no, en español o inglés.
     */
    suspend fun backdrop(id: String?, tv: Boolean): String? {
        val tid = tmdbIdOf(id) ?: return null
        val key = Repo.prefs.tmdbKey.trim()
        if (key.isEmpty()) return null
        val ck = (if (tv) "tv/" else "movie/") + tid
        (backs[ck] ?: storedBack(ck))?.let { backs[ck] = it; return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            try {
                val bearer = key.startsWith("eyJ")
                val url = "https://api.themoviedb.org/3/$ck/images" + if (bearer) "" else "?api_key=$key"
                val req = Request.Builder().url(url).apply { if (bearer) header("Authorization", "Bearer $key") }.build()
                val body = Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null
                    r.body?.string() ?: ""
                }
                val list = JSONObject(body).optJSONArray("backdrops")
                var best: String? = null
                var bestRank = Int.MAX_VALUE
                if (list != null) for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val path = o.optString("file_path").takeIf { it.isNotBlank() } ?: continue
                    val rank = when (if (o.isNull("iso_639_1")) null else o.optString("iso_639_1")) {
                        null, "", "xx" -> 0
                        "es" -> 1
                        "en" -> 2
                        else -> 3
                    }
                    if (rank < bestRank) { bestRank = rank; best = path }
                }
                val found = best?.let { "https://image.tmdb.org/t/p/w1280$it" } ?: ""
                backs[ck] = found
                Repo.prefs.setTmdbBack(ck, found.ifEmpty { NONE + System.currentTimeMillis() })
                found.ifEmpty { null }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
        }
    }

    // ── Buscar por el nombre ─────────────────────────────────────────────────────────────────────────────────────

    private val found = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun findKey(query: String, year: String?, tv: Boolean) =
        (if (tv) "tv/" else "movie/") + query.lowercase().trim() + "|" + (year ?: "")

    private fun storedFound(k: String): String? {
        val v = Repo.prefs.tmdbFound(k) ?: return null
        if (!v.startsWith(NONE)) return v
        val at = v.removePrefix(NONE).toLongOrNull() ?: return null
        return if (System.currentTimeMillis() - at < RETRY_MS) "" else null
    }

    /** El número ya encontrado antes por el nombre (sin pedir nada). */
    fun cachedFind(query: String, year: String?, tv: Boolean): String? {
        if (query.isBlank() || Repo.prefs.tmdbKey.isBlank()) return null
        val k = findKey(query, year, tv)
        return (found[k] ?: storedFound(k))?.ifEmpty { null }
    }

    /**
     * Número de TMDB buscando por el nombre (y el año, si se sabe), para los títulos que el proveedor manda sin él
     * (muchas series): sin número no había logo, edad ni fondo. Se queda con el primer resultado.
     */
    suspend fun findId(query: String, year: String?, tv: Boolean): String? {
        if (query.isBlank()) return null
        val key = Repo.prefs.tmdbKey.trim()
        if (key.isEmpty()) return null
        val k = findKey(query, year, tv)
        (found[k] ?: storedFound(k))?.let { found[k] = it; return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            try {
                val bearer = key.startsWith("eyJ")
                fun search(withYear: Boolean): String? {
                    val q = java.net.URLEncoder.encode(query, "UTF-8")
                    val y = if (withYear && year != null) (if (tv) "&first_air_date_year=$year" else "&year=$year") else ""
                    val url = "https://api.themoviedb.org/3/search/" + (if (tv) "tv" else "movie") +
                        "?query=$q&language=es-ES&include_adult=false$y" + if (bearer) "" else "&api_key=$key"
                    val req = Request.Builder().url(url).apply { if (bearer) header("Authorization", "Bearer $key") }.build()
                    val body = Http.client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw java.io.IOException("TMDB ${r.code}")
                        r.body?.string() ?: ""
                    }
                    val first = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
                    return first.optLong("id").takeIf { it > 0 }?.toString()
                }
                val id = search(true) ?: if (year != null) search(false) else null
                val v = id ?: ""
                found[k] = v
                Repo.prefs.setTmdbFound(k, v.ifEmpty { NONE + System.currentTimeMillis() })
                id
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
        }
    }
}
