package dev.samuelpedroso.rastro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import java.time.LocalDate

class Servico : Service() {
    private lateinit var fio: HandlerThread
    private lateinit var mao: Handler
    private val nm by lazy { getSystemService(NotificationManager::class.java) }
    private var telaApagadaEnviada = false
    private val passo = object : Runnable {
        override fun run() {
            val ligada = getSystemService(PowerManager::class.java).isInteractive
            if (ligada || !telaApagadaEnviada) try { avisar(Rastreio.sincronizar(this@Servico)); telaApagadaEnviada = !ligada } catch (_: Exception) { }
            mao.postDelayed(this, if (ligada) 15_000 else 60_000)
        }
    }

    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        nm.createNotificationChannel(NotificationChannel("rastro", "Rastreio ativo", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel("limite", "Limites", NotificationManager.IMPORTANCE_HIGH))
        val n = base("rastro").setContentTitle("Rastro ativo").setContentText("Registrando o seu tempo de uso").setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        fio = HandlerThread("rastro").also { it.start() }
        mao = Handler(fio.looper).also { it.post(passo) }
    }
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onDestroy() { mao.removeCallbacksAndMessages(null); fio.quitSafely(); super.onDestroy() }

    private fun base(canal: String) = Notification.Builder(this, canal).setSmallIcon(R.drawable.icone)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, Tela::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun avisar(a: org.json.JSONArray) {
        val p = Rastreio.prefs(this)
        for (k in 0 until a.length()) {
            val m = a.getJSONObject(k)
            val alvo = m.getString("alvo")
            val dia = LocalDate.now().toString()
            if (p.getString("aviso $alvo", "") == dia) continue
            p.edit().putString("aviso $alvo", dia).apply()
            val nome = if (alvo == "ia") "IA" else alvo
            nm.notify(alvo.hashCode(), base("limite").setContentTitle("Limite de $nome atingido").setContentText("${m.getInt("minutos")} min hoje. O limite era ${m.getInt("limite")}.").setAutoCancel(true).build())
        }
    }

    companion object {
        fun ligar(c: Context) { if (Rastreio.pareado(c) && Rastreio.permitido(c)) c.startForegroundService(Intent(c, Servico::class.java)) }
    }
}

class Inicio : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { try { Servico.ligar(c) } catch (_: Exception) { } }
}
