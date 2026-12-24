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
)

object Store {
    private fun dir(ctx: Context) = File(ctx.filesDir, "results").apply { mkdirs() }
    fun videoDir(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "videos").apply { mkdirs() }

    fun save(ctx: Context, video: String, r: AnalysisResult, analysisSec: Double? = null): Session {
        val s = Session(System.currentTimeMillis().toString(), System.currentTimeMillis(), video, r.cameraHeightMm, r.scaleFromTape, r.putts, analysisSec)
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
        return Session(o.getString("id"), o.getLong("timeMs"), o.getString("video"), d(o, "cameraHeightMm"), d(o, "scaleFromTape"), putts, if (o.has("analysisSec")) d(o, "analysisSec") else null)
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

    /** Last tapped points (video pixels) for re-use when the phone has not moved. */
    fun lastTaps(ctx: Context): Map<Int, DoubleArray>? {
        val s = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("matTaps", null) ?: return null
        val n = s.split(",").mapNotNull { it.toDoubleOrNull() }
        return if (n.size == 8) (0..3).associateWith { doubleArrayOf(n[2 * it], n[2 * it + 1]) } else null
    }

    fun saveTaps(ctx: Context, p: Map<Int, DoubleArray>) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit()
            .putString("matTaps", (0..3).joinToString(",") { "${p.getValue(it)[0]},${p.getValue(it)[1]}" }).apply()
    }

    fun raw(ctx: Context): Map<String, String> {
        val sp = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        return (keys + "marker").associateWith { sp.getString(it, "") ?: "" } +
            matKeys.associate { (k, def) -> k to (sp.getString(k, null) ?: def) } + ("calMode" to (sp.getString("calMode", "mat") ?: "mat"))
    }

    fun save(ctx: Context, values: Map<String, String>) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().apply {
            values.forEach { (k, v) -> putString(k, v.trim()) }
        }.apply()
    }
}
