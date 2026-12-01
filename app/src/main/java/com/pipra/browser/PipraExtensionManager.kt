package com.pipra.browser

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class CatalogExtension(
    val id: String,
    val name: String,
    val category: String,
    val summary: String,
    val xpiUrl: String,
    val homepageUrl: String
)

data class InstalledExtensionInfo(
    val id: String,
    val name: String,
    val version: String,
    val creator: String,
    val description: String,
    val enabled: Boolean,
    val allowedInPrivate: Boolean,
    val hasBrowserAction: Boolean,
    val actionTitle: String,
    val badgeText: String,
    val optionsUrl: String?
) {
    val canLaunch: Boolean
        get() = hasBrowserAction || !optionsUrl.isNullOrBlank()
}

data class PendingInstallPrompt(
    val id: String,
    val name: String,
    val version: String,
    val permissions: List<String>,
    val origins: List<String>
)

data class PendingExtensionPopup(
    val extension: WebExtension,
    val session: GeckoSession
)

/**
 * Bridges Mozilla GeckoView's WebExtensionController with Pipra Browser UI.
 *
 * All WebExtensionController / GeckoResult calls are dispatched onto the Android Main Looper so
 * install prompts, background downloads, and extension tab/action delegates work reliably across
 * both MainActivity and SettingsActivity.
 */
object PipraExtensionManager {

    const val AMO_STORE_URL = "https://addons.mozilla.org/en-US/android/"
    private const val FIREFOX_MOBILE_UA =
        "Mozilla/5.0 (Android 14; Mobile; rv:144.0) Gecko/144.0 Firefox/144.0"
    private const val MAX_XPI_BYTES = 80L * 1024L * 1024L

    private val AMO_PAGE_REGEX = Regex(
        """^https://addons\.mozilla\.org/(?:[a-zA-Z0-9-]+/)?(?:firefox|android)/addon/([a-zA-Z0-9._-]+)(?:/.*|\?.*)?$""",
        RegexOption.IGNORE_CASE
    )

    val CURATED_CATALOG = listOf(
        CatalogExtension(
            id = "uBlock0@raymondhill.net",
            name = "uBlock Origin",
            category = "Privacy & Ad Blocking",
            summary = "Efficient wide-spectrum content & script blocker for Firefox / GeckoView.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/android/addon/ublock-origin/"
        ),
        CatalogExtension(
            id = "addon@darkreader.org",
            name = "Dark Reader",
            category = "Appearance",
            summary = "Dark theme for every website with brightness and contrast controls.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/android/addon/darkreader/"
        ),
        CatalogExtension(
            id = "jid1-MnnxcxisBPnSXQ@jetpack",
            name = "Privacy Badger",
            category = "Privacy",
            summary = "Automatically learns to block invisible third-party trackers by EFF.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/privacy-badger17/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/android/addon/privacy-badger17/"
        ),
        CatalogExtension(
            id = "sponsorBlocker@ajay.app",
            name = "SponsorBlock",
            category = "Video & Media",
            summary = "Skip sponsored segments, intros, and outros on YouTube videos.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/sponsorblock/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/firefox/addon/sponsorblock/"
        ),
        CatalogExtension(
            id = "{aecec67f-0d10-4fa7-b7c7-609a2db280cf}",
            name = "Violentmonkey",
            category = "Userscripts",
            summary = "Open-source userscript manager compatible with GreasyFork scripts.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/violentmonkey/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/firefox/addon/violentmonkey/"
        ),
        CatalogExtension(
            id = "jid1-BoFifL9Vbdl2zQ@jetpack",
            name = "Decentraleyes",
            category = "Privacy & Speed",
            summary = "Emulates common CDN libraries locally to reduce third-party tracking.",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/decentraleyes/latest.xpi",
            homepageUrl = "https://addons.mozilla.org/en-US/firefox/addon/decentraleyes/"
        )
    )

    private val xpiHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val downloadExecutor = Executors.newSingleThreadExecutor()

    private val _installed = MutableStateFlow<List<InstalledExtensionInfo>>(emptyList())
    val installed: StateFlow<List<InstalledExtensionInfo>> = _installed.asStateFlow()

    private val _installProgress = MutableStateFlow<String?>(null)
    val installProgress: StateFlow<String?> = _installProgress.asStateFlow()

    private val _pendingInstallPrompt = MutableStateFlow<PendingInstallPrompt?>(null)
    val pendingInstallPrompt: StateFlow<PendingInstallPrompt?> = _pendingInstallPrompt.asStateFlow()

    private val _pendingPopup = MutableStateFlow<PendingExtensionPopup?>(null)
    val pendingPopup: StateFlow<PendingExtensionPopup?> = _pendingPopup.asStateFlow()

    private val extensionObjects = ConcurrentHashMap<String, WebExtension>()
    private val actions = ConcurrentHashMap<String, WebExtension.Action>()

    @Volatile
    private var activePromptResult: GeckoResult<WebExtension.PermissionPromptResponse>? = null

    @Volatile
    private var pendingPromptExtension: WebExtension? = null

    @Volatile
    private var promptHandler: ((WebExtension, List<String>, List<String>, (Boolean, Boolean) -> Unit) -> Unit)? = null

    @Volatile
    private var popupHandler: ((WebExtension, GeckoSession) -> Unit)? = null

    @Volatile
    private var tabOpener: ((String) -> Unit)? = null

    @Volatile
    private var sessionCreator: ((active: Boolean, url: String?) -> GeckoSession?)? = null

    @Volatile
    private var runtimeRef: GeckoRuntime? = null

    @Volatile
    private var appContext: Context? = null

    private fun runOnMain(block: () -> Unit) {
        val mainLooper = try {
            Looper.getMainLooper()
        } catch (_: Throwable) {
            null
        }
        val currentLooper = try {
            Looper.myLooper()
        } catch (_: Throwable) {
            null
        }
        if (mainLooper == null || currentLooper === mainLooper) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun attachRuntime(
        runtime: GeckoRuntime,
        onInstallPrompt: ((WebExtension, List<String>, List<String>, (Boolean, Boolean) -> Unit) -> Unit)? = null,
        onPopupSession: ((WebExtension, GeckoSession) -> Unit)? = null,
        onOpenExtensionTab: ((String) -> Unit)? = null,
        onCreateExtensionTabSession: ((active: Boolean, url: String?) -> GeckoSession?)? = null,
        context: Context? = null
    ) {
        if (context != null) appContext = context.applicationContext
        runtimeRef = runtime
        promptHandler = onInstallPrompt
        popupHandler = onPopupSession
        tabOpener = onOpenExtensionTab
        sessionCreator = onCreateExtensionTabSession
        runOnMain {
            wireControllerDelegates(runtime)
            refreshInstalled(runtime)
        }
    }

    fun ensureRuntime(context: Context, store: Store): GeckoRuntime? {
        appContext = context.applicationContext
        runtimeRef?.let { existing ->
            runOnMain { wireControllerDelegates(existing) }
            return existing
        }
        return try {
            val rt = PipraGeckoRuntime.getOrCreate(context.applicationContext, store)
            runtimeRef = rt
            runOnMain {
                wireControllerDelegates(rt)
                refreshInstalled(rt)
            }
            rt
        } catch (_: Throwable) {
            null
        }
    }

    fun consumePendingPromptIfAny(
        onShow: (WebExtension, PendingInstallPrompt, (Boolean, Boolean) -> Unit) -> Unit
    ): Boolean {
        val ext = pendingPromptExtension ?: return false
        val prompt = _pendingInstallPrompt.value ?: return false
        if (activePromptResult == null) return false
        val completed = AtomicBoolean(false)
        onShow(ext, prompt) { granted, allowPrivate ->
            if (completed.compareAndSet(false, true)) {
                respondToInstallPrompt(granted, allowPrivate)
            }
        }
        return true
    }

    private fun wireControllerDelegates(runtime: GeckoRuntime) {
        val controller = runtime.webExtensionController
        try {
            controller.enableExtensionProcessSpawning()
        } catch (_: Throwable) {}

        controller.setExtensionProcessDelegate(object : WebExtensionController.ExtensionProcessDelegate {
            override fun onDisabledProcessSpawning() {
                runOnMain {
                    try {
                        controller.enableExtensionProcessSpawning()
                    } catch (_: Throwable) {}
                }
            }
        })

        controller.setAddonManagerDelegate(object : WebExtensionController.AddonManagerDelegate {
            override fun onInstalled(extension: WebExtension) {
                extensionObjects[extension.id] = extension
                wireExtensionDelegates(extension)
                refreshInstalled(runtime)
            }

            override fun onEnabled(extension: WebExtension) {
                extensionObjects[extension.id] = extension
                wireExtensionDelegates(extension)
                refreshInstalled(runtime)
            }

            override fun onDisabled(extension: WebExtension) {
                extensionObjects[extension.id] = extension
                refreshInstalled(runtime)
            }

            override fun onReady(extension: WebExtension) {
                extensionObjects[extension.id] = extension
                wireExtensionDelegates(extension)
                refreshInstalled(runtime)
            }

            override fun onUninstalled(extension: WebExtension) {
                extensionObjects.remove(extension.id)
                actions.remove(extension.id)
                refreshInstalled(runtime)
            }
        })

        controller.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<out String>,
                origins: Array<out String>,
                dataCollectionPermissions: Array<out String>
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                activePromptResult?.let { prev ->
                    try { prev.complete(WebExtension.PermissionPromptResponse(false, false, false)) } catch (_: Exception) {}
                }
                val res = GeckoResult<WebExtension.PermissionPromptResponse>()
                activePromptResult = res
                pendingPromptExtension = extension

                val permList = permissions.toList()
                val originList = origins.toList()
                val name = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
                val version = extension.metaData.version?.takeIf { it.isNotBlank() } ?: "1.0"

                _pendingInstallPrompt.value = PendingInstallPrompt(
                    id = extension.id,
                    name = name,
                    version = version,
                    permissions = permList,
                    origins = originList
                )

                promptHandler?.let { handler ->
                    runOnMain {
                        val completed = AtomicBoolean(false)
                        handler(extension, permList, originList) { granted, allowPrivate ->
                            if (completed.compareAndSet(false, true)) {
                                respondToInstallPrompt(granted, allowPrivate)
                            }
                        }
                    }
                }
                return res
            }

            override fun onUpdatePrompt(
                extension: WebExtension,
                newPermissions: Array<out String>,
                newOrigins: Array<out String>,
                newDataCollectionPermissions: Array<out String>
            ): GeckoResult<AllowOrDeny> = GeckoResult.fromValue(AllowOrDeny.ALLOW)
        })
    }

    fun respondToInstallPrompt(granted: Boolean, allowPrivate: Boolean) {
        runOnMain {
            val res = activePromptResult
            activePromptResult = null
            pendingPromptExtension = null
            _pendingInstallPrompt.value = null
            try {
                res?.complete(WebExtension.PermissionPromptResponse(granted, allowPrivate, false))
            } catch (_: Exception) {}
        }
    }

    fun clearPendingPopup() {
        _pendingPopup.value = null
    }

    fun refreshInstalled(runtime: GeckoRuntime? = runtimeRef) {
        val rt = runtime ?: return
        runOnMain {
            try {
                rt.webExtensionController.list().accept({ list ->
                    val resolved = list.orEmpty()
                    extensionObjects.clear()
                    resolved.forEach { ext ->
                        extensionObjects[ext.id] = ext
                        wireExtensionDelegates(ext)
                    }
                    publishState(resolved)
                }, {
                    // Keep existing state on transient error
                })
            } catch (_: Throwable) {}
        }
    }

    fun normalizeExtensionInputUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("file://", ignoreCase = true)) {
            return if (trimmed.substringBefore('?').substringBefore('#').endsWith(".xpi", ignoreCase = true)) trimmed else null
        }
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        AMO_PAGE_REGEX.matchEntire(trimmed)?.let { match ->
            val slug = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (slug.isNotBlank()) {
                return "https://addons.mozilla.org/firefox/downloads/latest/$slug/latest.xpi"
            }
        }
        val lower = trimmed.lowercase()
        val host = extractHttpsHost(lower) ?: return null
        val pathPart = lower.substringBefore('?').substringBefore('#')
        return if (
            pathPart.endsWith(".xpi") ||
            lower.substringBefore('#').contains(".xpi") ||
            host == "addons.mozilla.org" ||
            host == "addons.cdn.mozilla.net"
        ) {
            trimmed
        } else {
            null
        }
    }

    fun isValidExtensionInstallUri(rawUri: String): Boolean =
        normalizeExtensionInputUrl(rawUri) != null

    fun isAmoDownloadUrl(rawUrl: String): Boolean {
        val lower = rawUrl.trim().lowercase()
        if (!lower.startsWith("https://")) return false
        val pathPart = lower.substringBefore('?').substringBefore('#')
        return pathPart.endsWith(".xpi") ||
            (lower.contains("addons.mozilla.org/") && lower.contains("/downloads/")) ||
            (lower.contains("addons.cdn.mozilla.net/") && pathPart.contains(".xpi"))
    }

    fun isXpiContentDisposition(contentDisposition: String?): Boolean {
        if (contentDisposition.isNullOrBlank()) return false
        return contentDisposition.contains(".xpi", ignoreCase = true)
    }

    fun isValidXpiMagicBytes(header: ByteArray): Boolean =
        header.size >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()

    private fun extractHttpsHost(lowerUrl: String): String? {
        val afterScheme = lowerUrl.removePrefix("https://")
        val hostPort = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = hostPort.substringBefore(':').trim()
        return host.takeIf { it.isNotBlank() && it.contains('.') }
    }

    private fun describeInstallError(err: Throwable?, fallback: String): Throwable {
        if (err is WebExtension.InstallException) {
            val detail = when (err.code) {
                WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED ->
                    "Extension installation was canceled."
                WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE ->
                    "Network error while verifying add-on."
                WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE ->
                    "Corrupted or invalid .xpi package."
                WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                    "Mozilla signature required for this .xpi package."
                WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE ->
                    "This add-on is not compatible with Android GeckoView."
                WebExtension.InstallException.ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE,
                WebExtension.InstallException.ErrorCodes.ERROR_UNEXPECTED_ADDON_TYPE ->
                    "Only standard WebExtension (.xpi) add-ons are supported."
                WebExtension.InstallException.ErrorCodes.ERROR_BLOCKLISTED,
                WebExtension.InstallException.ErrorCodes.ERROR_SOFT_BLOCKED ->
                    "This add-on is currently blocklisted by Mozilla."
                WebExtension.InstallException.ErrorCodes.ERROR_POSTPONED ->
                    "Add-on update was postponed until restart."
                else -> "GeckoView install failed (code ${err.code})."
            }
            return IllegalStateException(detail, err)
        }
        return err ?: IllegalStateException(fallback)
    }

    private fun performGeckoInstall(
        rt: GeckoRuntime,
        installUri: String,
        stagedFile: File?,
        onResult: (Result<InstalledExtensionInfo>) -> Unit
    ) {
        runOnMain {
            try {
                wireControllerDelegates(rt)
                val installCall = if (installUri.startsWith("file://", ignoreCase = true)) {
                    rt.webExtensionController.install(
                        installUri,
                        WebExtensionController.INSTALLATION_METHOD_FROM_FILE
                    )
                } else {
                    rt.webExtensionController.install(installUri)
                }
                installCall.accept({ ext ->
                    stagedFile?.delete()
                    _installProgress.value = null
                    if (ext == null) {
                        onResult(Result.failure(IllegalStateException("Extension installation was canceled.")))
                    } else {
                        extensionObjects[ext.id] = ext
                        wireExtensionDelegates(ext)
                        refreshInstalled(rt)
                        onResult(Result.success(toInfo(ext)))
                    }
                }, { err ->
                    stagedFile?.delete()
                    _installProgress.value = null
                    onResult(Result.failure(describeInstallError(err, "GeckoView rejected the .xpi package.")))
                })
            } catch (t: Throwable) {
                stagedFile?.delete()
                _installProgress.value = null
                onResult(Result.failure(describeInstallError(t, "Failed to start extension installer.")))
            }
        }
    }

    fun installFromUrl(
        rawUrl: String,
        runtime: GeckoRuntime? = runtimeRef,
        onResult: (Result<InstalledExtensionInfo>) -> Unit
    ) {
        val ctx = appContext
        if (ctx != null) {
            installFromUrl(ctx, rawUrl, null, runtime, onResult)
            return
        }
        val rt = runtime ?: runtimeRef ?: run {
            runOnMain { onResult(Result.failure(IllegalStateException("Browser runtime is not active yet."))) }
            return
        }
        val normalized = normalizeExtensionInputUrl(rawUrl) ?: run {
            runOnMain { onResult(Result.failure(IllegalArgumentException("Enter a valid https:// addons.mozilla.org or .xpi URL."))) }
            return
        }
        performGeckoInstall(rt, normalized, null, onResult)
    }

    fun installFromUrl(
        context: Context,
        rawUrl: String,
        store: Store? = null,
        runtime: GeckoRuntime? = runtimeRef,
        onResult: (Result<InstalledExtensionInfo>) -> Unit
    ) {
        appContext = context.applicationContext
        val effectiveStore = store ?: Store(context.applicationContext)
        val rt = runtime ?: runtimeRef ?: ensureRuntime(context.applicationContext, effectiveStore) ?: run {
            runOnMain { onResult(Result.failure(IllegalStateException("Browser engine failed to initialize."))) }
            return
        }

        val normalized = normalizeExtensionInputUrl(rawUrl) ?: run {
            runOnMain { onResult(Result.failure(IllegalArgumentException("Enter a valid https:// addons.mozilla.org or .xpi URL."))) }
            return
        }

        if (normalized.startsWith("file://", ignoreCase = true)) {
            _installProgress.value = "Installing local .xpi package…"
            performGeckoInstall(rt, normalized, null, onResult)
            return
        }

        // Download .xpi via OkHttp on background thread, then invoke GeckoView on Main Looper
        downloadExecutor.execute {
            val dir = File(context.applicationContext.filesDir, "extensions_staging").apply { mkdirs() }
            val staged = File(dir, "ext_${System.currentTimeMillis()}.xpi")
            try {
                _installProgress.value = "Downloading add-on from Mozilla…"
                val req = Request.Builder()
                    .url(normalized)
                    .header("User-Agent", FIREFOX_MOBILE_UA)
                    .header("Accept", "application/x-xpinstall, application/zip, */*")
                    .build()

                xpiHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Server returned HTTP ${resp.code} while downloading add-on.")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty download response.")
                    val total = body.contentLength()
                    if (total > MAX_XPI_BYTES) {
                        throw IllegalStateException("Add-on archive exceeds 80 MB limit.")
                    }

                    body.byteStream().use { input ->
                        staged.outputStream().use { output ->
                            val buf = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastPct = -1
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                downloaded += read
                                if (downloaded > MAX_XPI_BYTES) {
                                    throw IllegalStateException("Add-on archive exceeds 80 MB limit.")
                                }
                                output.write(buf, 0, read)
                                if (total > 0) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct && pct % 10 == 0) {
                                        lastPct = pct
                                        _installProgress.value = "Downloading add-on… $pct%"
                                    }
                                } else {
                                    _installProgress.value = "Downloading add-on… ${downloaded / 1024} KB"
                                }
                            }
                        }
                    }
                }

                if (!staged.exists() || staged.length() < 4L) {
                    throw IllegalStateException("Downloaded .xpi package is empty.")
                }
                val header = staged.inputStream().use { ins ->
                    val arr = ByteArray(4)
                    val n = ins.read(arr)
                    if (n <= 0) ByteArray(0) else arr.copyOf(n)
                }
                if (!isValidXpiMagicBytes(header)) {
                    throw IllegalStateException("URL did not return a valid .xpi archive. Browse addons.mozilla.org in Pipra and tap Add to Firefox.")
                }

                _installProgress.value = "Verifying & installing add-on…"
                val fileUri = Uri.fromFile(staged).toString()
                performGeckoInstall(rt, fileUri, staged, onResult)
            } catch (e: Exception) {
                staged.delete()
                _installProgress.value = null
                runOnMain { onResult(Result.failure(e)) }
            }
        }
    }

    fun installFromContentUri(
        context: Context,
        uri: Uri,
        runtime: GeckoRuntime? = runtimeRef,
        onResult: (Result<InstalledExtensionInfo>) -> Unit
    ) {
        appContext = context.applicationContext
        val rt = runtime ?: runtimeRef ?: ensureRuntime(context.applicationContext, Store(context.applicationContext)) ?: run {
            runOnMain { onResult(Result.failure(IllegalStateException("Browser engine failed to initialize."))) }
            return
        }

        _installProgress.value = "Staging local .xpi package…"
        downloadExecutor.execute {
            val dir = File(context.applicationContext.filesDir, "extensions_staging").apply { mkdirs() }
            val staged = File(dir, "ext_${System.currentTimeMillis()}.xpi")
            try {
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    staged.outputStream().use { output -> input.copyTo(output) }
                    staged.length() > 4L
                } ?: false
                if (!copied) {
                    throw IllegalArgumentException("Selected .xpi file could not be read.")
                }
                val header = staged.inputStream().use { ins ->
                    val arr = ByteArray(4)
                    val n = ins.read(arr)
                    if (n <= 0) ByteArray(0) else arr.copyOf(n)
                }
                if (!isValidXpiMagicBytes(header)) {
                    throw IllegalArgumentException("Selected file is not a valid .xpi ZIP archive.")
                }
                val fileUri = Uri.fromFile(staged).toString()
                performGeckoInstall(rt, fileUri, staged, onResult)
            } catch (e: Exception) {
                staged.delete()
                _installProgress.value = null
                runOnMain { onResult(Result.failure(e)) }
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean, onDone: (Boolean) -> Unit = {}) {
        val rt = runtimeRef ?: return onDone(false)
        val ext = extensionObjects[id] ?: return onDone(false)
        runOnMain {
            val call = if (enabled) {
                rt.webExtensionController.enable(ext, WebExtensionController.EnableSource.USER)
            } else {
                rt.webExtensionController.disable(ext, WebExtensionController.EnableSource.USER)
            }
            call.accept({ updated ->
                if (updated != null) {
                    extensionObjects[updated.id] = updated
                    wireExtensionDelegates(updated)
                }
                refreshInstalled(rt)
                onDone(updated != null)
            }, { onDone(false) })
        }
    }

    fun setAllowedInPrivate(id: String, allowed: Boolean, onDone: (Boolean) -> Unit = {}) {
        val rt = runtimeRef ?: return onDone(false)
        val ext = extensionObjects[id] ?: return onDone(false)
        runOnMain {
            rt.webExtensionController.setAllowedInPrivateBrowsing(ext, allowed).accept({ updated ->
                if (updated != null) {
                    extensionObjects[updated.id] = updated
                    wireExtensionDelegates(updated)
                }
                refreshInstalled(rt)
                onDone(updated != null)
            }, { onDone(false) })
        }
    }

    fun updateExtension(id: String, onDone: (Boolean) -> Unit = {}) {
        val rt = runtimeRef ?: return onDone(false)
        val ext = extensionObjects[id] ?: return onDone(false)
        runOnMain {
            rt.webExtensionController.update(ext).accept({ updated ->
                if (updated != null) {
                    extensionObjects[updated.id] = updated
                    wireExtensionDelegates(updated)
                }
                refreshInstalled(rt)
                onDone(true)
            }, { onDone(false) })
        }
    }

    fun uninstall(id: String, onDone: (Boolean) -> Unit = {}) {
        val rt = runtimeRef ?: return onDone(false)
        val ext = extensionObjects[id] ?: return onDone(false)
        runOnMain {
            rt.webExtensionController.uninstall(ext).accept({
                extensionObjects.remove(id)
                actions.remove(id)
                refreshInstalled(rt)
                onDone(true)
            }, { onDone(false) })
        }
    }

    fun triggerAction(id: String): Boolean {
        val action = actions[id] ?: return false
        runOnMain {
            try {
                action.click()
            } catch (_: Throwable) {}
        }
        return true
    }

    fun openExtensionActionOrOptions(id: String): Boolean {
        val action = actions[id]
        if (action != null) {
            runOnMain {
                try {
                    action.click()
                } catch (_: Throwable) {}
            }
            return true
        }
        val optionsUrl = extensionObjects[id]?.metaData?.optionsPageUrl?.takeIf { it.isNotBlank() }
        if (optionsUrl != null) {
            val opener = tabOpener ?: return false
            runOnMain { opener(optionsUrl) }
            return true
        }
        return false
    }

    fun updateActiveSession(session: GeckoSession, active: Boolean) {
        runOnMain {
            try {
                runtimeRef?.webExtensionController?.setTabActive(session, active)
            } catch (_: Exception) {}
        }
    }

    private fun wireExtensionDelegates(ext: WebExtension) {
        ext.setTabDelegate(object : WebExtension.TabDelegate {
            override fun onNewTab(
                source: WebExtension,
                createDetails: WebExtension.CreateTabDetails
            ): GeckoResult<GeckoSession> {
                val res = GeckoResult<GeckoSession>()
                runOnMain {
                    val active = createDetails.active != false
                    val session = sessionCreator?.invoke(active, createDetails.url)
                    res.complete(session)
                }
                return res
            }

            override fun onOpenOptionsPage(source: WebExtension) {
                val optionsUrl = source.metaData.optionsPageUrl?.takeIf { it.isNotBlank() } ?: return
                runOnMain {
                    tabOpener?.invoke(optionsUrl)
                }
            }
        })

        ext.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(
                extension: WebExtension,
                session: GeckoSession?,
                action: WebExtension.Action
            ) {
                actions[extension.id] = action
                publishState(extensionObjects.values.toList())
            }

            override fun onPageAction(
                extension: WebExtension,
                session: GeckoSession?,
                action: WebExtension.Action
            ) {
                actions.putIfAbsent(extension.id, action)
                publishState(extensionObjects.values.toList())
            }

            override fun onOpenPopup(
                extension: WebExtension,
                action: WebExtension.Action
            ): GeckoResult<GeckoSession> {
                val popupSession = GeckoSession()
                runtimeRef?.let { popupSession.open(it) }
                _pendingPopup.value = PendingExtensionPopup(extension, popupSession)
                runOnMain {
                    popupHandler?.invoke(extension, popupSession)
                }
                return GeckoResult.fromValue(popupSession)
            }

            override fun onTogglePopup(
                extension: WebExtension,
                action: WebExtension.Action
            ): GeckoResult<GeckoSession> = onOpenPopup(extension, action)
        })
    }

    private fun publishState(extensions: List<WebExtension>) {
        _installed.value = extensions
            .filter { !it.isBuiltIn }
            .map(::toInfo)
            .sortedBy { it.name.lowercase() }
    }

    private fun toInfo(ext: WebExtension): InstalledExtensionInfo {
        val meta = ext.metaData
        val action = actions[ext.id]
        return InstalledExtensionInfo(
            id = ext.id,
            name = meta.name?.takeIf { it.isNotBlank() } ?: ext.id,
            version = meta.version?.takeIf { it.isNotBlank() } ?: "1.0",
            creator = meta.creatorName?.takeIf { it.isNotBlank() } ?: "Mozilla Add-on",
            description = meta.description.orEmpty(),
            enabled = meta.enabled,
            allowedInPrivate = meta.allowedInPrivateBrowsing,
            hasBrowserAction = action != null && (action.enabled != false),
            actionTitle = action?.title.orEmpty(),
            badgeText = action?.badgeText.orEmpty(),
            optionsUrl = meta.optionsPageUrl
        )
    }
}
