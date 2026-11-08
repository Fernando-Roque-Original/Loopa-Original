package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import kotlinx.coroutines.launch
import java.io.File

/**
 * Conferencia antes da automacao.
 *
 * O operador compara o video com as fotografias que o originaram e decide:
 * aprovar (entra na grade de horarios), reprovar (descartar, regenerar ou trocar
 * a base) ou publicar agora, fora da grade.
 */
class ConferenciaActivity : Tela() {
    private lateinit var corpo: LinearLayout
    private lateinit var fotos: LinearLayout
    private lateinit var acoes: LinearLayout
    private lateinit var legenda: TextView

    private var id = 0L
    private var item: PostagemAgendada? = null
    private var produto: Produto? = null
    private var player: MediaPlayer? = null
    private var video: VideoView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0L)
        val raiz = layout("Conferência do vídeo")
        raiz.texto("Compare o vídeo com as fotos de base antes de enviar para a automação.")
        corpo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(raiz::addView)
        raiz.texto("Fotos que geraram o vídeo")
        fotos = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also(raiz::addView)
        legenda = raiz.texto("")
        acoes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(raiz::addView)
    }

    override fun onResume() {
        super.onResume()
        tarefas.launch {
            val dao = db.dao()
            val atual = dao.postagem(id)
            if (atual == null) { aviso("Postagem não encontrada."); finish(); return@launch }
            item = atual
            produto = dao.produto(atual.produtoId)
            desenhar(atual)
        }
    }

    private fun desenhar(atual: PostagemAgendada) {
        val p = produto
        corpo.removeAllViews()
        corpo.texto(p?.titulo ?: p?.origem ?: "Anúncio sem título")
        corpo.texto("Estado: ${atual.estado}")

        val caminhoVideo = File(Uri.parse(atual.videoUri).path.orEmpty())
        if (atual.videoUri != null && caminhoVideo.isFile) {
            val vv = VideoView(this).apply {
                setVideoPath(caminhoVideo.path)
                setMediaController(MediaController(this@ConferenciaActivity).also { it.setAnchorView(this) })
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.density * 260).toInt())
            }
            video = vv
            corpo.addView(vv)
            vv.setOnPreparedListener { mp ->
                player = mp
                mp.isLooping = true
            }
            vv.start()
        } else {
            corpo.texto("O arquivo do vídeo não está mais disponível no aparelho.")
        }

        val base = FotosBase.Conjunto.de(atual.fotosBase)
        fotos.removeAllViews()
        if (base.usadas.isEmpty()) {
            fotos.texto("As fotos desta produção não foram preservadas (gerada por uma versão anterior).")
        } else {
            for (caminho in base.usadas) {
                val f = File(caminho)
                if (!f.isFile) continue
                fotos.addView(ImageView(this).apply {
                    val bmp = BitmapFactory.decodeFile(caminho)
                    setImageBitmap(bmp)
                    layoutParams = LinearLayout.LayoutParams(
                        (resources.displayMetrics.density * 110).toInt(),
                        (resources.displayMetrics.density * 195).toInt()).apply { marginEnd = 12 }
                    setOnClickListener { ampliar(caminho) }
                })
            }
        }

        legenda.text = "Legenda (${atual.legenda?.length ?: 0} caracteres)\n${atual.legenda.orEmpty()}"

        acoes.removeAllViews()
        val aprovavel = atual.estado == Estado.PRONTO.name
        if (aprovavel) {
            acoes.botao("Aprovar e enviar para a automação") { aprovar() }
            acoes.botao("Reprovar") { reprovar(base) }
        } else {
            acoes.texto("Esta postagem já saiu da conferência. Estado atual: ${atual.estado}.")
        }
        if (atual.estado !in listOf(Estado.PUBLICADO.name, Estado.DESCARTADO.name)) {
            acoes.botao("Postar agora, fora da grade") { publicarAgora() }
        }
        acoes.botao("Copiar legenda") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Legenda Shopee", atual.legenda.orEmpty()))
            aviso("Legenda copiada.")
        }
        if (atual.estado == Estado.CONFERIR_PUBLICACAO.name) {
            acoes.botao("Confirmar que publiquei na Shopee") { confirmarPublicacao(atual) }
        }
    }

    private fun ampliar(caminho: String) {
        val img = ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeFile(caminho))
            adjustViewBounds = true
        }
        AlertDialog.Builder(this).setTitle("Foto de base").setView(img)
            .setPositiveButton("Fechar", null).show()
    }

    private fun aprovar() {
        tarefas.launch {
            val dao = db.dao()
            if (dao.aprovar(id, System.currentTimeMillis()) == 1) {
                FilaLocal.distribuir(this@ConferenciaActivity)
                aviso("Aprovado. O vídeo entra na próxima grade de horários.")
                finish()
            } else aviso("A postagem mudou de estado. Abra novamente.")
        }
    }

    private fun reprovar(base: FotosBase.Conjunto) {
        val outras = base.aprovadas.filter { it !in base.usadas && FotosBase.existe(it) }
        val opcoes = mutableListOf("Gerar outro vídeo com as mesmas fotos")
        if (outras.isNotEmpty()) opcoes += "Usar outra foto aprovada como base (${outras.size} disponíveis)"
        opcoes += "Descartar o vídeo e a postagem"
        AlertDialog.Builder(this).setTitle("Reprovar").setItems(opcoes.toTypedArray()) { _, i ->
            when (opcoes[i]) {
                "Descartar o vídeo e a postagem" -> descartar()
                "Gerar outro vídeo com as mesmas fotos" -> regenerar(base.aprovadas)
                else -> escolherOutraBase(base, outras)
            }
        }.show()
    }

    private fun escolherOutraBase(base: FotosBase.Conjunto, outras: List<String>) {
        val nomes = outras.map { File(it).name }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Escolha a nova base").setItems(nomes) { _, i ->
            val nova = outras[i]
            val reordenadas = listOf(nova) + base.usadas.filter { it != nova }
            tarefas.launch {
                db.dao().trocarFotosBase(id, FotosBase.Conjunto(base.aprovadas, reordenadas).toJson(),
                    System.currentTimeMillis())
                regenerar(base.aprovadas)
            }
        }.show()
    }

    private fun regenerar(aprovadas: List<String>) {
        tarefas.launch {
            val dao = db.dao()
            val motivo = "Regeneração pedida na conferência."
            if (dao.descartar(id, motivo, System.currentTimeMillis()) != 1) {
                aviso("A postagem mudou de estado. Abra novamente."); return@launch
            }
            val recebida = db.receber(requireNotNull(produto).origem)
            FilaLocal.preparar(this@ConferenciaActivity, recebida.id)
            aviso("Gerando um novo vídeo para o mesmo anúncio.")
            finish()
        }
    }

    private fun descartar() {
        AlertDialog.Builder(this).setTitle("Descartar")
            .setMessage("O vídeo e a postagem serão descartados. O anúncio pode ser compartilhado de novo depois.")
            .setNegativeButton("Voltar", null)
            .setPositiveButton("Descartar") { _, _ ->
                tarefas.launch {
                    val dao = db.dao()
                    if (dao.descartar(id, "Reprovado na conferência.", System.currentTimeMillis()) == 1) {
                        FotosBase.limpar(this@ConferenciaActivity, id)
                        ResumoAgenda.atualizar(this@ConferenciaActivity)
                        aviso("Descartado.")
                        finish()
                    } else aviso("A postagem mudou de estado.")
                }
            }.show()
    }

    private fun publicarAgora() {
        val servico = ShopeeAutoPosterService.instancia
        val macro = Configuracoes.macroDePublicacao(this)
        if (servico == null || macro == null) {
            AlertDialog.Builder(this).setTitle("Publicar agora")
                .setMessage(if (macro == null)
                    "Nenhuma macro de publicação foi escolhida. Abra o painel e selecione a macro que publica na Shopee."
                else "A acessibilidade está desativada. Ative o serviço da Fábrica nas configurações do Android.")
                .setPositiveButton("Entendi", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Publicar agora")
            .setMessage("A macro vai publicar imediatamente, fora da grade de horários.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Publicar") { _, _ ->
                tarefas.launch {
                    when (Publicacao.executar(this@ConferenciaActivity, id, System.currentTimeMillis())) {
                        Publicacao.Resultado.EXECUTADA -> { aviso("Macro iniciada."); finish() }
                        Publicacao.Resultado.SEM_MACRO -> aviso("Sem macro ou sem acessibilidade.")
                        Publicacao.Resultado.FALHOU -> aviso("Não foi possível iniciar a publicação.")
                    }
                }
            }.show()
    }

    private fun confirmarPublicacao(atual: PostagemAgendada) {
        AlertDialog.Builder(this).setTitle("Confirme o vídeo e o carrinho na Shopee")
            .setMessage("Confirme depois de ver o vídeo publicado com o produto correto no carrinho laranja.")
            .setNegativeButton("Ainda não publiquei") { _, _ ->
                tarefas.launch {
                    db.dao().registrarPublicacao(id, false, "O operador indicou que ainda não publicou.",
                        System.currentTimeMillis())
                    aviso("Marcado como não publicado. A postagem continua pendente.")
                    finish()
                }
            }
            .setPositiveButton("Confirmei") { _, _ ->
                tarefas.launch {
                    db.dao().registrarPublicacao(id, true, "Confirmado pelo operador.", System.currentTimeMillis())
                    FilaLocal.atualizarAlarme(this@ConferenciaActivity)
                    ResumoAgenda.atualizar(this@ConferenciaActivity)
                    aviso("Publicação registrada.")
                    finish()
                }
            }.show()
    }

    override fun onPause() {
        super.onPause()
        video?.stopPlayback()
        player?.release()
        player = null
        video = null
    }
}
