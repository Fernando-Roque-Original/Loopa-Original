package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Agenda de postagens: cada vídeo aprovado agrupado por dia, com o horário em
 * destaque. Tocar num vídeo permite mudar o horário ou o dia da postagem.
 */
class AgendaActivity : Tela() {
    private lateinit var conteudo: LinearLayout
    private val ptBr = Locale("pt", "BR")
    private val formatoHora = DateTimeFormatter.ofPattern("HH:mm", ptBr)
    private val formatoDia = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ptBr)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        conteudo = layout("Agenda", "Quando cada vídeo vai ser postado na Shopee")
    }

    override fun onResume() {
        super.onResume()
        carregar()
    }

    private fun carregar() {
        tarefas.launch {
            val dao = db.dao()
            val cfg = dao.config()
            val fuso = ZoneId.of(cfg?.fuso ?: "America/Bahia")
            val inicioHoje = LocalDate.now(fuso).atStartOfDay(fuso).toInstant().toEpochMilli()
            val itens = dao.agenda(inicioHoje)
            val titulos = itens.associate { it.id to (dao.produto(it.produtoId)?.titulo ?: "Produto #${it.produtoId}") }
            desenhar(itens, titulos, fuso, cfg?.agendaLigada == true, Configuracoes.limiteDiario(this@AgendaActivity))
        }
    }

    private fun desenhar(
        itens: List<PostagemAgendada>,
        titulos: Map<Long, String>,
        fuso: ZoneId,
        ligada: Boolean,
        porDia: Int,
    ) {
        conteudo.removeAllViews()
        val agora = System.currentTimeMillis()
        val comHorario = itens.filter { it.horario != null && it.estado != Estado.APROVADO.name }
        val futuros = comHorario.filter { it.estado != Estado.PUBLICADO.name }
        val semHorario = itens.filter { it.horario == null || it.estado == Estado.APROVADO.name }

        // Resumo: agenda ligada/pausada e a próxima postagem em destaque.
        val topo = conteudo.card()
        topo.badge(
            if (ligada) "🟢 AGENDA LIGADA · $porDia por dia" else "⏸️ AGENDA PAUSADA",
            if (ligada) COR_EMERALD_TEXTO else COR_AMBER_TEXTO,
            if (ligada) COR_EMERALD_FUNDO else COR_AMBER_FUNDO,
        )
        val proximo = futuros.firstOrNull { it.estado == Estado.AGENDADO.name }
        if (proximo != null) {
            val quando = Instant.ofEpochMilli(requireNotNull(proximo.horario)).atZone(fuso)
            topo.texto("Próxima postagem", COR_TEXTO_MUTED, 13f).setPadding(0, dp(10), 0, 0)
            topo.addView(TextView(this).apply {
                text = "${rotuloDia(quando.toLocalDate(), fuso)} às ${formatoHora.format(quando)}"
                textSize = 26f
                typeface = fonteNegrito
                setTextColor(COR_SHOPEE)
            })
            topo.textoMuted("${falta(agora, quando.toInstant().toEpochMilli())} · ${titulos[proximo.id].orEmpty().take(60)}")
        } else {
            topo.texto(
                if (ligada) "Nenhum vídeo com horário marcado ainda." else "A agenda está pausada: nada será postado sozinho.",
                COR_TEXTO_PADRAO,
            ).setPadding(0, dp(10), 0, 0)
        }
        if (!ligada) {
            topo.botaoPrimario("⚡ Ligar agenda agora") { ligarAgenda() }
        }

        topo.botaoSecundario("📦 Postagem em massa · configurar intervalos") {
            startActivity(Intent(this, PostagemMassaActivity::class.java))
        }

        // Um cartão por dia, em ordem.
        val porData = comHorario.groupBy { Instant.ofEpochMilli(requireNotNull(it.horario)).atZone(fuso).toLocalDate() }
        for ((data, doDia) in porData.toSortedMap()) {
            val card = conteudo.card()
            cabecalhoDia(card, data, fuso, doDia.size)
            doDia.forEach { linhaVideo(card, it, titulos[it.id].orEmpty(), fuso) }
        }

        // Aprovados que ainda não ganharam horário.
        if (semHorario.isNotEmpty()) {
            val card = conteudo.card()
            card.tituloSecao("⏳ Esperando horário (${semHorario.size})")
            card.textoMuted(
                if (ligada) "Já aprovados. A Loopa encaixa estes nos próximos horários livres."
                else "Já aprovados, mas só ganham horário com a agenda ligada."
            )
            semHorario.forEach { linhaVideo(card, it, titulos[it.id].orEmpty(), fuso) }
        }

        if (comHorario.isEmpty() && semHorario.isEmpty()) {
            conteudo.card().estadoVazio(
                "📅", "Agenda vazia",
                "Aprove vídeos na aba Vídeos. Com a agenda ligada, cada um aparece aqui com dia e horário.",
            )
        }
        conteudo.card().textoMuted(
            "Toque num vídeo para mudar o horário ou o dia. Mudar a quantidade de postagens por dia redistribui a agenda inteira."
        )
    }

    private fun cabecalhoDia(card: LinearLayout, data: LocalDate, fuso: ZoneId, quantidade: Int) {
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        linha.addView(TextView(this).apply {
            text = rotuloDia(data, fuso)
            textSize = 18f
            typeface = fonteNegrito
            setTextColor(COR_TEXTO_TITULO)
        })
        linha.addView(TextView(this).apply {
            text = "  ${formatoDia.format(data)}"
            textSize = 13f
            setTextColor(COR_TEXTO_MUTED)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        linha.addView(TextView(this).apply {
            text = "$quantidade vídeo${if (quantidade == 1) "" else "s"}"
            textSize = 12f
            typeface = fonteSemi
            setTextColor(COR_SHOPEE_PRESS)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply { setColor(COR_SHOPEE_CLARO); cornerRadius = dp(12).toFloat() }
        })
        card.addView(linha)
    }

    private fun linhaVideo(card: LinearLayout, item: PostagemAgendada, titulo: String, fuso: ZoneId) {
        val publicado = item.estado == Estado.PUBLICADO.name
        val postando = item.estado == Estado.EXECUTANDO.name || item.estado == Estado.AGUARDA_DESBLOQUEIO.name
        val linha = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(if (postando) COR_SHOPEE_CLARO else COR_SUBCARD)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), if (postando) COR_BORDA_SHOPEE else COR_BORDA)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            alpha = if (publicado) 0.6f else 1f
            isClickable = true
            setOnClickListener { opcoes(item, titulo, fuso) }
        }

        // Horário grande à esquerda, o dado mais importante da linha.
        linha.addView(TextView(this).apply {
            text = item.horario?.let { formatoHora.format(Instant.ofEpochMilli(it).atZone(fuso)) } ?: "--:--"
            textSize = 20f
            typeface = fonteNegrito
            setTextColor(if (publicado) COR_EMERALD_TEXTO else COR_SHOPEE)
            layoutParams = LinearLayout.LayoutParams(dp(68), LinearLayout.LayoutParams.WRAP_CONTENT)
        })

        val miniatura = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { setColor(COR_DIVISOR); cornerRadius = dp(6).toFloat() }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(64)).apply { marginEnd = dp(10) }
        }
        linha.addView(miniatura)
        item.videoUri?.takeIf(String::isNotBlank)?.let { uri ->
            tarefas.launch {
                val bmp: Bitmap? = withContext(Dispatchers.IO) {
                    runCatching { contentResolver.loadThumbnail(Uri.parse(uri), Size(dp(80), dp(128)), null) }.getOrNull()
                }
                if (bmp != null) miniatura.setImageBitmap(bmp)
            }
        }

        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textos.addView(TextView(this).apply {
            text = titulo
            textSize = 14f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = fonteMedia
            setTextColor(COR_TEXTO_TITULO)
        })
        val (rotulo, corTexto, corFundo) = when {
            publicado -> Triple("✓ Publicado", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            postando -> Triple("Postando agora", COR_SHOPEE_PRESS, COR_SHOPEE_CLARO)
            item.horario == null || item.estado == Estado.APROVADO.name -> Triple("Sem horário", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            else -> Triple("Agendado", COR_AZUL_TEXTO, COR_AZUL_FUNDO)
        }
        textos.badge(rotulo, corTexto, corFundo)
        linha.addView(textos)
        card.addView(linha)
    }

    private fun opcoes(item: PostagemAgendada, titulo: String, fuso: ZoneId) {
        val podeMover = item.estado == Estado.AGENDADO.name && item.horario != null
        val opcoes = buildList {
            if (podeMover) { add("🕒 Mudar horário"); add("📅 Mudar dia") }
            add("👀 Ver vídeo e detalhes")
        }
        AlertDialog.Builder(this).setTitle(titulo.take(60)).setItems(opcoes.toTypedArray()) { _, i ->
            when (opcoes[i]) {
                "🕒 Mudar horário" -> mudarHorario(item, fuso)
                "📅 Mudar dia" -> mudarDia(item, fuso)
                else -> startActivity(Intent(this, ConferenciaActivity::class.java).putExtra("id", item.id))
            }
        }.setNegativeButton("Fechar", null).show()
    }

    private fun mudarHorario(item: PostagemAgendada, fuso: ZoneId) {
        val atual = Instant.ofEpochMilli(requireNotNull(item.horario)).atZone(fuso)
        TimePickerDialog(this, { _, hora, minuto ->
            salvarHorario(item, atual.withHour(hora).withMinute(minuto).withSecond(0).withNano(0))
        }, atual.hour, atual.minute, true).show()
    }

    private fun mudarDia(item: PostagemAgendada, fuso: ZoneId) {
        val atual = Instant.ofEpochMilli(requireNotNull(item.horario)).atZone(fuso)
        DatePickerDialog(this, { _, ano, mes, dia ->
            salvarHorario(item, atual.withYear(ano).withMonth(mes + 1).withDayOfMonth(dia))
        }, atual.year, atual.monthValue - 1, atual.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 1_000
        }.show()
    }

    private fun salvarHorario(item: PostagemAgendada, novo: ZonedDateTime) {
        val ms = novo.toInstant().toEpochMilli()
        if (ms <= System.currentTimeMillis() + 60_000) {
            aviso("Escolha um horário daqui a pelo menos 1 minuto.")
            return
        }
        tarefas.launch {
            val ok = withContext(Dispatchers.IO) {
                db.dao().moverHorario(item.id, ms, System.currentTimeMillis()) == 1
            }
            if (ok) {
                FilaLocal.atualizarAlarme(this@AgendaActivity)
                ResumoAgenda.atualizar(this@AgendaActivity)
                aviso("Remarcado para ${rotuloDia(novo.toLocalDate(), novo.zone).lowercase(ptBr)} às ${formatoHora.format(novo)}.")
            } else {
                aviso("Este vídeo mudou de estado. A agenda foi atualizada.")
            }
            carregar()
        }
    }

    private fun ligarAgenda() {
        tarefas.launch {
            val cfg = db.dao().config() ?: return@launch
            if (!cfg.setupCompleto) { aviso("Conclua a configuração inicial antes de ligar a agenda."); return@launch }
            db.dao().salvarConfig(cfg.copy(agendaLigada = true))
            FilaLocal.distribuir(this@AgendaActivity)
            aviso("Agenda ligada. Os vídeos aprovados ganharam horário.")
            carregar()
        }
    }

    private fun rotuloDia(data: LocalDate, fuso: ZoneId): String {
        val hoje = LocalDate.now(fuso)
        return when (ChronoUnit.DAYS.between(hoje, data)) {
            0L -> "Hoje"
            1L -> "Amanhã"
            else -> data.format(DateTimeFormatter.ofPattern("EEEE", ptBr)).replaceFirstChar { it.titlecase(ptBr) }
        }
    }

    private fun falta(agora: Long, quando: Long): String {
        val min = ((quando - agora) / 60_000).coerceAtLeast(0)
        return when {
            min < 1 -> "agora"
            min < 60 -> "em $min min"
            min < 24 * 60 -> "em ${min / 60}h${(min % 60).toString().padStart(2, '0')}"
            else -> "em ${min / (24 * 60)} dia(s)"
        }
    }
}
