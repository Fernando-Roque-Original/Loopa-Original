package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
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
    private lateinit var statusBadge: TextView
    private lateinit var statusTexto: TextView
    private lateinit var publicacao: LinearLayout
    private lateinit var conferir: LinearLayout
    private lateinit var fila: LinearLayout
    private lateinit var macros: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Fábrica Shopee Autônoma", "Automação no próprio celular · 15 vídeos por dia")

        // CARD 1: Status Geral e Controle da Agenda (Hero)
        val cardHero = raiz.card()
        statusBadge = cardHero.badge("🟢 SISTEMA PRONTO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
        statusTexto = cardHero.texto("Verificando configuração…", tamanhoSp = 15f)

        cardHero.botao("⚡ Ligar ou Pausar Agenda Diária") { alternarAgenda() }
        cardHero.botaoSecundario("⚙️ Configurar Chaves de IA (Gemini / NVIDIA)") {
            startActivity(Intent(this, SetupWizardActivity::class.java).putExtra("editar", true))
        }

        // CARD 2: Publicação Automática Shopee (Oficial PC)
        val cardShopee = raiz.card()
        cardShopee.tituloSecao("🎬 Publicação Automática Shopee")
        publicacao = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardShopee::addView)

        // CARD 3: Radar de Achadinhos & Mineração com IA
        val cardRadar = raiz.card()
        cardRadar.tituloSecao("🔥 Descobrir Produtos (Radar de Achadinhos)")
        cardRadar.textoMuted("Encontre produtos virais por nicho ou cole um link da Shopee diretamente sem precisar compartilhar.")
        cardRadar.botaoPrimario("🔍 Minerar Achadinhos em Alta (Radar de IA)") {
            startActivity(Intent(this, RadarActivity::class.java))
        }

        // CARD 4: Como Usar (Guia Rápido Intuitivo)
        val cardGuia = raiz.card()
        cardGuia.tituloSecao("💡 Como postar qualquer produto:")
        cardGuia.texto("1. Abra a Shopee e escolha qualquer produto.")
        cardGuia.texto("2. Toque no ícone de Compartilhar do anúncio.")
        cardGuia.texto("3. Escolha 'Fábrica Shopee Autônoma'.")
        cardGuia.textoMuted("O app cria o roteiro com IA, gera o vídeo com áudio e posta sozinho no horário agendado com a macro do PC!")

        // CARD 4: Conferência (Vídeos Aguardando Aprovação)
        val cardConferir = raiz.card()
        cardConferir.tituloSecao("🔍 Vídeos para Conferência")
        conferir = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardConferir::addView)

        // CARD 5: Fila de Postagens do Dia
        val cardFila = raiz.card()
        cardFila.tituloSecao("📦 Fila de Postagens de Hoje")
        fila = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardFila::addView)

        // CARD 6: Automações Extras (Discreto no rodapé)
        val cardExtras = raiz.card()
        cardExtras.tituloSecao("⚙️ Outros Aplicativos (Opcional)")
        cardExtras.textoMuted("A Shopee já está pronta com os 20 passos do PC. Grave macros aqui apenas para apps externos (ex: Gemini no Chrome ou TikTok).")
        cardExtras.textoMuted("Ao gravar, o app mede a pausa entre um toque e o outro e repete no mesmo compasso (mínimo de 1,2 s).")
        cardExtras.botaoSecundario("Gravar macro para outro app") { escolherApp() }
        macros = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardExtras::addView)

        // Garante que a macro do PC esteja criada e ativa no banco
        tarefas.launch {
            MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity)
        }

        // Observa a fila de vídeos
        tarefas.launch {
            db.dao().fila().collectLatest { itens ->
                fila.removeAllViews()
                val fuso = ZoneId.of(db.dao().config()?.fuso ?: "America/Bahia")
                if (itens.isEmpty()) {
                    fila.textoMuted("Nenhum produto na fila ainda. Compartilhe um link da Shopee para começar.")
                }
                for (item in itens) {
                    val produto = db.dao().produto(item.produtoId) ?: continue
                    val sub = fila.subcard()
                    val horario = item.horario?.let { FORMATAR.format(Instant.ofEpochMilli(it).atZone(fuso)) }.orEmpty()

                    val corT: Int
                    val corF: Int
                    when (item.estado) {
                        Estado.PUBLICADO.name -> { corT = COR_EMERALD_TEXTO; corF = COR_EMERALD_FUNDO }
                        Estado.AGENDADO.name -> { corT = COR_AZUL_TEXTO; corF = COR_AZUL_FUNDO }
                        Estado.PREPARANDO.name -> { corT = COR_AMBER_TEXTO; corF = COR_AMBER_FUNDO }
                        Estado.ERRO.name -> { corT = Color.parseColor("#FCA5A5"); corF = Color.parseColor("#7F1D1D") }
                        else -> { corT = COR_TEXTO_MUTED; corF = COR_CARD }
                    }

                    sub.badge("${item.estado} $horario".trim(), corT, corF)
                    sub.texto(produto.titulo ?: produto.origem, tamanhoSp = 14f)
                    if (!item.detalhe.isNullOrBlank()) sub.textoMuted(item.detalhe)

                    if (item.estado == Estado.ERRO.name) {
                        sub.botao("Tentar preparar novamente") {
                            tarefas.launch {
                                val mudado = db.dao().mudarEstado(item.id, Estado.ERRO.name, Estado.PENDENTE.name, null, System.currentTimeMillis())
                                if (mudado == 1) FilaLocal.preparar(this@PainelActivity, item.id)
                            }
                        }
                    }
                    if (item.videoUri != null && item.estado != Estado.PUBLICADO.name) {
                        sub.botaoSecundario("Abrir vídeo e anúncio") { abrirPostagem(item, produto) }
                    }
                    if (item.estado == Estado.CONFERIR_PUBLICACAO.name) {
                        sub.botao("Confirmar que publiquei na Shopee") {
                            startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                        }
                    }
                }
            }
        }

        // Observa itens para conferência
        tarefas.launch {
            db.dao().paraConferir().collectLatest { itens ->
                conferir.removeAllViews()
                if (itens.isEmpty()) {
                    conferir.textoMuted("Nenhum vídeo aguardando aprovação no momento.")
                }
                for (item in itens) {
                    val produto = db.dao().produto(item.produtoId) ?: continue
                    val sub = conferir.subcard()
                    sub.badge("AGUARDANDO SUA REVISÃO", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
                    sub.texto(produto.titulo ?: produto.origem, tamanhoSp = 14f)
                    sub.botao("👁️ Conferir Vídeo e Roteiro") {
                        startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                    }
                }
            }
        }

        // Observa macros
        tarefas.launch {
            db.dao().macros().collectLatest { itens ->
                desenharPublicacao(itens)
                macros.removeAllViews()
                val outras = itens.filter { it.nome != MacroPadraoShopee.NOME_MACRO_PADRAO }
                if (outras.isEmpty()) {
                    macros.textoMuted("Nenhuma macro externa cadastrada.")
                }
                for (macro in outras) {
                    val sub = macros.subcard()
                    sub.texto("${macro.nome} (${macro.pacote})")
                    sub.botaoSecundario("Testar macro") {
                        if (ShopeeAutoPosterService.instancia?.executarMacro(macro.id) != true)
                            aviso("Ative a acessibilidade para testar.")
                    }
                    sub.botaoSecundario("Ver passos") {
                        startActivity(Intent(this@PainelActivity, MacroEditorActivity::class.java).putExtra("id", macro.id))
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tarefas.launch {
            MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity)
            val cfg = db.dao().config()
            if (cfg?.setupCompleto == true) {
                if (cfg.agendaLigada) {
                    statusBadge.text = "🟢 AGENDA ATIVA"
                    statusBadge.background = badgeDrawable(COR_EMERALD_FUNDO)
                    statusBadge.setTextColor(COR_EMERALD_TEXTO)
                    statusTexto.text = "15 postagens por dia ativadas no seu perfil da Shopee."
                } else {
                    statusBadge.text = "⏸️ AGENDA PAUSADA"
                    statusBadge.background = badgeDrawable(COR_AMBER_FUNDO)
                    statusBadge.setTextColor(COR_AMBER_TEXTO)
                    statusTexto.text = "A automação está pausada. Toque no botão abaixo para ligar."
                }
                ResumoAgenda.agendarPeriodica(this@PainelActivity)
                ResumoAgenda.atualizar(this@PainelActivity)
            } else {
                statusBadge.text = "⚠️ CONFIGURAÇÃO PENDENTE"
                statusBadge.background = badgeDrawable(COR_AMBER_FUNDO)
                statusBadge.setTextColor(COR_AMBER_TEXTO)
                statusTexto.text = "Toque em 'Configurar Chaves' para validar sua API."
            }
        }
    }

    private fun badgeDrawable(cor: Int) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadius = dp(20).toFloat()
        setColor(cor)
    }

    private fun alternarAgenda() {
        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.setupCompleto != true || Permissoes.faltam(this@PainelActivity, cfg).isNotEmpty()) {
                aviso("Complete a configuração inicial e confira as permissões.")
                return@launch
            }
            db.dao().salvarConfig(cfg.copy(agendaLigada = !cfg.agendaLigada))
            if (!cfg.agendaLigada) FilaLocal.distribuir(this@PainelActivity) else FilaLocal.atualizarAlarme(this@PainelActivity)
            onResume()
        }
    }

    /**
     * Abre a barra flutuante de calibração sobre a Shopee.
     *
     * Exige a janela flutuante: sem ela a barra não pode ficar por cima do app
     * alvo, que é justamente onde o toque precisa ser medido.
     */
    private fun iniciarCalibracao(macro: Macro) {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Autorize a janela flutuante")
                .setMessage("A barra de calibração precisa ficar por cima da Shopee para medir onde você toca.")
                .setPositiveButton("Autorizar") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        if (ShopeeAutoPosterService.instancia == null) {
            aviso("Ative o Serviço de Acessibilidade antes de calibrar.")
            return
        }
        startService(Intent(this, CalibradorPassosService::class.java)
            .putExtra("macroId", macro.id).putExtra("pacote", macro.pacote))
        aviso("Barra de calibração aberta sobre a Shopee. Escolha o passo e toque em Marcar.")
    }

    private fun escolherApp() {
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }.distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Automação de outro aplicativo")
            .setMessage("A automação da Shopee já está pronta com os 20 passos do PC!\n\nUse esta opção apenas se desejar gravar cliques para outro aplicativo (ex: Gemini ou TikTok).")
            .setPositiveButton("Continuar") { _, _ ->
                AlertDialog.Builder(this).setTitle("Selecione o aplicativo alvo")
                    .setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
                        val nome = EditText(this).apply { hint = "Nome da automação"; inputType = InputType.TYPE_CLASS_TEXT }
                        AlertDialog.Builder(this).setTitle("Nome da automação").setView(nome)
                            .setNegativeButton("Cancelar", null).setPositiveButton("Gravar") { _, _ ->
                                val rotulo = nome.text.toString().trim().take(80)
                                if (rotulo.isBlank()) aviso("Informe o nome da macro.")
                                else startService(Intent(this, MacroRecorderOverlayService::class.java)
                                    .putExtra("nome", rotulo).putExtra("pacote", apps[i].activityInfo.packageName))
                            }.show()
                    }.show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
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

    private fun desenharPublicacao(macros: List<Macro>) {
        publicacao.removeAllViews()
        val escolhida = Configuracoes.macroDePublicacao(this)
        val macroAtual = macros.firstOrNull { it.id == escolhida }
            ?: macros.firstOrNull { it.nome == MacroPadraoShopee.NOME_MACRO_PADRAO }

        if (macroAtual != null) {
            publicacao.badge("✅ MACRO CALIBRADA DO PC ATIVA", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            publicacao.texto("O robô executará os 20 passos testados na versão de PC para navegar, adicionar legenda SEO, vincular produto e postar.", tamanhoSp = 14f)
            publicacao.botao("▶️ Testar Macro na Shopee agora") {
                tarefas.launch {
                    val postagem = db.dao().aprovados().firstOrNull() ?: db.dao().paraPreparar().firstOrNull()
                    val produto = postagem?.let { db.dao().produto(it.produtoId) }
                    val vars = if (postagem != null) Publicacao.variaveisDe(postagem, produto) else mapOf(
                        "BUSCA" to "Organizador", "busca" to "Organizador",
                        "LEGENDA" to "Organizador multiuso #casa", "legenda" to "Organizador multiuso #casa"
                    )
                    if (ShopeeAutoPosterService.instancia?.executarMacro(macroAtual.id, vars) != true) {
                        aviso("Ative o Serviço de Acessibilidade para testar.")
                    } else {
                        aviso("Iniciando teste da macro na Shopee...")
                    }
                }
            }
        } else {
            publicacao.badge("⚠️ NENHUMA MACRO ATIVA", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            publicacao.texto("Nenhuma macro da Shopee selecionada.")
        }

        publicacao.botaoSecundario("🔄 Restaurar Macro Padrão do PC (20 passos)") {
            tarefas.launch {
                val id = MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity, forcarRecriar = true)
                Configuracoes.definirMacroDePublicacao(this@PainelActivity, id)
                aviso("Macro padrão da Shopee (PC) restaurada e ativada!")
            }
        }

        if (macroAtual != null) {
            publicacao.botaoSecundario("🎯 Calibrar cliques passo a passo") { iniciarCalibracao(macroAtual) }
        }

        val manual = Configuracoes.confirmacaoManual(this)
        val subConf = publicacao.subcard()
        subConf.texto(
            if (manual) "Modo com confirmação: você confere antes de finalizar."
            else "Modo 100% automático: a macro posta direto no perfil sem intervenção manual.",
            tamanhoSp = 13f,
            cor = COR_TEXTO_MUTED
        )
        subConf.botaoSecundario(if (manual) "⚡ Mudar para 100% Automático" else "✋ Pedir minha confirmação antes de postar") {
            Configuracoes.definirConfirmacaoManual(this, !manual)
            aviso(if (manual) "Modo 100% automático ativado." else "Você confirmará cada postagem.")
            desenharPublicacao(macros)
        }
    }

    private companion object {
        val FORMATAR = DateTimeFormatter.ofPattern("dd/MM HH:mm")
    }
}
