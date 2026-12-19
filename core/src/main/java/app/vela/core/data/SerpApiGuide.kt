package app.vela.core.data

import app.vela.core.VelaConfig
import app.vela.core.model.LatLng
import app.vela.core.model.Route
import app.vela.core.model.distanceTo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * A motorbike route that follows Google's, for a person who pasted a SerpApi key
 * ([RoutingPrefs.serpApiKey]).
 *
 * SerpApi's `google_maps_directions` engine answers with Google's two-wheeler route as a list of
 * steps, each with the point it happens at, but with no line. The open router (Valhalla,
 * motorcycle costing) is then driven through those points ([pickVias]) so it takes Google's
 * streets and names the turns itself, the way `OSRM_VIA_SNAP` does for a Google polyline. The
 * answer is kept only when its length agrees with Google's ([accept]); a line that wandered off
 * to a side street at a junction is dropped and the plain open route stands.
 *
 * One request per planning fetch, kept for [CACHE_MS] by start and end so reopening the chooser
 * does not spend another search. A reroute never comes here: it is the open router's job, from
 * where the rider is.
 */
object SerpApiGuide {
    private const val SEARCH = "https://serpapi.com/search.json"
    private const val ACCOUNT = "https://serpapi.com/account.json"

    /** How long an answer is reused for the same start and end (rounded to about 11 m). */
    private const val CACHE_MS = 10 * 60_000L
    private const val CACHE_MAX = 8

    /** Points the open router is driven through. The public Valhalla server limits locations. */
    internal const val MAX_VIAS = 15
    internal const val MAX_VIAS_RETRY = 6

    /** A step closer than this to the one before (or to an end) adds nothing to the line. */
    internal const val MIN_GAP_M = 40.0

    /** The open router's length must be within these shares of Google's, plus [LENGTH_SLACK_M]. */
    internal const val LENGTH_LOW = 0.85
    internal const val LENGTH_HIGH = 1.15
    internal const val LENGTH_SLACK_M = 300.0

    /** What the last request came to, for Settings. Never holds the key. */
    enum class Outcome { OK, KEY, QUOTA, NO_ROUTE, OFF_GOOGLE, NET }

    @Volatile var last: Outcome? = null

    /** One route of Google's: its `via`, length, time (with traffic) and the point of each step. */
    class Plan(val via: String?, val distanceM: Double, val durationS: Double, val stops: List<LatLng>)

    /** The account check's answer: searches left this month when SerpApi says, else why not. */
    class Check(val ok: Boolean, val left: Int?, val perMonth: Int?, val problem: Outcome?)

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = HashMap<String, Pair<Long, List<Plan>>>()

    private fun coords(p: LatLng) = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lng)
    private fun cacheKey(a: LatLng, b: LatLng) = String.format(Locale.US, "%.4f,%.4f>%.4f,%.4f", a.lat, a.lng, b.lat, b.lng)

    private fun cached(key: String, now: Long): List<Plan>? = synchronized(cache) {
        cache[key]?.takeIf { now - it.first < CACHE_MS }?.second
    }

    private fun remember(key: String, now: Long, plans: List<Plan>) {
        synchronized(cache) {
            cache.entries.removeAll { now - it.value.first >= CACHE_MS }
            if (cache.size >= CACHE_MAX) {
                val oldest = cache.entries.minByOrNull { it.value.first }
                if (oldest != null) cache.remove(oldest.key)
            }
            cache[key] = now to plans
        }
    }

    /** Google's two-wheeler routes for the trip, best first. Null on any failure ([last] says why). */
    fun plans(http: OkHttpClient, key: String, origin: LatLng, dest: LatLng, timeoutMs: Long = 15_000): List<Plan>? {
        val now = System.currentTimeMillis()
        val ck = cacheKey(origin, dest)
        cached(ck, now)?.let { last = Outcome.OK; return it }
        val url = SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("engine", "google_maps_directions")
            .addQueryParameter("travel_mode", "9") // two-wheeler
            .addQueryParameter("start_coords", coords(origin))
            .addQueryParameter("end_coords", coords(dest))
            .addQueryParameter("hl", "en")
            .addQueryParameter("gl", "vn")
            .addQueryParameter("distance_unit", "0")
            .addQueryParameter("api_key", key)
            .build()
        val client = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val req = Request.Builder().url(url).header("User-Agent", VelaConfig.VELA_UA).build()
        return try {
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val outcome = outcomeOf(resp.code, text)
                if (outcome != Outcome.OK) {
                    last = outcome
                    null
                } else {
                    val plans = parse(text)
                    if (plans.isEmpty()) {
                        last = Outcome.NO_ROUTE
                        null
                    } else {
                        remember(ck, now, plans)
                        last = Outcome.OK
                        plans
                    }
                }
            }
        } catch (e: Exception) {
            last = Outcome.NET
            null
        }
    }

    /** How a SerpApi reply reads: its HTTP code and the `error` field when it has one. */
    internal fun outcomeOf(code: Int, text: String): Outcome {
        val err = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.contentOrNull }
            .getOrNull().orEmpty().lowercase(Locale.ROOT)
        return when {
            code == 401 || code == 403 || "api key" in err -> Outcome.KEY
            code == 429 || "run out" in err -> Outcome.QUOTA
            code in 200..299 && err.isBlank() -> Outcome.OK
            err.isNotBlank() -> Outcome.NO_ROUTE
            else -> Outcome.NET
        }
    }

    /** The routes in a reply: every non-transit, non-flight one that has at least one step point. */
    internal fun parse(text: String): List<Plan> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptyList()
        val dirs = root["directions"] as? JsonArray ?: return emptyList()
        return dirs.mapNotNull { el ->
            runCatching {
                val d = el as? JsonObject ?: return@runCatching null
                val mode = d["travel_mode"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.ROOT)
                if (mode.contains("transit") || mode.contains("flight")) return@runCatching null
                val dist = d["distance"]?.jsonPrimitive?.doubleOrNull ?: return@runCatching null
                val dur = d["duration"]?.jsonPrimitive?.doubleOrNull ?: return@runCatching null
                val stops = ArrayList<LatLng>()
                (d["trips"] as? JsonArray)?.forEach { trip ->
                    ((trip as? JsonObject)?.get("details") as? JsonArray)?.forEach { step ->
                        val g = (step as? JsonObject)?.get("gps_coordinates") as? JsonObject
                        val la = g?.get("latitude")?.jsonPrimitive?.doubleOrNull
                        val ln = g?.get("longitude")?.jsonPrimitive?.doubleOrNull
                        if (la != null && ln != null) stops.add(LatLng(la, ln))
                    }
                }
                if (stops.isEmpty()) return@runCatching null
                Plan(d["via"]?.jsonPrimitive?.contentOrNull, dist, dur, stops)
            }.getOrNull()
        }
    }

    /**
     * The points to drive the router through: Google's step points in order, without those within
     * [MIN_GAP_M] of the one before or of an end, spread evenly down to [max] when there are more.
     */
    internal fun pickVias(stops: List<LatLng>, origin: LatLng, dest: LatLng, max: Int): List<LatLng> {
        if (max <= 0) return emptyList()
        val kept = ArrayList<LatLng>()
        var prev = origin
        for (p in stops) {
            if (p.distanceTo(prev) < MIN_GAP_M) continue
            kept.add(p)
            prev = p
        }
        while (kept.isNotEmpty() && kept[kept.size - 1].distanceTo(dest) < MIN_GAP_M) kept.removeAt(kept.size - 1)
        if (kept.size <= max) return kept
        if (max == 1) return listOf(kept[kept.size / 2])
        return List(max) { i -> kept[(i.toLong() * (kept.size - 1) / (max - 1)).toInt()] }
    }

    /**
     * Google's route for the trip as the open router drives it: through [pickVias], its steps
     * the router's, its time Google's. Null when there is no key answer, the router fails, or the
     * length disagrees ([accept]). [tries] is the router's own retry count.
     */
    fun route(http: OkHttpClient, key: String, origin: LatLng, dest: LatLng, tries: Int): Route? {
        val plan = plans(http, key, origin, dest)?.firstOrNull() ?: return null
        var asked = -1
        for (max in intArrayOf(MAX_VIAS, MAX_VIAS_RETRY)) {
            val vias = pickVias(plan.stops, origin, dest, max)
            if (vias.size == asked) continue // the same request again
            asked = vias.size
            val r = ValhallaRouter.route(
                http, listOf(origin) + vias + dest, alternates = false,
                tries = if (max == MAX_VIAS) tries else 1, motorcycle = true,
            ).firstOrNull()
            if (r != null) return accept(r, plan, vias.size)
        }
        last = Outcome.NET
        return null
    }

    /** [r] with Google's time and name when its length is Google's within the share allowed. */
    internal fun accept(r: Route, plan: Plan, vias: Int): Route? {
        val lo = plan.distanceM * LENGTH_LOW - LENGTH_SLACK_M
        val hi = plan.distanceM * LENGTH_HIGH + LENGTH_SLACK_M
        if (r.distanceMeters < lo || r.distanceMeters > hi) {
            last = Outcome.OFF_GOOGLE
            return null
        }
        last = Outcome.OK
        val scale = if (r.durationSeconds > 0.0) plan.durationS / r.durationSeconds else 1.0
        return r.copy(
            durationInTrafficSeconds = plan.durationS,
            legs = r.legs.map { it.copy(durationInTrafficSeconds = it.durationSeconds * scale) },
            summary = plan.via?.takeIf { it.isNotBlank() }?.let { "Google · $it" } ?: r.summary,
            made = "serp=1;vias=$vias",
        )
    }

    /** Whether [a] and [b] are the same road line, near enough to list only one of them. */
    fun sameLine(a: Route, b: Route): Boolean {
        if (a.polyline.isEmpty() || b.polyline.isEmpty()) return false
        if (abs(a.distanceMeters - b.distanceMeters) > 0.015 * a.distanceMeters) return false
        return a.polyline[a.polyline.size / 2].distanceTo(b.polyline[b.polyline.size / 2]) < 80.0
    }

    /**
     * Whether [key] is accepted, and the searches left this month. SerpApi's account call is free
     * and does not count against the plan. Blocking: call it off the main thread.
     */
    fun verify(key: String): Check {
        val url = ACCOUNT.toHttpUrl().newBuilder().addQueryParameter("api_key", key).build()
        val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
        val req = Request.Builder().url(url).header("User-Agent", VelaConfig.VELA_UA).build()
        return try {
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val outcome = outcomeOf(resp.code, text)
                if (outcome != Outcome.OK) {
                    Check(false, null, null, outcome)
                } else {
                    val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    Check(
                        true,
                        o?.get("total_searches_left")?.jsonPrimitive?.doubleOrNull?.toInt(),
                        o?.get("searches_per_month")?.jsonPrimitive?.doubleOrNull?.toInt(),
                        null,
                    )
                }
            }
        } catch (e: Exception) {
            Check(false, null, null, Outcome.NET)
        }
    }
}
