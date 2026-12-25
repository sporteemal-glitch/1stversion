package kr.putt.mvp

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Test record for remote diagnosis: one JSON line per event (log.jsonl), the original 240 fps clip of
 * every putt (clips/) and diagnostic preview images (images/). Exported as one zip via the share sheet.
 */
object TestLog {
    private const val MAX_CLIPS = 30
    private fun root(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "testlog").apply { mkdirs() }
    private fun sub(ctx: Context, n: String) = File(root(ctx), n).apply { mkdirs() }

    @Synchronized
    fun event(ctx: Context, type: String, fill: JSONObject.() -> Unit = {}) {
        runCatching {
            val o = JSONObject()
            o.put("t", System.currentTimeMillis())
            o.put("clock", android.os.SystemClock.elapsedRealtime())
            o.put("type", type)
            o.fill()
            File(root(ctx), "log.jsonl").appendText(o.toString() + "\n")
        }
    }

    fun version(ctx: Context): String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"

    fun appInfo(ctx: Context): JSONObject = JSONObject().apply {
        put("app", version(ctx))
        put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
        put("android", Build.VERSION.RELEASE)
    }

    /** Copies a putt clip into the test record; returns its name there. */
    fun keepClip(ctx: Context, f: File, tag: String): String? = runCatching {
        val d = sub(ctx, "clips")
        val name = "${tag}_${f.nameWithoutExtension}.mp4"
        f.copyTo(File(d, name), overwrite = true)
        d.listFiles().orEmpty().sortedBy { it.lastModified() }.dropLast(MAX_CLIPS).forEach { it.delete() }
        name
    }.getOrNull()

    fun keepImage(ctx: Context, b: Bitmap, tag: String): String? = runCatching {
        val name = "${tag}_${System.currentTimeMillis()}.jpg"
        File(sub(ctx, "images"), name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        name
    }.getOrNull()

    /** Size of the record in bytes and number of clips. */
    fun summary(ctx: Context): Pair<Long, Int> {
        val files = root(ctx).walkTopDown().filter { it.isFile }.toList()
        return files.sumOf { it.length() } to files.count { it.parentFile?.name == "clips" }
    }

    /** Zips the record (clips stored uncompressed) into the cache and opens the share sheet. */
    fun export(ctx: Context) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(File(ctx.cacheDir, "export").apply { mkdirs(); listFiles()?.forEach { it.delete() } }, "putt_test_$stamp.zip")
        val base = root(ctx)
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            base.walkTopDown().filter { it.isFile }.forEach { f ->
                val e = ZipEntry(f.relativeTo(base).path)
                if (f.extension == "mp4" || f.extension == "jpg") {
                    // already compressed: store, which is much faster
                    val crc = CRC32(); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; crc.update(b, 0, n) } }
                    e.method = ZipEntry.STORED; e.size = f.length(); e.compressedSize = f.length(); e.crc = crc.value
                }
                z.putNextEntry(e); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        val uri = FileProvider.getUriForFile(ctx, "kr.putt.mvp.files", out)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "테스트 데이터 보내기 (Google Drive 선택)").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun clear(ctx: Context) { root(ctx).deleteRecursively() }
}
