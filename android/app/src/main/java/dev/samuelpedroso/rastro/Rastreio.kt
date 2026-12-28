package dev.samuelpedroso.rastro

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Sessao(val app: String, val inicio: Long, val fim: Long)

/** Lê o histórico de uso do próprio Android e envia ao banco. Não lê tela, texto nem notificações. */
object Rastreio {
    private const val SEMANA = 7 * 86_400_000L
    fun prefs(c: Context) = c.getSharedPreferences("rastro", Context.MODE_PRIVATE)!!
    fun pareado(c: Context) = prefs(c).getString("token", null) != null

    fun permitido(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }

    private fun ignorados(c: Context): Set<String> {
        val casa = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        return casa.map { it.activityInfo.packageName }.toSet() + setOf("com.android.systemui", "android", c.packageName) - setOf("com.android.settings")
    }

    /** Transforma os eventos em sessões. A última fica aberta se o app ainda está na frente. */
    fun ler(c: Context, de: Long, ate: Long): Pair<List<Sessao>, Sessao?> {
        val ev = c.getSystemService(UsageStatsManager::class.java).queryEvents(de, ate)
        val fora = ignorados(c)
        val prontas = ArrayList<Sessao>()
        var app: String? = null
        var tela: String? = null
        var inicio = 0L
        fun fechar(t: Long) {
            val a = app ?: return
            app = null
            if (t - inicio < 1000) return
            val u = prontas.lastOrNull()
            if (u != null && u.app == a && inicio - u.fim < 3000) prontas[prontas.size - 1] = u.copy(fim = t) else prontas += Sessao(a, inicio, t)
        }
        val e = UsageEvents.Event()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    tela = e.className
                    if (e.packageName != app) {
                        fechar(e.timeStamp)
                        if (e.packageName !in fora) { app = e.packageName; inicio = e.timeStamp }
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> if (e.packageName == app && e.className == tela) fechar(e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN, UsageEvents.Event.DEVICE_SHUTDOWN -> fechar(e.timeStamp)
            }
        }
        val a = app ?: return prontas to null
        val u = prontas.lastOrNull()
        if (u != null && u.app == a && inicio - u.fim < 3000) { prontas.removeAt(prontas.size - 1); return prontas to Sessao(a, u.inicio, ate) }
        return prontas to Sessao(a, inicio, ate)
    }

    fun nome(c: Context, app: String): String = try {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(app, 0)).toString()
    } catch (_: Exception) { app }

    private fun categoria(c: Context, app: String): String = when {
        app in setOf("com.anthropic.claude", "com.openai.chatgpt", "ai.x.grok", "com.google.android.apps.bard", "com.facebook.aura", "com.deepseek.chat", "ai.perplexity.app.android", "com.microsoft.copilot") -> "ia"
        app in setOf("com.miHoYo.GenshinImpact", "com.mojang.minecraftpe", "zombie.survival.craft.z", "com.igg.android.lordsmobile", "com.ea.game.simcitymobile_row", "com.chess", "io.supercent.weaponrpg", "com.roblox.client") -> "jogos"
        app in setOf("com.instagram.android", "com.instagram.barcelona", "com.whatsapp", "com.google.android.youtube", "com.pinterest", "com.linkedin.android", "com.zhiliaoapp.musically", "com.twitter.android", "com.substack.app") -> "redes"
        app in setOf("com.github.android", "com.microsoft.teams", "com.tcx.sipphone14", "com.google.android.gm", "com.termux", "com.canva.editor", "com.google.android.apps.docs", "com.google.android.apps.docs.editors.docs") -> "trabalho"
        else -> try {
            when (c.packageManager.getApplicationInfo(app, 0).category) {
                ApplicationInfo.CATEGORY_GAME -> "jogos"; ApplicationInfo.CATEGORY_SOCIAL -> "redes"; ApplicationInfo.CATEGORY_PRODUCTIVITY -> "trabalho"; else -> "outros"
            }
        } catch (_: Exception) { "outros" }
    }

    /** Envia o que falta. O ponto de partida só avança depois que o banco confirma. */
    @Synchronized
    fun sincronizar(c: Context): JSONArray {
        val p = prefs(c)
        val token = p.getString("token", null) ?: error("Falta parear com o painel")
        if (!permitido(c)) error("Falta liberar o acesso ao uso")
        val ate = System.currentTimeMillis()
        val de = maxOf(p.getLong("cursor", 0L), ate - SEMANA)
        val (prontas, aberta) = ler(c, de, ate)
        var avisos = JSONArray()
        for (lote in prontas.chunked(500).ifEmpty { listOf(emptyList()) }) {
            val linhas = JSONArray()
            for (s in if (aberta != null) lote + aberta else lote)
                linhas.put(JSONObject().put("app", s.app).put("nome", nome(c, s.app)).put("categoria", categoria(c, s.app)).put("inicio", s.inicio).put("fim", s.fim))
            val agora = if (aberta == null) JSONObject() else JSONObject().put("app", aberta.app).put("nome", nome(c, aberta.app)).put("desde", aberta.inicio)
            val corpo = JSONObject().put("token", token).put("sessoes", linhas).put("agora", agora)
            val h = URL(p.getString("url", "") + "/rest/v1/rpc/registrar").openConnection() as HttpURLConnection
            try {
                h.requestMethod = "POST"; h.connectTimeout = 15000; h.readTimeout = 20000; h.doOutput = true
                h.setRequestProperty("apikey", p.getString("chave", "")); h.setRequestProperty("Content-Type", "application/json")
                h.outputStream.use { it.write(corpo.toString().toByteArray()) }
                if (h.responseCode !in 200..299) error("O banco respondeu ${h.responseCode}")
                avisos = JSONObject(h.inputStream.bufferedReader().readText()).optJSONArray("avisos") ?: JSONArray()
            } finally { h.disconnect() }
        }
        // Uma sessão aberta recomeça do próprio início, para crescer a mesma linha no banco.
        p.edit().putLong("cursor", aberta?.inicio ?: prontas.lastOrNull()?.fim?.plus(1) ?: de).putLong("envio", ate).apply()
        return avisos
    }
}
