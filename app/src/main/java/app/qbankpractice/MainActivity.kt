package app.qbankpractice

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.Scopes
import org.json.JSONObject
import java.io.FileNotFoundException
import java.security.MessageDigest

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var vault: PdfVault
    private lateinit var htmlVault: HtmlVault
    private var pickedFiles: ValueCallback<Array<Uri>>? = null
    private var pendingBackup: String? = null
    private var pendingVaultProgress: String? = null
    private data class CloudCall(val device: String, val snapshot: String, val catalog: String, val hidden: String)
    private var pendingCloud: CloudCall? = null
    private var syncUri: Uri?
        get() = getPreferences(MODE_PRIVATE).getString("sync_uri", null)?.let(Uri::parse)
        set(value) { getPreferences(MODE_PRIVATE).edit().putString("sync_uri", value?.toString()).apply() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = PdfVault(this)
        htmlVault = HtmlVault(this)
        web = WebView(this)
        web.setBackgroundColor(Color.rgb(236,240,243))
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
        }
        // Keep original origin: changing it breaks access to version 1.8.1 IndexedDB.
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/vault/", WebViewAssetLoader.PathHandler { path -> vault.serve(path) })
            .addPathHandler("/htmlvault/", WebViewAssetLoader.PathHandler { path -> htmlVault.serve(path) })
            .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != "appassets.androidplatform.net"
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
                pickedFiles?.onReceiveValue(null)
                pickedFiles = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf","text/html"))
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                }
                return try { startActivityForResult(intent, 100); true }
                catch (_: Exception) { pickedFiles = null; callback.onReceiveValue(null); false }
            }
        }
        web.addJavascriptInterface(Bridge(), "MedprepAndroid")
        setContentView(web)
        web.loadUrl("https://appassets.androidplatform.net/index.html")
    }

    private fun callback(kind: String, ok: Boolean, data: String = "") {
        val js = "window.__mpNative(" + JSONObject.quote(kind) + "," + ok + "," + JSONObject.quote(data) + ");"
        runOnUiThread { web.evaluateJavascript(js, null) }
    }

    private fun background(kind: String, action: () -> String) = Thread {
        try { callback(kind, true, action()) }
        catch (e: Exception) { callback(kind, false, e.message ?: "io") }
    }.start()

    private fun pick(requestCode: Int, create: Boolean, filename: String = "Medprep sync.json") {
        val intent = Intent(if (create) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "application/json"
            addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            if (create) putExtra(Intent.EXTRA_TITLE, filename)
        }
        try { startActivityForResult(intent, requestCode) }
        catch (e: Exception) { callback(when(requestCode) { 103 -> "save"; 104 -> "open"; else -> "choose" }, false, e.message ?: "provider unavailable") }
    }

    /** User-initiated Drive authorization: Google Play services owns account selection. */
    private fun startCloud(device: String, snapshot: String, catalog: String, hidden: String) {
        if (pendingCloud != null) { callback("cloud", false, "A sync is already in progress"); return }
        pendingCloud = CloudCall(device, snapshot, catalog, hidden)
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(Scopes.DRIVE_APPFOLDER)))
                .build()
            Identity.getAuthorizationClient(this).authorize(request)
                .addOnSuccessListener { result ->
                    try {
                        if (result.hasResolution()) {
                            val intent = result.pendingIntent ?: error("Google authorization unavailable")
                            startIntentSenderForResult(intent.intentSender, 201, null, 0, 0, 0)
                        } else finishCloudAuthorization(result.accessToken)
                    } catch (e: Exception) {
                        pendingCloud = null
                        callback("cloud", false, e.message ?: "Google Drive authorization failed")
                    }
                }
                .addOnFailureListener { error ->
                    pendingCloud = null
                    callback("cloud", false, error.message ?: "Google Drive authorization unavailable")
                }
        } catch (e: Exception) {
            pendingCloud = null
            callback("cloud", false, e.message ?: "Google Play services unavailable")
        }
    }

    private fun finishCloudAuthorization(token: String?) {
        val request = pendingCloud
        pendingCloud = null
        if (request == null || token.isNullOrEmpty()) {
            callback("cloud", false, "Google Drive access was not granted")
            return
        }
        background("cloud") { DriveCloud(vault, htmlVault).sync(token, request.device, request.snapshot, request.catalog, request.hidden) }
    }

    @Deprecated("Android file and document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, result: Intent?) {
        super.onActivityResult(requestCode, resultCode, result)
        if (requestCode == 201) {
            if (resultCode != RESULT_OK || result == null) {
                pendingCloud = null
                callback("cloud", false, "Google Drive authorization cancelled")
            } else {
                try {
                    val auth = Identity.getAuthorizationClient(this)
                        .getAuthorizationResultFromIntent(result)
                    finishCloudAuthorization(auth.accessToken)
                } catch (e: Exception) {
                    pendingCloud = null
                    callback("cloud", false, e.message ?: "Google Drive authorization failed")
                }
            }
            return
        }
        if (requestCode == 100) {
            val uris = mutableListOf<Uri>()
            if (resultCode == RESULT_OK) {
                result?.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
                if (uris.isEmpty()) result?.data?.let(uris::add)
            }
            pickedFiles?.onReceiveValue(if (resultCode == RESULT_OK) uris.toTypedArray() else null)
            pickedFiles = null
            return
        }
        if (requestCode == 105 || requestCode == 106) {
            val kind = if (requestCode == 105) "vaultbackup" else "vaultrestore"
            if (resultCode != RESULT_OK || result?.data == null) { callback(kind, false, "cancelled"); return }
            val uri = result.data!!
            background(kind) {
                if (requestCode == 105) {
                    val out = contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open destination")
                    val snapshot = pendingVaultProgress.also { pendingVaultProgress = null }
                    val n = vault.exportZip(out, snapshot, htmlVault)
                    "$n PDF / HTML source files and study progress saved"
                } else {
                    val input = contentResolver.openInputStream(uri) ?: error("Cannot read archive")
                    val n = input.use { vault.importZip(it, htmlVault) }
                    "$n PDF / HTML source files restored"
                }
            }
            return
        }
        val kind = when(requestCode) { 101,102 -> "choose"; 103 -> "save"; 104 -> "open"; else -> return }
        val uri = result?.data
        if (resultCode != RESULT_OK || uri == null) { callback(kind,false,"cancelled"); return }
        val grants = ((result?.flags ?: 0) and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        try { if (grants != 0) contentResolver.takePersistableUriPermission(uri, grants) } catch (_: SecurityException) {}
        when (requestCode) {
            101 -> { syncUri = uri; callback(kind,true,"ok") }
            102 -> {
                syncUri = uri
                background(kind) { contentResolver.openOutputStream(uri,"wt")!!.use { it.write(ByteArray(0)) }; "ok" }
            }
            103 -> {
                val contents = pendingBackup ?: ""
                pendingBackup = null
                background(kind) { contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(contents) }; "saved" }
            }
            104 -> background(kind) { contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
        }
    }

    private fun vaultUrl(fp: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(fp.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return "https://appassets.androidplatform.net/vault/$hash.pdf"
    }

    inner class Bridge {
        /**
         * Read-only build identity lets users confirm installed APK updates and compare the
         * actual signing certificate on their phone/tablet. No keystore private key is exposed.
         */
        @Suppress("DEPRECATION")
        @JavascriptInterface fun buildInfo(): String {
            return try {
                val flags = if (Build.VERSION.SDK_INT >= 28)
                    PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
                val info = packageManager.getPackageInfo(packageName, flags)
                val signer = if (Build.VERSION.SDK_INT >= 28)
                    info.signingInfo?.apkContentsSigners?.firstOrNull()
                    else info.signatures?.firstOrNull()
                val signerBytes = signer?.toByteArray()
                fun fingerprint(algorithm: String): String = signerBytes?.let { bytes ->
                    MessageDigest.getInstance(algorithm).digest(bytes)
                        .joinToString("") { "%02X".format(it.toInt() and 255) }
                } ?: ""
                JSONObject()
                    .put("packageName", packageName)
                    .put("versionName", info.versionName ?: "")
                    .put("versionCode", if (Build.VERSION.SDK_INT >= 28)
                        info.longVersionCode else info.versionCode.toLong())
                    .put("certificateSha256", fingerprint("SHA-256"))
                    .put("certificateSha1", fingerprint("SHA-1"))
                    .put("debuggable",
                        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
                    .toString()
            } catch (_: Exception) {
                JSONObject().put("error", "Android couldn't inspect the installed APK.").toString()
            }
        }
        @JavascriptInterface fun htmlHas(fp: String, size: Long): Boolean = htmlVault.has(fp,size)
        @JavascriptInterface fun htmlBegin(fp: String, name: String, size: Long): Boolean = htmlVault.begin(fp,name,size)
        @JavascriptInterface fun htmlChunk(fp: String, base64: String): Boolean = htmlVault.append(fp,base64)
        @JavascriptInterface fun htmlFinish(fp: String): Boolean = htmlVault.finish(fp)
        @JavascriptInterface fun htmlAbort(fp: String) = htmlVault.abort(fp)
        @JavascriptInterface fun htmlList(): String = htmlVault.list()
        @JavascriptInterface fun htmlUrl(fp: String): String = htmlVault.url(fp)
        @JavascriptInterface fun htmlDelete(fp: String): Boolean = htmlVault.remove(fp)
        @JavascriptInterface fun cloudSync(device: String, snapshot: String, catalog: String, hidden: String) = runOnUiThread { startCloud(device, snapshot, catalog, hidden) }
        @JavascriptInterface fun vaultHas(fp: String, bytes: Long): Boolean = vault.has(fp, bytes)
        @JavascriptInterface fun vaultBegin(fp: String, name: String, bytes: Long): Boolean = vault.begin(fp, name, bytes)
        @JavascriptInterface fun vaultChunk(fp: String, b64: String): Boolean = vault.append(fp, b64)
        @JavascriptInterface fun vaultFinish(fp: String): Boolean = vault.finish(fp)
        @JavascriptInterface fun vaultAbort(fp: String) = vault.abort(fp)
        @JavascriptInterface fun vaultList(): String = vault.list()
        @JavascriptInterface fun vaultUrl(fp: String): String = this@MainActivity.vaultUrl(fp)
        @JavascriptInterface fun vaultDelete(fp: String): Boolean = vault.remove(fp)
        @JavascriptInterface fun vaultTakeProgress(): String = vault.takeRestoredProgress()
        @JavascriptInterface fun vaultBackup(snapshot: String) = runOnUiThread {
            pendingVaultProgress = snapshot
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, "Medprep-Library-Backup.zip")
            }
            try { startActivityForResult(intent, 105) }
            catch (e: Exception) { callback("vaultbackup", false, e.message ?: "No file provider") }
        }
        @JavascriptInterface fun vaultRestore() = runOnUiThread {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
            }
            try { startActivityForResult(intent, 106) }
            catch (e: Exception) { callback("vaultrestore", false, e.message ?: "No file provider") }
        }
        @JavascriptInterface fun deviceName(): String = "Android " + Build.MODEL
        @JavascriptInterface fun syncInfo(): String {
            val uri = syncUri
            val label = if (uri == null) "" else try {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: ""
            } catch (_: Exception) { "" }
            return JSONObject().put("set",uri != null).put("name",label).put("where","Selected storage").toString()
        }
        @JavascriptInterface fun syncChoose(create: Boolean) = runOnUiThread { pick(if(create) 102 else 101,create) }
        @JavascriptInterface fun syncRead() = background("read") {
            val uri = syncUri ?: throw FileNotFoundException("sync file unselected")
            contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        }
        @JavascriptInterface fun syncWrite(text: String) = background("write") {
            val uri = syncUri ?: throw FileNotFoundException("sync file unselected")
            contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(text) }
            "ok"
        }
        @JavascriptInterface fun syncForget() { syncUri = null }
        @JavascriptInterface fun saveFile(name: String, contents: String) = runOnUiThread { pendingBackup = contents; pick(103,true,name) }
        @JavascriptInterface fun openFile() = runOnUiThread { pick(104,false) }
        @JavascriptInterface fun copyText(text: String) {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("Medprep question",text))
        }
        @JavascriptInterface fun setBars(background: String, surface: String, lightIcons: Boolean) = runOnUiThread {
            try {
                window.statusBarColor = Color.parseColor(background)
                window.navigationBarColor = Color.parseColor(surface)
                @Suppress("DEPRECATION")
                val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                @Suppress("DEPRECATION")
                web.systemUiVisibility = (web.systemUiVisibility and flags.inv()) or (if (lightIcons) flags else 0)
            } catch (_: Exception) {}
        }
    }

    @Deprecated("Compat hardware back")
    override fun onBackPressed() {
        web.evaluateJavascript("Boolean(window.qbankBack && window.qbankBack())") { handled ->
            if (handled != "true") finish()
        }
    }

    override fun onDestroy() {
        pickedFiles?.onReceiveValue(null)
        pickedFiles = null
        web.removeJavascriptInterface("MedprepAndroid")
        web.destroy()
        super.onDestroy()
    }
}
