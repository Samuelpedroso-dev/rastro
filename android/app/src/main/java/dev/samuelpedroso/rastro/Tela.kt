package dev.samuelpedroso.rastro

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar

class Tela : Activity() {
    private lateinit var caixa: LinearLayout
    private val dp get() = resources.displayMetrics.density

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val m = (24 * dp).toInt(); setPadding(m, m, m, m) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(caixa) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (b == null) parear(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); parear(i) }
    override fun onResume() { super.onResume(); try { Servico.ligar(this) } catch (_: Exception) { }; desenhar() }

    /** O painel abre rastro://parear com o endereço do banco e o token deste aparelho. */
    private fun parear(i: Intent?) {
        val u = i?.data ?: return
        val url = u.getQueryParameter("u") ?: return
        val chave = u.getQueryParameter("k") ?: return
        val token = u.getQueryParameter("t") ?: return
        val host = Uri.parse(url)
        if (host.scheme != "https" || host.host?.endsWith(".supabase.co") != true) return
        AlertDialog.Builder(this).setTitle("Parear este celular?").setMessage("O tempo de uso dos apps será enviado para\n${host.host}")
            .setPositiveButton("Parear") { _, _ ->
                Rastreio.prefs(this).edit().putString("url", url).putString("chave", chave).putString("token", token).remove("cursor").apply()
                Servico.ligar(this); desenhar()
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun texto(t: String, tam: Float, cor: Int = Color.WHITE) = TextView(this).apply { text = t; textSize = tam; setTextColor(cor); setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt()) }
    private fun botao(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        background = GradientDrawable().apply { setColor(Color.parseColor("#C4403E")); cornerRadius = 28 * dp }
        layoutParams = LinearLayout.LayoutParams(-1, (56 * dp).toInt()).apply { topMargin = (12 * dp).toInt() }
        setOnClickListener { f() }
    }

    private fun desenhar() {
        caixa.removeAllViews()
        val rosa = Color.parseColor("#E2B4B8")
        val ok = Rastreio.permitido(this)
        val par = Rastreio.pareado(this)
        caixa.addView(texto("Rastro", 34f))
        caixa.addView(texto(if (ok && par) "Registrando" else "Faltam passos para começar", 18f, rosa))
        if (!ok) caixa.addView(botao("1. Liberar acesso ao uso") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) })
        if (!par) caixa.addView(botao("2. Abrir o painel e parear") { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://samuelpedroso-dev.github.io/rastro/#aparelhos"))) })
        if (ok) {
            val meia = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
            val (s, a) = Rastreio.ler(this, meia, System.currentTimeMillis())
            val tudo = (if (a != null) s + a else s).groupBy { it.app }.mapValues { e -> e.value.sumOf { it.fim - it.inicio } }.entries.sortedByDescending { it.value }
            caixa.addView(texto("Hoje, ${hm(tudo.sumOf { it.value })}", 24f))
            tudo.take(12).forEach { caixa.addView(texto("${Rastreio.nome(this, it.key)}   ${hm(it.value)}", 17f, rosa)) }
        }
        val envio = Rastreio.prefs(this).getLong("envio", 0)
        if (envio > 0) caixa.addView(texto("Último envio ${DateUtils.getRelativeTimeSpanString(envio)}", 14f, rosa))
        if (ok && par) caixa.addView(botao("Abrir painel") { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://samuelpedroso-dev.github.io/rastro/"))) })
        caixa.addView(botao("Manter ativo em segundo plano") { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) })
    }
    private fun hm(ms: Long): String { val m = ms / 60000; return if (m >= 60) "${m / 60}h ${m % 60}min" else "${m}min" }
}
