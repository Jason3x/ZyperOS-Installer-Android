package io.github.jason3x.zyperflasher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mise à jour de l'appli elle-même depuis les releases GitHub de ce dépôt.
 * L'APK téléchargé est confié à l'installeur d'Android : il ne s'installe par-dessus que s'il est
 * signé avec la même clé que la version installée.
 */
object AppUpdater {
    const val REPO = "Jason3x/ZyperOS-Installer-Android"
    private const val ASSET = "ZyperOSInstaller.apk"

    data class Update(val version: String, val url: String, val size: Long)

    fun currentVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"

    /** La release stable la plus récente, si elle est plus récente que l'appli installée et contient l'APK. */
    suspend fun check(context: Context): Update? = withContext(Dispatchers.IO) {
        val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name").removePrefix("v")
            if (!newer(tag, currentVersion(context))) return@withContext null
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name") == ASSET) return@withContext Update(tag, a.getString("browser_download_url"), a.getLong("size"))
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    /** true si la version [a] est plus récente que [b] (comparaison numérique 1.2.10 > 1.2.9). */
    fun newer(a: String, b: String): Boolean {
        fun parts(v: String) = v.split('.', '-').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    suspend fun download(context: Context, u: Update, progress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "zyper/update").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, ASSET)
        val conn = URL(u.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                FileOutputStream(out).use { o ->
                    val buf = ByteArray(1 shl 16)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); done += n
                        progress(done, u.size)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (u.size > 0 && out.length() != u.size) throw IOException("Incomplete download")
        out
    }

    /**
     * Ouvre l'installeur d'Android. Renvoie false si l'utilisateur doit d'abord autoriser
     * l'appli à installer des applications (l'écran des réglages est alors ouvert).
     */
    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ZyperConfig.FILE_PROVIDER_SUFFIX, apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
