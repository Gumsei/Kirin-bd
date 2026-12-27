package com.raman.coverflix.cs

import android.content.Context
import android.util.Log
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.raman.coverflix.data.CsPlugin
import com.raman.coverflix.data.Http
import dalvik.system.PathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Collections

/** One installed plugin file, as saved on disk (file name = "<internalName>@<version>@<repoTag>.cs3"). */
data class CsInstalled(val internalName: String, val version: Int, val repoTag: String, val file: File) {
    val fileId: String get() = file.nameWithoutExtension
}

/**
 * Runs CloudStream `.cs3` plugins inside Reikai: downloads them from a repository, DexClassLoads them against the
 * bundled CloudStream library and exposes the sources (MainAPI) they register. Every plugin call is isolated so a
 * broken plugin can never take the app down.
 */
class CsHost private constructor(private val app: Context) {
    private val dir: File by lazy { File(app.filesDir, "cs3").apply { mkdirs() } }
    private val loaded = Collections.synchronizedSet(HashSet<String>())
    private val pluginsByFile = Collections.synchronizedMap(HashMap<String, Plugin>())
    private val pristineClient by lazy { com.lagradost.cloudstream3.app.baseClient }

    init {
        com.lagradost.cloudstream3.CloudStreamApp.setContext(app)
        // The library's WebViewResolver (used by some extractors) reads its context from here.
        runCatching { com.lagradost.api.setContext(java.lang.ref.WeakReference<Any>(app)) }
        runCatching { com.lagradost.cloudstream3.ui.settings.Globals.resolveFrom(app) }
        // NiceHttp ships without a cookie jar; share the WebView's so Cloudflare clearances persist across requests.
        runCatching {
            com.lagradost.cloudstream3.app.baseClient = pristineClient.newBuilder()
                .cookieJar(WebkitCookieJar())
                .addInterceptor(RequestTrail.interceptor)
                .addInterceptor(BrowserFallback.interceptor)
                .addNetworkInterceptor(CfClearance.interceptor)
                .build()
        }.onFailure { Log.w(TAG, "couldn't install the shared client", it) }
    }

    fun tag(repoUrl: String): String = Integer.toHexString(repoUrl.lowercase().hashCode())

    /** Every .cs3 on disk. */
    fun installed(): List<CsInstalled> = listInstalled(app)

    fun isInstalled(plugin: CsPlugin, repoUrl: String): Boolean =
        installed().any { it.internalName == plugin.internalName && it.repoTag == tag(repoUrl) }

    fun installedVersion(plugin: CsPlugin, repoUrl: String): Int? =
        installed().firstOrNull { it.internalName == plugin.internalName && it.repoTag == tag(repoUrl) }?.version

    /** Download (or update) [plugin] from [repoUrl] and load it. Returns the number of sources it registered. */
    suspend fun install(plugin: CsPlugin, repoUrl: String): Int = withContext(Dispatchers.IO) {
        val name = plugin.internalName.ifBlank { plugin.name }
        // Drop older versions of the same plugin from the same repo first.
        installed().filter { it.internalName == name && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
        val f = File(dir, "$name@${plugin.version}@${tag(repoUrl)}.cs3")
        Http.download(plugin.url, f)
        val before = APIHolder.allProviders.count { it.sourcePlugin == f.nameWithoutExtension }
        if (!load(f)) {
            f.delete()
            throw IllegalStateException("${plugin.name} couldn’t be loaded (it may need a newer KIRIN)")
        }
        APIHolder.allProviders.count { it.sourcePlugin == f.nameWithoutExtension } - before
    }

    fun uninstall(plugin: CsPlugin, repoUrl: String) {
        val name = plugin.internalName.ifBlank { plugin.name }
        installed().filter { it.internalName == name && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
    }

    /** Remove every plugin that came from [repoUrl]. */
    fun uninstallRepo(repoUrl: String) = installed().filter { it.repoTag == tag(repoUrl) }.forEach { remove(it) }

    private fun remove(i: CsInstalled) {
        val providers = APIHolder.allProviders
        synchronized(providers) {
            providers.filter { it.sourcePlugin == i.fileId }.forEach { api ->
                providers.remove(api)
                runCatching { APIHolder.removePluginMapping(api) }
            }
        }
        loaded.remove(i.file.absolutePath)
        pluginsByFile.remove(i.fileId)
        runCatching { i.file.setWritable(true); i.file.delete() }
    }

    @Volatile private var startupDone = false

    /** Load every installed plugin once per process (idempotent, safe to call from anywhere). */
    suspend fun ensureLoaded() {
        if (startupDone) return
        withContext(Dispatchers.IO) {
            synchronized(this@CsHost) {
                if (startupDone) return@withContext
                installed().forEach { load(it.file) }
                runCatching {
                    com.lagradost.cloudstream3.MainActivity.mainPluginsLoadedEvent(true)
                    com.lagradost.cloudstream3.MainActivity.afterPluginsLoadedEvent(true)
                    com.lagradost.cloudstream3.MainActivity.afterRepositoryLoadedEvent(true)
                }
                startupDone = true
            }
        }
    }

    /** PathClassLoader -> manifest.json -> instantiate -> load(). */
    private fun load(file: File): Boolean {
        if (loaded.contains(file.absolutePath)) return true
        return try {
            // Android 8+ refuses to load code from a file the app can still write to.
            if (file.canWrite()) file.setReadOnly()
            val loader = PathClassLoader(file.absolutePath, app.classLoader)
            val manifest = JSONObject(
                loader.getResourceAsStream("manifest.json")?.bufferedReader()?.use { it.readText() } ?: return false
            )
            val className = manifest.optString("pluginClassName")
            if (className.isEmpty()) return false
            // Plugins that wrap Aniyomi boot a second dependency-injection stack that clashes with the host.
            if (className.contains("aniyomi", true) || manifest.optString("name").contains("aniyomi", true)) return false
            val instance = loader.loadClass(className).getDeclaredConstructor().newInstance() as BasePlugin
            val fileId = file.nameWithoutExtension
            instance.filename = fileId
            if (instance is Plugin && manifest.optBoolean("requiresResources")) instance.resources = resourcesFor(file)
            // Some plugins hard-cast the load context to an Activity for their settings UI. That throws only AFTER the
            // sources are registered, so a throw with registered sources still counts as a successful load.
            val err = runCatching { if (instance is Plugin) instance.load(app) else instance.load() }.exceptionOrNull()
            val registered = APIHolder.allProviders.any { it.sourcePlugin == fileId }
            if (err != null && !registered) throw err
            loaded.add(file.absolutePath)
            if (instance is Plugin) pluginsByFile[fileId] = instance
            true
        } catch (t: Throwable) {
            Log.w(TAG, "load failed for ${file.name}: ${t.message}")
            false
        }
    }

    private fun resourcesFor(file: File): android.content.res.Resources {
        val assets = android.content.res.AssetManager::class.java.getDeclaredConstructor().newInstance()
        android.content.res.AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, file.absolutePath)
        return android.content.res.Resources(assets, app.resources.displayMetrics, app.resources.configuration)
    }

    /** Sources registered by installed plugins. */
    fun apis(): List<MainAPI> = synchronized(APIHolder.allProviders) { APIHolder.allProviders.toList() }

    companion object {
        const val TAG = "CloudStream"

        /** Installed plugin files, read straight from disk so the UI can count them without starting the plugin runtime. */
        fun listInstalled(context: Context): List<CsInstalled> =
            File(context.applicationContext.filesDir, "cs3").listFiles()?.filter { it.isFile && it.extension == "cs3" }?.mapNotNull { f ->
                val p = f.nameWithoutExtension.split('@')
                if (p.size < 3) null else CsInstalled(p[0], p[1].toIntOrNull() ?: 0, p[2], f)
            }.orEmpty()

        @Volatile private var inst: CsHost? = null
        fun get(context: Context): CsHost = inst ?: synchronized(this) { inst ?: CsHost(context.applicationContext).also { inst = it } }
    }
}
