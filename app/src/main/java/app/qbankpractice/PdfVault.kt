package app.qbankpractice

import android.content.Context
import android.util.AtomicFile
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Native, offline PDF mirror. The original IndexedDB QBank parser remains unchanged. */
class PdfVault(context: Context) {
    private val root = File(context.filesDir, "pdf_vault").also { it.mkdirs() }
    private val manifest = File(root, "manifest.json")
    private val durableIndex = AtomicFile(manifest)
    private data class Transfer(val fp: String, val name: String, val size: Long, val temp: File,
                                val output: FileOutputStream, var written: Long = 0)
    private var transfer: Transfer? = null
    private val maxPdf = 1500L * 1024 * 1024
    private val maxArchive = 4L * 1024 * 1024 * 1024
    private val maxFiles = 300
    private val maxProgressBytes = 8 * 1024 * 1024
    private val pendingProgress = File(root, "restored-progress.json")

    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun hashText(text: String) = hash(text.toByteArray(Charsets.UTF_8))
    private fun target(fp: String) = File(root, "${hashText(fp)}.pdf")
    // Fail closed on damaged index data. The original source files stay untouched
    // so a backup or reimport can repair the library without silent data loss.
    private fun entries(): JSONObject {
        val bytes = try { durableIndex.readFully() }
            catch (_: java.io.FileNotFoundException) {
                check(root.listFiles()?.none { it.name.endsWith(".pdf") } != false) {
                    "PDF index missing while saved source files exist. Restore your index or reimport."
                }
                return JSONObject().put("version", 1).put("files", JSONArray())
            }
        return try {
            JSONObject(String(bytes, Charsets.UTF_8)).also {
                check(it.optInt("version") == 1 && it.optJSONArray("files") != null) {
                    "Invalid PDF library index"
                }
            }
        } catch (e: Exception) {
            throw IllegalStateException("PDF library index is damaged. Saved PDFs were not deleted.", e)
        }
    }
    private fun rows(): JSONArray = entries().getJSONArray("files")
    private fun safeFp(fp: String) = fp.isNotBlank() && fp.length <= 512 && !fp.contains('\u0000')
    private fun safeName(name: String) = name.replace(Regex("[\\r\\n\\t\\u0000-\\u001f]"), " ").take(220)
    private fun store(rows: JSONArray) {
        // AtomicFile keeps the prior complete manifest until the replacement has
        // been safely written, and recovers it if the process dies mid-write.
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
    private fun putRecord(fp: String, name: String, size: Long, checksum: String) {
        // First source is promoted before the initial index exists.
        // Only this exact single-file bootstrap can use a new empty manifest.
        val originalFiles = root.listFiles()?.count { it.name.endsWith(".pdf") } ?: 0
        val firstWrite = !manifest.exists() &&
            !File(root, "manifest.json.bak").exists() &&
            !File(root, "manifest.json.new").exists() &&
            originalFiles == 1 && target(fp).isFile
        val previous = if (firstWrite) JSONArray() else rows()
        val next = JSONArray()
        for (i in 0 until previous.length()) {
            val obj = previous.optJSONObject(i) ?: continue
            if (obj.optString("fp") != fp) next.put(obj)
        }
        next.put(JSONObject().put("fp", fp).put("name", safeName(name))
            .put("size", size).put("sha256", checksum))
        store(next)
    }
    /**
     * Check the recorded digest, not merely the length: a same-size corrupted PDF
     * must never be reported as safely mirrored.
     */
    @Synchronized fun has(fp: String, size: Long): Boolean {
        if (!safeFp(fp) || size <= 0) return false
        val file = target(fp)
        if (!file.isFile || file.length() != size || !isPdf(file)) return false
        val items = rows()
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            val sha = row.optString("sha256")
            if (row.optString("fp") == fp && row.optLong("size") == size &&
                Regex("^[0-9a-f]{64}$").matches(sha) && fileHash(file) == sha) return true
        }
        return false
    }

    /** Replace a completely verified staged file atomically, if supported. */
    private fun promote(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
    @Synchronized fun begin(fp: String, name: String, size: Long): Boolean {
        if (!safeFp(fp) || size <= 0 || size > maxPdf || transfer != null) return false
        if (has(fp, size)) return true
        val t = File(root, "${hashText(fp)}.partial")
        if (t.exists()) t.delete()
        transfer = Transfer(fp, name, size, t, FileOutputStream(t))
        return true
    }
    @Synchronized fun append(fp: String, base64: String): Boolean {
        val t = transfer ?: return false
        if (t.fp != fp || base64.length > 750_000) return false
        return try {
            val bytes = android.util.Base64.decode(base64, android.util.Base64.NO_WRAP)
            if (t.written + bytes.size > t.size) return false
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
            check(t.written == t.size) { "Incomplete PDF" }
            check(isPdf(t.temp)) { "Not a PDF" }
            val checksum = fileHash(t.temp)
            val dest = target(fp)
            promote(t.temp, dest)
            putRecord(fp, t.name, t.size, checksum)
            true
        } catch (_: Exception) { t.temp.delete(); false }
    }
    @Synchronized fun abort(fp: String) {
        val t = transfer ?: return
        if (t.fp != fp) return
        transfer = null
        try { t.output.close() } catch (_: Exception) {}
        t.temp.delete()
    }
    @Synchronized fun remove(fp: String): Boolean {
        if (!safeFp(fp)) return false
        val previous = rows()
        val next = JSONArray()
        for (i in 0 until previous.length()) {
            val obj = previous.optJSONObject(i) ?: continue
            if (obj.optString("fp") != fp) next.put(obj)
        }
        store(next)
        return !target(fp).exists() || target(fp).delete()
    }
    @Synchronized fun list() = JSONObject().put("version", 1).put("files", rows()).toString()
    fun serve(filename: String): WebResourceResponse? {
        if (!Regex("^[0-9a-f]{64}\\.pdf$").matches(filename)) return null
        val file = File(root, filename)
        if (!file.isFile) return null
        return WebResourceResponse("application/pdf", null, FileInputStream(file)).apply {
            responseHeaders = mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff")
        }
    }
    private fun isPdf(file: File): Boolean = try {
        FileInputStream(file).use { s ->
            val b = ByteArray(5)
            s.read(b) == 5 && String(b, Charsets.US_ASCII) == "%PDF-"
        }
    } catch (_: Exception) { false }
    private fun fileHash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val b = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(b)
                if (n < 0) break
                digest.update(b, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    /** SAF destinations can include Google Drive; stream rather than buffer PDFs in memory. */
    /** Portable offline backup: originals plus Medprep's compressed/encrypted progress envelope. */
    @Synchronized fun exportZip(out: OutputStream, progressEnvelope: String? = null, htmlVault: HtmlVault? = null): Int {
        if (progressEnvelope != null) {
            val bytes = progressEnvelope.toByteArray(Charsets.UTF_8)
            require(bytes.size <= maxProgressBytes && JSONObject(progressEnvelope).optString("medprep") == "sync") {
                "Invalid progress snapshot"
            }
        }
        val valid = JSONArray()
        val current = rows()
        for (i in 0 until current.length()) {
            val obj = current.optJSONObject(i) ?: continue
            val fp = obj.optString("fp")
            val size = obj.optLong("size")
            check(safeFp(fp) && has(fp, size) && isPdf(target(fp))) {
                "Cannot back up an unavailable or damaged PDF: " + obj.optString("name")
            }
            valid.put(obj)
        }
        val htmlValid = JSONArray()
        if (htmlVault != null) {
            val htmlRows = JSONObject(htmlVault.list()).optJSONArray("files") ?: JSONArray()
            for (i in 0 until htmlRows.length()) {
                val obj = htmlRows.optJSONObject(i) ?: continue
                val fp = obj.optString("fp")
                val checksum = obj.optString("sha256")
                check(htmlVault.cloudFile(fp, checksum) != null) {
                    "Cannot back up an unavailable or damaged HTML QBank: " + obj.optString("name")
                }
                htmlValid.put(obj)
            }
        }
        check(valid.length() + htmlValid.length() <= maxFiles) { "Too many backup files" }
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(JSONObject().put("version", 1).put("files", valid).toString().toByteArray())
            zip.closeEntry()
            if (progressEnvelope != null) {
                zip.putNextEntry(ZipEntry("progress.json"))
                zip.write(progressEnvelope.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            if (htmlVault != null) {
                zip.putNextEntry(ZipEntry("html-manifest.json"))
                zip.write(JSONObject().put("version", 1).put("files", htmlValid)
                    .toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            for (i in 0 until valid.length()) {
                val fp = valid.getJSONObject(i).getString("fp")
                zip.putNextEntry(ZipEntry("pdf/${hashText(fp)}.pdf"))
                target(fp).inputStream().use { it.copyTo(zip, 128 * 1024) }
                zip.closeEntry()
            }
            if (htmlVault != null) for (i in 0 until htmlValid.length()) {
                val row = htmlValid.getJSONObject(i)
                val fp = row.getString("fp")
                val src = htmlVault.cloudFile(fp, row.getString("sha256")) ?: error("Missing HTML source")
                zip.putNextEntry(ZipEntry("html/${hashText(fp)}.html"))
                src.inputStream().use { it.copyTo(zip, 128 * 1024) }
                zip.closeEntry()
            }
        }
        return valid.length() + htmlValid.length()
    }
    /** Check ZIP names, sizes, SHA-256 and PDF headers before restoring anything. */
    @Synchronized fun importZip(input: InputStream, htmlVault: HtmlVault? = null): Int {
        val staging = File(root, "restore_temp").also { it.deleteRecursively(); it.mkdirs() }
        pendingProgress.delete()
        try {
            var proposed: JSONArray? = null
            var proposedHtml: JSONArray? = null
            var progressEnvelope: String? = null
            var total = 0L
            val discovered = HashSet<String>()
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (name == "manifest.json") {
                        check(proposed == null) { "Duplicate manifest" }
                        val stream = java.io.ByteArrayOutputStream()
                        val b = ByteArray(8 * 1024)
                        while (true) {
                            val n = zip.read(b)
                            if (n == -1) break
                            check(stream.size() + n <= 200_000) { "Manifest too large" }
                            stream.write(b, 0, n)
                        }
                        val doc = JSONObject(stream.toString("UTF-8"))
                        check(doc.optInt("version") == 1)
                        proposed = doc.getJSONArray("files")
                        check(proposed!!.length() <= maxFiles)
                    } else if (name == "html-manifest.json") {
                        check(proposed != null && proposedHtml == null && htmlVault != null) {
                            "Unexpected or duplicate HTML manifest"
                        }
                        val stream = java.io.ByteArrayOutputStream()
                        val b = ByteArray(8 * 1024)
                        while (true) {
                            val n = zip.read(b)
                            if (n < 0) break
                            check(stream.size() + n <= 200_000) { "HTML manifest too large" }
                            stream.write(b, 0, n)
                        }
                        val doc = JSONObject(stream.toString("UTF-8"))
                        check(doc.optInt("version") == 1) { "Unsupported HTML manifest" }
                        proposedHtml = doc.getJSONArray("files")
                        check(proposedHtml!!.length() <= maxFiles)
                    } else if (name == "progress.json") {
                        check(proposed != null && progressEnvelope == null) { "Duplicate progress entry" }
                        val bytes = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n == -1) break
                            check(bytes.size() + n <= maxProgressBytes) { "Progress exceeds size limit" }
                            bytes.write(buffer, 0, n)
                        }
                        val value = bytes.toString("UTF-8")
                        check(JSONObject(value).optString("medprep") == "sync") { "Invalid progress envelope" }
                        progressEnvelope = value
                    } else {
                        check(proposed != null) { "Manifest must be first" }
                        val isHtmlSource = name.startsWith("html/")
                        if (isHtmlSource) check(proposedHtml != null && htmlVault != null) {
                            "HTML manifest must precede HTML entries"
                        }
                        val validName = if (isHtmlSource)
                            Regex("^html/[0-9a-f]{64}\\.html$").matches(name)
                        else Regex("^pdf/[0-9a-f]{64}\\.pdf$").matches(name)
                        check(validName) { "Invalid archive entry name" }
                        check(discovered.add(name)) { "Duplicate source entry" }
                        val dest = File(staging, (if (isHtmlSource) "h_" else "") + name.substringAfter('/'))
                        FileOutputStream(dest).use { o ->
                            val b = ByteArray(128 * 1024)
                            var single = 0L
                            while (true) {
                                val n = zip.read(b)
                                if (n == -1) break
                                single += n
                                total += n
                                check(single <= (if (isHtmlSource) 512L * 1024 * 1024 else maxPdf) &&
                                    total <= maxArchive) { "Archive too large" }
                                o.write(b, 0, n)
                            }
                            o.fd.sync()
                        }
                    }
                    zip.closeEntry()
                }
            }
            val files = proposed ?: error("Missing manifest")
            for (i in 0 until files.length()) {
                val r = files.getJSONObject(i)
                val fp = r.getString("fp")
                val size = r.getLong("size")
                val digest = r.getString("sha256")
                check(safeFp(fp) && size > 0 && size <= maxPdf)
                val path = "pdf/${hashText(fp)}.pdf"
                check(discovered.contains(path)) { "Missing PDF: $path" }
                val f = File(staging, path.substringAfter('/'))
                check(f.length() == size && isPdf(f) && fileHash(f) == digest) { "Damaged PDF: $path" }
            }
            val htmlFiles = proposedHtml ?: JSONArray()
            check(files.length() + htmlFiles.length() <= maxFiles) { "Too many source files" }
            for (i in 0 until htmlFiles.length()) {
                val record = htmlFiles.getJSONObject(i)
                val fp = record.getString("fp")
                val size = record.getLong("size")
                val sha = record.getString("sha256")
                check(Regex("^html:[a-f0-9]{8,80}$").matches(fp) &&
                    size in 1L..(512L * 1024 * 1024) &&
                    Regex("^[a-f0-9]{64}$").matches(sha)) { "Invalid HTML source manifest" }
                val path = "html/${hashText(fp)}.html"
                check(discovered.contains(path)) { "Missing HTML QBank file" }
                val source = File(staging, "h_${hashText(fp)}.html")
                check(source.length() == size && fileHash(source) == sha) {
                    "Damaged HTML QBank"
                }
            }
            check(discovered.size == files.length() + htmlFiles.length()) {
                "Unlisted archive entries"
            }
            for (i in 0 until files.length()) {
                val r = files.getJSONObject(i)
                val fp = r.getString("fp")
                val src = File(staging, "${hashText(fp)}.pdf")
                val dest = target(fp)
                if (dest.isFile && dest.length() == src.length() && isPdf(dest) &&
                    fileHash(dest) == r.getString("sha256")) {
                    putRecord(fp, r.optString("name", "Restored.pdf"), dest.length(), r.getString("sha256"))
                    continue
                }
                promote(src, dest)
                putRecord(fp, r.optString("name", "Restored.pdf"), dest.length(), r.getString("sha256"))
            }
            if (htmlFiles.length() > 0) {
                val store = htmlVault ?: error("This build cannot import HTML QBank source files")
                for (i in 0 until htmlFiles.length()) {
                    val row = htmlFiles.getJSONObject(i)
                    val fp = row.getString("fp")
                    val file = File(staging, "h_${hashText(fp)}.html")
                    file.inputStream().use {
                        check(store.cloudRestore(fp, row.optString("name","QBank.html"),
                            row.getLong("size"), row.getString("sha256"), it)) {
                            "Failed to restore HTML QBank source"
                        }
                    }
                }
            }
            if (progressEnvelope != null) {
                val tmp = File(root, "restored-progress.tmp")
                tmp.writeText(progressEnvelope, Charsets.UTF_8)
                check(tmp.renameTo(pendingProgress)) { "Cannot stage restored progress" }
            }
            return files.length() + htmlFiles.length()
        } finally { staging.deleteRecursively() }
    }

    /** Cloud transfer uses verified local PDF files and does not expose arbitrary paths. */
    @Synchronized fun cloudPdf(fp: String, checksum: String): File? {
        if (!safeFp(fp) || !Regex("^[a-f0-9]{64}$").matches(checksum)) return null
        val file = target(fp)
        val records = rows()
        for (i in 0 until records.length()) {
            val rec = records.optJSONObject(i) ?: continue
            if (rec.optString("fp") == fp && rec.optString("sha256") == checksum &&
                file.isFile && file.length() == rec.optLong("size") &&
                isPdf(file) && fileHash(file) == checksum) return file
        }
        return null
    }

    /** Validate a Drive download before publishing it to the device vault. */
    @Synchronized fun cloudRestore(
        fp: String, name: String, size: Long, checksum: String, source: InputStream
    ): Boolean {
        if (!safeFp(fp) || size !in 1..maxPdf ||
            !Regex("^[a-f0-9]{64}$").matches(checksum)) return false
        if (cloudPdf(fp, checksum) != null) return true
        val tmp = File(root, hashText(fp) + ".cloudpartial")
        try {
            FileOutputStream(tmp).use { output ->
                var total = 0L
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val n = source.read(buf)
                    if (n < 0) break
                    total += n
                    check(total <= size && total <= maxPdf) { "Cloud PDF exceeds expected size" }
                    output.write(buf, 0, n)
                }
                output.fd.sync()
            }
            check(tmp.length() == size && isPdf(tmp) && fileHash(tmp) == checksum) {
                "Damaged cloud PDF: " + safeName(name)
            }
            val dest = target(fp)
            promote(tmp, dest)
            putRecord(fp, name, size, checksum)
            return true
        } finally { tmp.delete() }
    }

    /** Single-use progress handoff; never replay stale data on later imports. */
    @Synchronized fun takeRestoredProgress(): String {
        if (!pendingProgress.isFile) return ""
        val value = pendingProgress.readText(Charsets.UTF_8)
        pendingProgress.delete()
        return value
    }
}
