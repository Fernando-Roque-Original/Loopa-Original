package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class PainelActivity : Tela() {
    private lateinit var fila: LinearLayout
    private lateinit var macros: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Fábrica Shopee Autônoma")
        status = raiz.texto("Verificando configuração…")
        raiz.botao("Configuração inicial") {
            startActivity(Intent(this, SetupWizardActivity::class.java).putExtra("editar", true))
        }
        raiz.botao("Ligar ou pausar agenda") { alternarAgenda() }
        raiz.texto("Fila de vídeos")
        fila = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(raiz::addView)
        raiz.texto("Macros gravadas no aparelho")
        raiz.botao("Gravar macro em outro aplicativo") { escolherApp() }
        macros = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(raiz::addView)
        tarefas.launch {
            db.dao().fila().collectLatest { itens ->
                fila.removeAllViews()
                val fuso = ZoneId.of(db.dao().config()?.fuso ?: "America/Bahia")
                if (itens.isEmpty()) fila.texto("Compartilhe um anúncio da Shopee para começar.")
                for (item in itens) {
                    val produto = db.dao().produto(item.produtoId) ?: continue
                    val horario = item.horario?.let { FORMATAR.format(Instant.ofEpochMilli(it).atZone(fuso)) }.orEmpty()
                    fila.texto("${produto.titulo ?: produto.origem}\n${item.estado} $horario\n${item.detalhe.orEmpty()}")
                    if (item.estado == Estado.ERRO.name) fila.botao("Tentar preparar novamente") {
                        tarefas.launch {
                            val mudado = db.dao().mudarEstado(item.id, Estado.ERRO.name, Estado.PENDENTE.name, null, System.currentTimeMillis())
                            if (mudado == 1) FilaLocal.preparar(this@PainelActivity, item.id)
                        }
                    }
                    if (item.videoUri != null && item.estado != Estado.PUBLICADO.name) {
                        fila.botao("Abrir vídeo e anúncio") { abrirPostagem(item, produto) }
                    }
                    if (item.estado == Estado.CONFERIR_PUBLICACAO.name) fila.botao("Confirmar que publiquei na Shopee") {
                        AlertDialog.Builder(this@PainelActivity).setTitle("Confirme o vídeo e o carrinho na Shopee")
                            .setMessage("Confirme depois de ver o vídeo publicado com o produto correto no carrinho laranja.")
                            .setNegativeButton("Voltar", null).setPositiveButton("Confirmei") { _, _ ->
                                tarefas.launch { db.dao().confirmarPublicacao(item.id, System.currentTimeMillis()) }
                            }.show()
                    }
                }
            }
        }
        tarefas.launch {
            db.dao().macros().collectLatest { itens ->
                macros.removeAllViews()
                for (macro in itens) {
                    macros.texto("${macro.nome} · ${macro.pacote}")
                    macros.botao("Executar ${macro.nome}") {
                        if (ShopeeAutoPosterService.instancia?.executarMacro(macro.id) != true)
                            aviso("Ative a acessibilidade ou aguarde a macro atual.")
                    }
                    macros.botao("Editar passos") {
                        startActivity(Intent(this@PainelActivity, MacroEditorActivity::class.java).putExtra("id", macro.id))
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tarefas.launch {
            val cfg = db.dao().config()
            status.text = if (cfg?.setupCompleto == true) "Agenda ${if (cfg.agendaLigada) "ligada" else "pausada"}."
                else "Complete a configuração inicial."
        }
    }

    private fun alternarAgenda() {
        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.setupCompleto != true || Permissoes.faltam(this@PainelActivity, cfg).isNotEmpty()) {
                aviso("Complete a configuração e confira as permissões.")
                return@launch
            }
            db.dao().salvarConfig(cfg.copy(agendaLigada = !cfg.agendaLigada))
            if (!cfg.agendaLigada) FilaLocal.distribuir(this@PainelActivity) else FilaLocal.atualizarAlarme(this@PainelActivity)
            status.text = if (!cfg.agendaLigada) "Agenda ligada." else "Agenda pausada."
        }
    }

    private fun escolherApp() {
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }.distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        AlertDialog.Builder(this).setTitle("Selecione o aplicativo alvo")
            .setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
                val nome = EditText(this).apply { hint = "Nome da macro"; inputType = InputType.TYPE_CLASS_TEXT }
                AlertDialog.Builder(this).setTitle("Nome da automação").setView(nome)
                    .setNegativeButton("Cancelar", null).setPositiveButton("Gravar") { _, _ ->
                        val rotulo = nome.text.toString().trim().take(80)
                        if (rotulo.isBlank()) aviso("Informe o nome da macro.")
                        else startService(Intent(this, MacroRecorderOverlayService::class.java)
                            .putExtra("nome", rotulo).putExtra("pacote", apps[i].activityInfo.packageName))
                    }.show()
            }.show()
    }

    private fun abrirPostagem(item: PostagemAgendada, produto: Produto) {
        val uri = Uri.parse(item.videoUri)
        val clip = getSystemService(ClipboardManager::class.java)
        val caixa = AlertDialog.Builder(this).setTitle(produto.titulo ?: "Vídeo para a Shopee")
            .setMessage("Selecione o anúncio correspondente em Adicionar Produto. Confira o carrinho laranja antes de publicar.")
            .setNeutralButton("Copiar nome do anúncio") { _, _ ->
                clip.setPrimaryClip(ClipData.newPlainText("Anúncio Shopee", produto.titulo))
            }
            .setNegativeButton("Copiar legenda") { _, _ ->
                clip.setPrimaryClip(ClipData.newPlainText("Legenda Shopee", item.legenda))
            }
            .setPositiveButton("Abrir vídeo na Shopee") { _, _ ->
                val enviar = Intent(Intent.ACTION_SEND).setType("video/mp4").setPackage("com.shopee.br")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .apply { clipData = ClipData.newUri(contentResolver, "Vídeo", uri) }
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try { startActivity(enviar) } catch (_: android.content.ActivityNotFoundException) {
                    packageManager.getLaunchIntentForPackage("com.shopee.br")?.let(::startActivity)
                    aviso("Abra Shopee Vídeo e selecione o vídeo FAB-${item.id} no álbum FabricaAfiliados.")
                }
                tarefas.launch {
                    db.dao().mudarEstado(item.id, item.estado, Estado.CONFERIR_PUBLICACAO.name,
                        "Confira o vídeo e o carrinho na Shopee.", System.currentTimeMillis())
                    FilaLocal.atualizarAlarme(this@PainelActivity)
                }
            }
        caixa.show()
    }

    private companion object {
        val FORMATAR = DateTimeFormatter.ofPattern("dd/MM HH:mm")
    }
}
