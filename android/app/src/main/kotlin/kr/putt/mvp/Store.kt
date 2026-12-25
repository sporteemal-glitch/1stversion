package kr.putt.mvp

import android.content.Context
import kr.putt.analysis.AnalysisConfig
import kr.putt.analysis.MatLayout
import kr.putt.analysis.AnalysisResult
import kr.putt.analysis.PuttResult
import kr.putt.analysis.TapeDistances
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saved measurement (one recording, one or more putts). */
data class Session(
    val id: String,
    val timeMs: Long,
    val video: String,
    val cameraHeightMm: Double?,
    val scaleFromTape: Double?,
    val putts: List<PuttResult>,
    val analysisSec: Double? = null,
    /** Roll deceleration used for the distance prediction: median of the recent putts on this setup. */
    val rollDecelRef: Double? = null,
    val rollDecelRefN: Int = 0,
    /** Practice run (calibration time); null for imported videos and older records. */
    val runId: Long? = null,
)

object Store {
    private fun dir(ctx: Context) = File(ctx.filesDir, "results").apply { mkdirs() }
    fun videoDir(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "videos").apply { mkdirs() }

    fun save(ctx: Context, video: String, r: AnalysisResult, analysisSec: Double? = null, decelRef: Double? = null, decelN: Int = 0, runId: Long? = null): Session {
        val s = Session(System.currentTimeMillis().toString(), System.currentTimeMillis(), video, r.cameraHeightMm, r.scaleFromTape, r.putts, analysisSec, decelRef, decelN, runId)
        File(dir(ctx), "${s.id}.json").writeText(toJson(s).toString())
        return s
    }

    fun list(ctx: Context): List<Session> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { fromJson(JSONObject(it.readText())) }.getOrNull() }
            .sortedByDescending { it.timeMs }

    fun load(ctx: Context, id: String): Session? =
        File(dir(ctx), "$id.json").takeIf { it.exists() }?.let { fromJson(JSONObject(it.readText())) }

    private fun d(o: JSONObject, k: String): Double? = if (o.isNull(k)) null else o.getDouble(k)

    private fun toJson(s: Session) = JSONObject().apply {
        put("id", s.id); put("timeMs", s.timeMs); put("video", s.video)
        put("cameraHeightMm", s.cameraHeightMm ?: JSONObject.NULL); put("scaleFromTape", s.scaleFromTape ?: JSONObject.NULL)
        put("analysisSec", s.analysisSec ?: JSONObject.NULL)
        put("rollDecelRef", s.rollDecelRef ?: JSONObject.NULL); put("rollDecelRefN", s.rollDecelRefN)
        put("runId", s.runId ?: JSONObject.NULL)
        put("putts", JSONArray().apply {
            s.putts.forEach { p ->
                put(JSONObject().apply {
                    put("impactTimeSec", p.impactTimeSec); put("startDirectionDeg", p.startDirectionDeg)
                    put("launchSpeedMps", p.launchSpeedMps); put("launchDecelMps2", p.launchDecelMps2)
                    put("skidDistanceMm", p.skidDistanceMm ?: JSONObject.NULL); put("speedAtSkidEndMps", p.speedAtSkidEndMps ?: JSONObject.NULL)
                    put("skidDecelMps2", p.skidDecelMps2 ?: JSONObject.NULL); put("rollDecelMps2", p.rollDecelMps2 ?: JSONObject.NULL)
                    put("trackedDistanceMm", p.trackedDistanceMm); put("stoppedInView", p.stoppedInView)
                    put("totalDistanceMm", p.totalDistanceMm ?: JSONObject.NULL); put("fitRmsMm", p.fitRmsMm); put("ballPx", p.ballPx)
                    put("track", JSONArray().apply { p.track.forEach { put(JSONArray(listOf(it.tSec, it.xMm, it.yMm, it.dMm))) } })
                    put("profile", JSONArray().apply { p.speedProfile.forEach { put(JSONArray(listOf(it[0], it[1]))) } })
                })
            }
        })
    }

    private fun fromJson(o: JSONObject): Session {
        val ps = o.getJSONArray("putts")
        val putts = (0 until ps.length()).map { i ->
            val p = ps.getJSONObject(i)
            val tr = p.getJSONArray("track")
            PuttResult(
                p.getDouble("impactTimeSec"), p.getDouble("startDirectionDeg"), p.getDouble("launchSpeedMps"),
                p.getDouble("launchDecelMps2"), d(p, "skidDistanceMm"), d(p, "speedAtSkidEndMps"), d(p, "skidDecelMps2"),
                d(p, "rollDecelMps2"), p.getDouble("trackedDistanceMm"), p.getBoolean("stoppedInView"), d(p, "totalDistanceMm"),
                p.getDouble("fitRmsMm"), p.getDouble("ballPx"),
                (0 until tr.length()).map { j ->
                    val a = tr.getJSONArray(j)
                    kr.putt.analysis.TrackPoint(a.getDouble(0), a.getDouble(1), a.getDouble(2), a.getDouble(3), 0.0, 0.0)
                },
                p.optJSONArray("profile")?.let { pr -> (0 until pr.length()).map { j -> val a = pr.getJSONArray(j); doubleArrayOf(a.getDouble(0), a.getDouble(1)) } }.orEmpty(),
            )
        }
        val ref = if (o.has("rollDecelRef")) d(o, "rollDecelRef") else null
        // 0.4.4 saved the median-based total with a unit error: recompute it from the stored deceleration
        val fixed = if (ref == null) putts else putts.map { p -> p.copy(totalDistanceMm = kr.putt.analysis.Metrics.totalWith(p, ref) ?: p.totalDistanceMm) }
        return Session(o.getString("id"), o.getLong("timeMs"), o.getString("video"), d(o, "cameraHeightMm"), d(o, "scaleFromTape"), fixed, if (o.has("analysisSec")) d(o, "analysisSec") else null,
            ref, o.optInt("rollDecelRefN", 0), if (o.has("runId") && !o.isNull("runId")) o.getLong("runId") else null)
    }
}

/** One practice run: the putts between a calibration and the next. */
class Run(val key: Long, val startMs: Long, val sessions: List<Session>) {
    companion object {
        /** Newest first. Records without a run id are grouped by gaps of more than 20 minutes. */
        fun group(all: List<Session>): List<Run> {
            val byRun = all.filter { it.runId != null }.groupBy { it.runId!! }
            val loose = all.filter { it.runId == null }.sortedBy { it.timeMs }
            val runs = byRun.map { (k, v) -> Run(k, v.minOf { it.timeMs }, v.sortedByDescending { it.timeMs }) }.toMutableList()
            var cur = ArrayList<Session>()
            fun flush() { if (cur.isNotEmpty()) { runs.add(Run(cur.first().timeMs, cur.first().timeMs, cur.sortedByDescending { it.timeMs })); cur = ArrayList() } }
            for (s in loose) { if (cur.isNotEmpty() && s.timeMs - cur.last().timeMs > 20 * 60_000) flush(); cur.add(s) }
            flush()
            return runs.sortedByDescending { it.startMs }
        }
    }
}

/** Roll decelerations of the recent putts on the current setup (cleared when the mat is calibrated again). */
object DecelHistory {
    private const val P = "decel"
    fun clear(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().clear().apply()
    private fun list(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("v", "")!!.split(",").mapNotNull { it.toDoubleOrNull() }
    fun add(ctx: Context, a: Double) {
        val v = (list(ctx) + a).takeLast(5)
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("v", v.joinToString(",")).apply()
    }
    /** Median of the last up to 5 values, once there are 3. */
    fun median(ctx: Context): Pair<Double, Int>? {
        val v = list(ctx).sorted()
        if (v.size < 3) return null
        val m = if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2
        return m to v.size
    }
}

/** User settings (marker size, tape measurements, focal length factor). */
object Settings {
    private const val P = "settings"
    private val keys = listOf("d01", "d12", "d23", "d30", "d02")

    fun load(ctx: Context): AnalysisConfig {
        val sp = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        fun g(k: String): Double? = sp.getString(k, null)?.toDoubleOrNull()
        val tape = keys.map { g(it)?.times(10) } // stored in cm
        return AnalysisConfig(
            markerSizeMm = g("marker") ?: 100.0,
            focalPx = null,
            tape = TapeDistances(tape[0], tape[1], tape[2], tape[3], tape[4]),
        )
    }

    /** Reference mode: true = printed mat points (tap), false = ArUco markers. */
    fun matMode(ctx: Context): Boolean = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("calMode", "mat") == "mat"

    private val matKeys = listOf("ma" to "35", "mb" to "35", "mc" to "45", "md" to "45", "me" to "57")

    /** Mat point distances (stored in cm): a 0–3, b 1–2, c 0–1, d 3–2, e 0–2. */
    fun matLayout(ctx: Context): MatLayout {
        val sp = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        val v = matKeys.map { (k, def) -> (sp.getString(k, null)?.takeIf { it.isNotBlank() } ?: def).toDoubleOrNull()?.times(10) }
        return MatLayout(v[0] ?: 350.0, v[1] ?: 350.0, v[2] ?: 450.0, v[3] ?: 450.0, v[4])
    }

    /** Target direction in video pixels (rear -> front of the mat rectangle), last confirmed. */
    fun dirHint(ctx: Context): DoubleArray? {
        val n = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("matDir", null)?.split(",")?.mapNotNull { it.toDoubleOrNull() }
        return if (n != null && n.size == 2) n.toDoubleArray() else null
    }

    /** Hole (target) distance from the ball start, mm (stored in m). */
    fun holeMm(ctx: Context): Double =
        (ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("hole", null)?.toDoubleOrNull() ?: 1.8) * 1000

    /** Measured stopping distance the user entered for a session, mm. */
    fun actualMm(ctx: Context, id: String): Double? =
        ctx.getSharedPreferences("actual", Context.MODE_PRIVATE).getString(id, null)?.toDoubleOrNull()

    fun setActualMm(ctx: Context, id: String, mm: Double?) {
        ctx.getSharedPreferences("actual", Context.MODE_PRIVATE).edit().apply { if (mm == null) remove(id) else putString(id, mm.toString()) }.apply()
    }

    fun voiceOn(ctx: Context): Boolean = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("voice", "on") != "off"

    fun saveDirHint(ctx: Context, d: DoubleArray) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("matDir", "${d[0]},${d[1]}").apply()
    }

    fun raw(ctx: Context): Map<String, String> {
        val sp = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        return (keys + "marker").associateWith { sp.getString(it, "") ?: "" } +
            matKeys.associate { (k, def) -> k to (sp.getString(k, null) ?: def) } + ("calMode" to (sp.getString("calMode", "mat") ?: "mat")) + ("hole" to (sp.getString("hole", null) ?: "1.8")) + ("voice" to (sp.getString("voice", null) ?: "on"))
    }

    fun save(ctx: Context, values: Map<String, String>) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().apply {
            values.forEach { (k, v) -> putString(k, v.trim()) }
        }.apply()
    }
}
