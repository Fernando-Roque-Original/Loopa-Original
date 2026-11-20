package br.fabricaafiliados.autonomo

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Pacote por anúncio: referência, prompts e importação explícita de cada cena. */
class FlowActivity : Tela() {
    private var id = 0L
    private var cenaPendente = -1
    private var versaoPendente = 0L
    private var ocupado = false
    private lateinit var raiz: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0)
        cenaPendente = savedInstanceState?.getInt("cena", -1) ?: -1
        versaoPendente = savedInstanceState?.getLong("versao", 0) ?: 0
        raiz = layout("Google Flow no celular", "Duas cenas do mesmo produto → montagem → sua aprovação")
    }
    override fun onResume() { super.onResume(); if (!ocupado) desenhar() }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("cena", cenaPendente); outState.putLong("versao", versaoPendente)
        super.onSaveInstanceState(outState)
    }
    private fun desenhar() {
        tarefas.launch {
            val item = db.dao().postagem(id)
            if (item == null || item.estado == Estado.CANCELADO.name) { aviso("Postagem removida."); finish(); return@launch }
            val produto = db.dao().produto(item.produtoId)
            val pacote = withContext(Dispatchers.IO) { FlowRepositorio.carregar(this@FlowActivity, id) }
            raiz.removeAllViews()
            raiz.tituloSecao(produto?.titulo ?: "Anúncio #$id")
            if (item.estado == Estado.PRONTO.name) {
                raiz.texto("Vídeo montado. Confira antes de aprovar.")
                raiz.botaoPrimario("Conferir vídeo") { startActivity(Intent(this@FlowActivity, ConferenciaActivity::class.java).putExtra("id", id)); finish() }
                return@launch
            }
            if (item.estado == Estado.MONTANDO_FLOW.name) { raiz.texto("Montagem em andamento. O app avisará quando terminar."); return@launch }
            if (pacote == null || item.estado != Estado.AGUARDANDO_FLOW.name) {
                raiz.texto("O pacote ainda não está pronto. Volte à fila e aguarde a preparação."); return@launch
            }
            val foto = FotosBase.Conjunto.de(item.fotosBase).usadas.firstOrNull()?.let(::File)
            val card = raiz.card()
            card.tituloSecao("1. Foto real do anúncio")
            if (foto?.isFile == true) {
                card.addView(ImageView(this@FlowActivity).apply {
                    setImageBitmap(BitmapFactory.decodeFile(foto.path)); adjustViewBounds = true
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(200))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })
                card.botaoSecundario("Salvar foto para usar no Flow") {
                    tarefas.launch {
                        try {
                            withContext(Dispatchers.IO) { FlowRepositorio.exportarFoto(this@FlowActivity, id, foto) }
                            aviso("Foto no álbum FAB-FLOW-$id da galeria.")
                        } catch (e: Exception) { aviso(e.message.orEmpty()) }
                    }
                }
            }
            raiz.texto("No Flow: selecione Vídeo, anexe a foto do álbum FAB-FLOW-$id e escolha vertical 9:16, uma saída e 8 segundos. Gere e baixe cada cena. Importe abaixo o clipe correspondente.")
            for (i in 0..1) {
                val cena = raiz.card(); val existe = FlowRepositorio.clipe(this@FlowActivity, id, i).isFile
                cena.tituloSecao("Cena ${i + 1} de 2 · ${if (existe) "clipe importado" else "aguardando clipe"}")
                cena.texto(if (i == 0) "Demonstração da utilidade do produto e gancho visual."
                    else "Detalhe do mesmo produto em uso e resultado final.", tamanhoSp = 14f)
                cena.botaoSecundario("Ver prompt da cena ${i + 1}") {
                    AlertDialog.Builder(this@FlowActivity).setTitle("Prompt da cena ${i + 1}")
                        .setMessage(pacote.prompts[i]).setNegativeButton("Fechar", null)
                        .setPositiveButton("Copiar") { _, _ ->
                            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Prompt Flow", pacote.prompts[i]))
                            aviso("Prompt copiado.")
                        }.show()
                }
                cena.botaoPrimario("Preparar cena ${i + 1} no Google Flow") {
                    tarefas.launch {
                        try {
                            if (foto?.isFile == true) withContext(Dispatchers.IO) { FlowRepositorio.exportarFoto(this@FlowActivity, id, foto) }
                            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cena ${i + 1} Flow", pacote.prompts[i]))
                            val abrir = packageManager.getLaunchIntentForPackage(FlowRepositorio.PACOTE_GOOGLE)
                            if (abrir != null) {
                                startActivity(abrir)
                                ShopeeAutoPosterService.instancia?.preencherPromptFlow(pacote.prompts[i])
                            } else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://labs.google/fx/tools/flow")))
                            aviso("Prompt copiado. No Flow, anexe a foto, confira 9:16 e gere a cena ${i + 1}.")
                        } catch (e: Exception) { aviso("Não foi possível abrir o Flow: ${e.message}") }
                    }
                }
                cena.botaoSecundario(if (existe) "Trocar clipe da cena ${i + 1}" else "Importar clipe da cena ${i + 1}") {
                    cenaPendente = i; versaoPendente = pacote.versao
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE), 701)
                }
            }
            if (!item.detalhe.isNullOrBlank()) raiz.textoMuted(item.detalhe)
            raiz.botaoPrimario("Montar vídeo e enviar para conferência") {
                try { FlowRepositorio.montar(this@FlowActivity, id); aviso("Montagem iniciada."); finish() }
                catch (e: Exception) { aviso(e.message.orEmpty()) }
            }
        }
    }
    @Deprecated("Callback Android compatível com minSdk 30")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 701 || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val cena = cenaPendente; val versao = versaoPendente
        if (cena !in 0..1) { aviso("Escolha novamente a cena."); return }
        ocupado = true
        tarefas.launch {
            try {
                val pacote = withContext(Dispatchers.IO) { FlowRepositorio.carregar(this@FlowActivity, id) }
                    ?: error("Pacote não encontrado.")
                check(pacote.versao == versao) { "Pacote substituído. Escolha a cena novamente." }
                FlowRepositorio.importar(this@FlowActivity, pacote, cena, uri)
                aviso("Clipe da cena ${cena + 1} importado.")
            } catch (e: Exception) { aviso("Não foi possível importar: ${e.message}") }
            finally { ocupado = false; cenaPendente = -1; desenhar() }
        }
    }
}
