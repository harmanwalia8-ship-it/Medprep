package app.qbankpractice

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Google Drive appDataFolder prototype. Independent, content-addressed PDFs and per-device
 * progress snapshots avoid the single-file last-writer-wins race from the legacy SAF sync.
 * Uses Google Identity Services to acquire a short-lived OAuth token; never stores it.
 *
 * IMPORTANT: Source PDFs are stored in the user's private Google Drive app-data area but are
 * NOT end-to-end encrypted in this preview. Do not turn on unattended background uploads
 * until user consent, secure key management and offline conflict QA are complete.
 */
class DriveCloud(private val vault: PdfVault, private val html: HtmlVault) {
    private data class Remote(val id: String, val name: String, val props: JSONObject)
    private val root = "https://www.googleapis.com"
    private val maxResult = 300
    private val maxProgressBytes = 8 * 1024 * 1024
    private val maxProgressTotal = 24 * 1024 * 1024

    private fun connect(url: String, token: String, method: String = "GET"): HttpURLConnection {
        require(url.startsWith(root + "/")) { "Unexpected Drive URL" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 25000
            readTimeout = 120000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Medprep-Android")
        }
    }

    private fun response(c: HttpURLConnection): String {
        try {
            val status = c.responseCode
            if (status !in 200..299) {
                // Do not echo an untrusted remote error payload or access token.
                error("Google Drive returned HTTP " + status)
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun jsonGet(url: String, token: String): JSONObject =
        JSONObject(response(connect(url, token)))

    private fun list(token: String): List<Remote> {
        val result = ArrayList<Remote>()
        var cursor: String? = null
        do {
            val params = "?spaces=appDataFolder&pageSize=1000" +
                "&q=" + Uri.encode("trashed = false") +
                "&fields=" + Uri.encode("nextPageToken,files(id,name,appProperties)")
            val url = root + "/drive/v3/files" + params +
                (if (cursor == null) "" else "&pageToken=" + Uri.encode(cursor))
            val obj = jsonGet(url, token)
            val files = obj.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val name = f.optString("name")
                if (name.startsWith("mp_pdf_") || name.startsWith("mp_html_") || name.startsWith("mp_catalog_") || name.startsWith("mp_progress_")) {
                    result.add(Remote(f.getString("id"), name, f.optJSONObject("appProperties") ?: JSONObject()))
                    check(result.size <= maxResult + 50) { "Too many Medprep cloud objects" }
                }
            }
            cursor = obj.optString("nextPageToken").ifEmpty { null }
        } while (cursor != null)
        return result
    }

    private fun createMetadata(token: String, meta: JSONObject, mime: String, bytes: Long): String {
        val u = root + "/upload/drive/v3/files?uploadType=resumable&fields=id"
        val c = connect(u, token, "POST")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            c.setRequestProperty("X-Upload-Content-Type", mime)
            c.setRequestProperty("X-Upload-Content-Length", bytes.toString())
            val body = meta.toString().toByteArray(StandardCharsets.UTF_8)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            check(c.responseCode == 200) { "Drive upload authorization failed (HTTP " + c.responseCode + ")" }
            val location = c.getHeaderField("Location") ?: error("Drive gave no resumable upload URL")
            // Drive returns a temporary upload URL on the same Google endpoint.
            check(location.startsWith(root + "/upload/drive/v3/files")) { "Unexpected upload endpoint" }
            return location
        } finally { c.disconnect() }
    }

    private fun upload(token: String, name: String, mime: String, properties: JSONObject?,
                       contentLength: Long, source: () -> InputStream) {
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put("appDataFolder"))
            .put("mimeType", mime)
        if (properties != null) meta.put("appProperties", properties)
        val session = createMetadata(token, meta, mime, contentLength)
        val c = connect(session, token, "PUT")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", mime)
            c.setFixedLengthStreamingMode(contentLength)
            c.outputStream.use { out -> source().use { it.copyTo(out, 128 * 1024) } }
            check(c.responseCode in 200..201) { "Drive upload failed (HTTP " + c.responseCode + ")" }
        } finally { c.disconnect() }
    }

    private fun replaceProgress(token: String, id: String, text: String) {
        require(Regex("^[A-Za-z0-9_-]+$").matches(id))
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val c = connect(root + "/upload/drive/v3/files/" + id + "?uploadType=media", token, "POST")
        try {
            c.doOutput = true
            // Android HttpURLConnection rejects PATCH; Google APIs support method override.
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Content-Type", "application/json")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            check(c.responseCode in 200..201) { "Drive progress upload failed (HTTP " + c.responseCode + ")" }
        } finally { c.disconnect() }
    }

    private fun downloadStream(token: String, id: String, block: (InputStream) -> Unit) {
        require(Regex("^[A-Za-z0-9_-]+$").matches(id))
        val c = connect(root + "/drive/v3/files/" + id + "?alt=media", token)
        try {
            check(c.responseCode == 200) { "Drive download failed (HTTP " + c.responseCode + ")" }
            c.inputStream.use(block)
        } finally { c.disconnect() }
    }

    private fun downloadProgress(token: String, id: String): String {
        val output = java.io.ByteArrayOutputStream()
        downloadStream(token, id) { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                check(output.size() + n <= maxProgressBytes) { "Progress snapshot exceeds 8 MB" }
                output.write(buffer, 0, n)
            }
        }
        val text = output.toString("UTF-8")
        check(JSONObject(text).optString("medprep") == "sync") { "Invalid cloud progress snapshot" }
        return text
    }

    private fun downloadCatalog(token: String, id: String): String {
        val output = java.io.ByteArrayOutputStream()
        downloadStream(token, id) { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                check(output.size() + n <= 1024 * 1024) { "Remote study catalog exceeds 1 MB" }
                output.write(buf, 0, n)
            }
        }
        val data = output.toString("UTF-8")
        val obj = JSONObject(data)
        check(obj.optInt("version") == 1 && obj.optJSONArray("subjects") != null) {
            "Invalid cloud study catalog"
        }
        return data
    }

    /**
     * Called only after explicit Google authorization. Remote revisions are sharded by device,
     * so one phone cannot overwrite another phone/tablet's progress file.
     */
    @Synchronized fun sync(token: String, device: String, progress: String, catalog: String, hidden: String): String {
        require(Regex("^[a-zA-Z0-9_-]{4,80}$").matches(device)) { "Invalid device ID" }
        require(progress.toByteArray().size <= maxProgressBytes &&
                JSONObject(progress).optString("medprep") == "sync") { "Invalid study snapshot" }
        require(catalog.toByteArray(Charsets.UTF_8).size <= 1024 * 1024 &&
            JSONObject(catalog).optInt("version") == 1 &&
            JSONObject(catalog).optJSONArray("subjects") != null) { "Invalid study library catalog" }
        // Each device can remove an original locally without deleting its Drive backup.
        // The exclusion is local and never published to the other phone or tablet.
        require(hidden.toByteArray(StandardCharsets.UTF_8).size <= 128 * 1024) {
            "Device removal list too large"
        }
        val hiddenRows = JSONArray(hidden)
        check(hiddenRows.length() <= 4000) { "Too many locally removed files" }
        val excluded = HashSet<String>()
        for (i in 0 until hiddenRows.length()) {
            val fp = hiddenRows.optString(i, "")
            if (fp.isNotEmpty() && fp.length <= 512 && !fp.contains('\u0000')) excluded.add(fp)
        }
        val remote = list(token)
        var uploaded = 0
        var downloaded = 0
        val localRows = JSONObject(vault.list()).getJSONArray("files")
        val have = HashSet<String>()
        val remotePdfByDigest = HashMap<String, Remote>()
        for (r in remote) {
            if (Regex("^mp_pdf_[a-f0-9]{64}\\.pdf$").matches(r.name)) {
                remotePdfByDigest.putIfAbsent(r.name.substring(7, 71), r)
            }
        }
        for (i in 0 until localRows.length()) {
            val row = localRows.getJSONObject(i)
            val fp = row.optString("fp")
            val sha = row.optString("sha256")
            val size = row.optLong("size")
            val name = row.optString("name", "QBank.pdf")
            val f = vault.cloudPdf(fp, sha)
            if (f != null && size == f.length()) {
                have.add(sha)
                if (!remotePdfByDigest.containsKey(sha)) {
                    val props = JSONObject().put("fp", fp.take(120))
                        .put("originalName", name.take(120)).put("sha256", sha)
                    upload(token, "mp_pdf_" + sha + ".pdf", "application/pdf", props,
                        f.length()) { f.inputStream() }
                    uploaded++
                }
            }
        }
        for ((sha, r) in remotePdfByDigest) {
            if (sha in have) continue
            val fp = r.props.optString("fp")
            if (fp in excluded) continue
            val name = r.props.optString("originalName", "Restored-QBank.pdf")
            // No guessed IDs or metadata: cloud files created by this app carry source fingerprint.
            if (fp.isBlank() || fp.length > 120 || name.isBlank() ||
                r.props.optString("sha256") != sha) continue
            // Size is not stored as Drive appProperties; obtain expected size from metadata.
            val info = jsonGet(root + "/drive/v3/files/" + Uri.encode(r.id) + "?fields=size", token)
            val size = info.optLong("size", -1L)
            if (size <= 0) continue
            downloadStream(token, r.id) { input ->
                check(vault.cloudRestore(fp, name, size, sha, input)) { "Failed to restore cloud PDF" }
            }
            downloaded++
        }

        // Mirror the original HTML QBank source so another device can run QImport.parse
        // and regenerate all questions, explanations, images and stable question IDs.
        var htmlUploaded = 0
        var htmlDownloaded = 0
        val remoteHtmlBySha = HashMap<String, Remote>()
        for (r in remote) {
            if (Regex("^mp_html_[a-f0-9]{64}\\.html$").matches(r.name))
                remoteHtmlBySha.putIfAbsent(r.name.substring(8,72), r)
        }
        val localHtml = JSONObject(html.list()).optJSONArray("files") ?: JSONArray()
        val localHtmlDigests = HashSet<String>()
        for (i in 0 until localHtml.length()) {
            val row = localHtml.optJSONObject(i) ?: continue
            val fp = row.optString("fp")
            val sha = row.optString("sha256")
            val source = html.cloudFile(fp, sha) ?: continue
            localHtmlDigests.add(sha)
            if (!remoteHtmlBySha.containsKey(sha)) {
                val meta = JSONObject()
                    .put("fp", fp)
                    .put("sha256", sha)
                    .put("originalName", row.optString("name", "QBank.html").take(120))
                upload(token, "mp_html_" + sha + ".html", "text/html", meta,
                    source.length()) { source.inputStream() }
                htmlUploaded++
            }
        }
        for ((sha, item) in remoteHtmlBySha) {
            if (sha in localHtmlDigests) continue
            val fp = item.props.optString("fp")
            if (fp in excluded) continue
            val name = item.props.optString("originalName", "Restored-QBank.html")
            if (!Regex("^html:[a-f0-9]{8,80}$").matches(fp) ||
                item.props.optString("sha256") != sha) continue
            val meta = jsonGet(root + "/drive/v3/files/" + Uri.encode(item.id) + "?fields=size", token)
            val size = meta.optLong("size", -1L)
            if (size !in 1..(512L * 1024 * 1024)) continue
            downloadStream(token, item.id) { incoming ->
                check(html.cloudRestore(fp, name, size, sha, incoming)) {
                    "Couldn't restore cloud HTML QBank"
                }
            }
            htmlDownloaded++
        }

        // Keep a small, per-device library catalog so remote Marrow chapters inherit their
        // original subject name. Never overwrite another device's source metadata.
        val ownCatalog = "mp_catalog_" + device + ".json"
        val priorCatalog = remote.firstOrNull { it.name == ownCatalog }
        if (priorCatalog == null) {
            val bytes = catalog.toByteArray(StandardCharsets.UTF_8)
            upload(token, ownCatalog, "application/json", null, bytes.size.toLong()) {
                bytes.inputStream()
            }
        } else {
            replaceProgress(token, priorCatalog.id, catalog)
        }
        val peerCatalogs = JSONArray()
        var catalogBytes = 0
        for (r in remote) {
            if (!Regex("^mp_catalog_[a-zA-Z0-9_-]{4,80}\\.json$").matches(r.name) ||
                r.name == ownCatalog) continue
            val data = downloadCatalog(token, r.id)
            catalogBytes += data.length
            check(catalogBytes <= 6 * 1024 * 1024) { "Too many cloud study catalogs" }
            peerCatalogs.put(JSONObject(data))
        }

        // Device-owned progress shard. Different devices never write to the same Drive file.
        val own = "mp_progress_" + device + ".json"
        val mine = remote.firstOrNull { it.name == own }
        if (mine == null) {
            val bytes = progress.toByteArray(StandardCharsets.UTF_8)
            upload(token, own, "application/json", null, bytes.size.toLong()) {
                bytes.inputStream()
            }
        } else replaceProgress(token, mine.id, progress)

        val peerProgress = JSONArray()
        var totalBytes = 0
        for (r in remote) {
            if (!r.name.startsWith("mp_progress_") || r.name == own) continue
            val doc = downloadProgress(token, r.id)
            totalBytes += doc.toByteArray(StandardCharsets.UTF_8).size
            check(totalBytes <= maxProgressTotal) { "Cloud progress library is too large" }
            peerProgress.put(doc)
        }
        return JSONObject().put("uploaded", uploaded).put("downloaded", downloaded)
            .put("snapshots", peerProgress).put("remotePdfCount", remotePdfByDigest.size)
            .put("catalogs", peerCatalogs)
            .put("htmlUploaded", htmlUploaded).put("htmlDownloaded", htmlDownloaded)
            .put("device", device).toString()
    }
}
