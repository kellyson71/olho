package br.kr.olho

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Atualização pelas releases do GitHub. O Android só aceita o APK se a assinatura for a mesma do app instalado. */
class Atualiza(c: Context, private val repo: String, private val arquivo: String) {
    private val app = c.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val p = app.getSharedPreferences("atualiza", Context.MODE_PRIVATE)
    private fun abre(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 20000; setRequestProperty("User-Agent", arquivo) }
    private fun numero(s: String) = s.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }.let { n -> List(3) { n.getOrElse(it) { 0 } } }
    private fun maisNova(a: String, b: String): Boolean { val x = numero(a); val y = numero(b); for (i in 0..2) if (x[i] != y[i]) return x[i] > y[i]; return false }

    /** Procura no máximo uma vez por hora, ou já se [agora]. Devolve a versão e o endereço; vazio quando não há. */
    fun procura(agora: Boolean = false, achou: (String, String) -> Unit) {
        if (!agora && System.currentTimeMillis() - p.getLong("vez", 0) < 3_600_000) return
        Thread {
            val r = try {
                val h = abre("https://api.github.com/repos/$repo/releases/latest")
                val j = JSONObject(h.inputStream.use { it.readBytes().decodeToString() }); p.edit().putLong("vez", System.currentTimeMillis()).apply()
                val v = j.getString("tag_name"); val a = j.getJSONArray("assets"); val u = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.getString("name") == arquivo }?.getString("browser_download_url")
                if (u != null && u.startsWith("https://github.com/$repo/") && maisNova(v, BuildConfig.VERSION_NAME)) v to u else "" to ""
            } catch (_: Exception) { "" to "" }
            if (r.first.isNotEmpty() || agora) ui.post { achou(r.first, r.second) }
        }.start()
    }

    fun instala(url: String, diz: (String) -> Unit) = Thread {
        fun fala(s: String) = ui.post { diz(s) }
        try {
            val i = app.packageManager.packageInstaller
            val s = i.openSession(i.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }))
            try {
                val h = abre(url); val total = h.contentLengthLong; var n = 0L; var antes = -10
                h.inputStream.use { e -> s.openWrite("app", 0, total).use { o -> val b = ByteArray(65536); while (true) { val k = e.read(b); if (k < 0) break; o.write(b, 0, k); n += k; val q = if (total > 0) (n * 100 / total).toInt() else 0; if (q >= antes + 10) { antes = q; fala("Baixando $q%") } }; s.fsync(o) } }
                if (total > 0 && n != total) throw java.io.IOException("O download veio incompleto")
                val acao = app.packageName + ".INSTALOU"
                val r = object : BroadcastReceiver() { override fun onReceive(c: Context, x: Intent) {
                    when (x.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val t = x.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); if (t != null) app.startActivity(t.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }
                        PackageInstaller.STATUS_SUCCESS -> diz("Atualizado")
                        else -> diz("Não instalou: " + (x.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelado"))
                    }
                    app.unregisterReceiver(this)
                } }
                if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, IntentFilter(acao), Context.RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(r, IntentFilter(acao))
                fala("Instalando…")
                s.commit(PendingIntent.getBroadcast(app, 0, Intent(acao).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
            } catch (e: Exception) { s.abandon(); throw e }
        } catch (e: Exception) { fala("Não atualizou: ${e.message ?: "sem conexão"}") }
    }.start()
}
