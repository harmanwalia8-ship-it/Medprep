package app.qbankpractice

import android.content.Context
import android.util.Base64
import android.util.AtomicFile
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException

/**
 * Stores the source HTML of a successfully imported QBank. Parsed questions remain in IndexedDB;
 * preserving the original HTML allows a second device to run the *same parser* locally.
 * Files are app-private; no storage permission required.
 */
class HtmlVault(context: Context) {
    private val folder = File(context.filesDir, "html_vault").also { it.mkdirs() }
    private val index = File(folder, "manifest.json")
    private val durableIndex = AtomicFile(index)
    private val maxFile = 512L * 1024 * 1024
    private data class Transfer(
        val fp: String, val name: String, val expected: Long, val partial: File,
        val output: FileOutputStream, var written: Long = 0
    )
    private var transfer: Transfer? = null

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun sha(text: String) = sha(text.toByteArray(Charsets.UTF_8))
    private fun safeFp(fp: String) = Regex("^html:[a-f0-9]{8,80}$").matches(fp)
    private fun safeName(name: String) = name.replace(Regex("[\\r\\n\\t\\u0000-\\u001f]"), " ").take(180)
    private fun dest(fp: String) = File(folder, sha(fp) + ".html")
    private fun records(): JSONArray {
        val bytes = try { durableIndex.readFully() }
            catch (_: java.io.FileNotFoundException) {
                check(folder.listFiles()?.none { it.name.endsWith(".html") } != false) {
                    "HTML index missing while saved sources exist. Restore your index or reimport."
                }
                return JSONArray()
            }
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            check(json.optInt("version") == 1) { "Unsupported HTML library index" }
            json.getJSONArray("files")
        } catch (e: Exception) {
            throw IllegalStateException("HTML library index is damaged. Original HTML files were not deleted.", e)
        }
    }
    private fun writeRecords(rows: JSONArray) {
        val stream = durableIndex.startWrite()
        try {
            stream.write(JSONObject().put("version", 1).put("files", rows)
                .toString().toByteArray(Charsets.UTF_8))
            durableIndex.finishWrite(stream)
        } catch (e: Exception) {
            durableIndex.failWrite(stream)
            throw e
        }
    }
    private fun save(fp: String, name: String, size: Long, digest: String) {
        // One newly promoted source may create the first manifest;
        // a missing index with multiple source files must be investigated.
        val originalFiles = folder.listFiles()?.count { it.name.endsWith(".html") } ?: 0
        val firstWrite = !index.exists() &&
            !File(folder, "manifest.json.bak").exists() &&
            !File(folder, "manifest.json.new").exists() &&
            originalFiles == 1 && dest(fp).isFile
        val prev = if (firstWrite) JSONArray() else records()
        val rows = JSONArray()
        for (i in 0 until prev.length()) {
            val item = prev.optJSONObject(i) ?: continue
            if (item.optString("fp") != fp) rows.put(item)
        }
        rows.put(JSONObject().put("fp", fp).put("name", safeName(name))
            .put("size", size).put("sha256", digest))
        writeRecords(rows)
    }
    private fun hashFile(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val bytes = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                d.update(bytes, 0, n)
            }
        }
        return d.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun looksLikeHtml(file: File): Boolean = try {
        val bytes = file.inputStream().use { input ->
            val buf = ByteArray(8192)
            val n = input.read(buf)
            if (n <= 0) ByteArray(0) else buf.copyOf(n)
        }
        val header = String(bytes, Charsets.UTF_8).lowercase()
        "<html" in header || "<!doctype" in header || "<script" in header ||
            "questions" in header || "qbank" in header
    } catch (_: Exception) { false }

    @Synchronized fun has(fp: String, size: Long): Boolean {
        if (!safeFp(fp) || size <= 0) return false
        val file = dest(fp)
        if (!file.isFile || file.length() != size || !looksLikeHtml(file)) return false
        val saved = records()
        for (i in 0 until saved.length()) {
            val row = saved.optJSONObject(i) ?: continue
            if (row.optString("fp") == fp && row.optLong("size") == size &&
                Regex("^[a-f0-9]{64}$").matches(row.optString("sha256")) &&
                hashFile(file) == row.optString("sha256")) return true
        }
        return false
    }
    private fun promote(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @Synchronized fun begin(fp: String, name: String, size: Long): Boolean {
        if (!safeFp(fp) || size !in 1..maxFile || transfer != null) return false
        if (has(fp, size)) return true
        val partial = File(folder, sha(fp) + ".partial").also { it.delete() }
        transfer = Transfer(fp, name, size, partial, FileOutputStream(partial))
        return true
    }
    @Synchronized fun append(fp: String, base64: String): Boolean {
        val t = transfer ?: return false
        if (t.fp != fp || base64.length > 750000) return false
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            if (t.written + bytes.size > t.expected) return false
            t.output.write(bytes)
            t.written += bytes.size
            true
        } catch (_: Exception) { false }
    }
    @Synchronized fun finish(fp: String): Boolean {
        val t = transfer ?: return false
        if (t.fp != fp) return false
        transfer = null
        return try {
            t.output.fd.sync()
            t.output.close()
            check(t.written == t.expected && looksLikeHtml(t.partial))
            val checksum = hashFile(t.partial)
            val output = dest(fp)
            promote(t.partial, output)
            save(fp, t.name, t.expected, checksum)
            true
        } catch (_: Exception) { t.partial.delete(); false }
    }
    @Synchronized fun abort(fp: String) {
        val t = transfer ?: return
        if (t.fp != fp) return
        transfer = null
        try { t.output.close() } catch (_: Exception) {}
        t.partial.delete()
    }
    @Synchronized fun remove(fp: String): Boolean {
        if (!safeFp(fp)) return false
        val old = records()
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("fp") != fp) next.put(item)
        }
        writeRecords(next)
        return !dest(fp).exists() || dest(fp).delete()
    }
    @Synchronized fun list(): String =
        JSONObject().put("version", 1).put("files", records()).toString()

    @Synchronized fun cloudFile(fp: String, checksum: String): File? {
        if (!safeFp(fp) || !Regex("^[a-f0-9]{64}$").matches(checksum)) return null
        val file = dest(fp)
        val r = records()
        for (i in 0 until r.length()) {
            val obj = r.optJSONObject(i) ?: continue
            if (obj.optString("fp") == fp && obj.optString("sha256") == checksum &&
                file.isFile && file.length() == obj.optLong("size") &&
                hashFile(file) == checksum) return file
        }
        return null
    }
    @Synchronized fun cloudRestore(
        fp: String, name: String, size: Long, checksum: String, input: InputStream
    ): Boolean {
        if (!safeFp(fp) || size !in 1..maxFile ||
            !Regex("^[a-f0-9]{64}$").matches(checksum)) return false
        if (cloudFile(fp, checksum) != null) return true
        val partial = File(folder, sha(fp) + ".cloudpart").also { it.delete() }
        try {
            FileOutputStream(partial).use { out ->
                var total = 0L
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    check(total <= size)
                    out.write(buf, 0, n)
                }
                out.fd.sync()
            }
            check(partial.length() == size && looksLikeHtml(partial) &&
                hashFile(partial) == checksum) { "Damaged HTML QBank" }
            val output = dest(fp)
            promote(partial, output)
            save(fp, name, size, checksum)
            return true
        } finally { partial.delete() }
    }
    fun serve(filename: String): WebResourceResponse? {
        if (!Regex("^[a-f0-9]{64}\\.html$").matches(filename)) return null
        val file = File(folder, filename)
        if (!file.isFile) return null
        // Source is downloaded with fetch() and passed to QImport; never execute user HTML as a page.
        return WebResourceResponse("application/octet-stream", null, FileInputStream(file)).apply {
            responseHeaders = mapOf("Cache-Control" to "no-store",
                "Content-Disposition" to "attachment", "X-Content-Type-Options" to "nosniff")
        }
    }
    fun url(fp: String): String =
        if (safeFp(fp)) "https://appassets.androidplatform.net/htmlvault/" + sha(fp) + ".html" else ""
}
