package br.fabricaafiliados.autonomo

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat

internal object ConclusaoVideo {
    fun podeAbrir(estado: String?, video: String?, aprovadaEm: Long?, telaLivre: Boolean,
                  ocupado: Boolean, pacoteVisivel: String?): Boolean =
        estado == Estado.PRONTO.name && !video.isNullOrBlank() && aprovadaEm == null && telaLivre && !ocupado &&
            pacoteVisivel in setOf(GeminiAutomatico.PACOTE, FlowRepositorio.PACOTE_GOOGLE)

    fun intent(c: Context, id: Long) = Intent(c, ConferenciaActivity::class.java)
        .setData(Uri.parse("fabrica://conferencia/$id"))
        .putExtra("id", id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun notificar(c: Context, id: Long, motor: String, noturno: Boolean = false) {
        c.getSharedPreferences("shopee_roi_motores", Context.MODE_PRIVATE).edit().putString(id.toString(), motor).apply()
        FilaLocal.canais(c)
        if (noturno) ModoNoturno.canal(c)
        val abrir = PendingIntent.getActivity(c, 0, intent(c, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, if (noturno) ModoNoturno.CANAL else FilaLocal.CH_CANAL)
            .setContentTitle("Vídeo pronto para conferir")
            .setContentText("${OrdemGeracao.nome(motor)} · anúncio #$id. Toque para assistir e aprovar.")
            .setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(abrir).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(8201, n)
    }
}
