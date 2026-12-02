package br.fabricaafiliados.autonomo

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FarmacaoActivity : Tela() {
    private lateinit var estado: TextView
    private lateinit var fonte: TextView
    private lateinit var iniciar: android.widget.Button
    private lateinit var retomar: android.widget.Button
    private lateinit var pausar: android.widget.Button
    private lateinit var encerrar: android.widget.Button
    private lateinit var gerar: RadioButton
    private lateinit var bateria: Pair<CheckBox, EditText>
    private lateinit var tempo: Pair<CheckBox, EditText>
    private lateinit var quantidade: Pair<CheckBox, EditText>
    private lateinit var tiposAtivos: CheckBox
    private lateinit var palavra: EditText
    private lateinit var resultados: LinearLayout
    private val camposTipo = linkedMapOf<TipoFarmacao, EditText>()
    private var metodo = "padrao"
    private var assinaturaResultados = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val configurarNoite = intent.getBooleanExtra("configurar_noturno", false)
        val cfg = if (configurarNoite) ModoNoturno.configFarmacao(this)
            else ModoFarmacao.sessao(this)?.config ?: ModoFarmacao.configuracao(this)
        metodo = cfg.metodo
        val raiz = layout(if (configurarNoite) "Farmação noturna" else "Farmação",
            if (configurarNoite) "Escolhas próprias para a sessão automática do modo noturno. Salvar não inicia a busca agora."
            else "Encontre produtos, monte suas filas e produza dentro dos limites que você escolher.")
        if (!configurarNoite) {
            val acompanhamento = raiz.card()
            acompanhamento.tituloSecao("Sua sessão")
            fonte = acompanhamento.textoMuted("")
            estado = acompanhamento.texto("Carregando sessão…")
            pausar = acompanhamento.botaoSecundario("⏸ Pausar sessão") { suspender("PAUSADA") }
            encerrar = acompanhamento.botaoSecundario("⏹ Encerrar sessão") { suspender("ENCERRADA") }
            acompanhamento.botaoSecundario("🪟 Mostrar / ocultar popup flutuante (Ativar / Parar)") {
                if (PopupFarmacaoOverlay.estaVisivel()) {
                    PopupFarmacaoOverlay.ocultar()
                    aviso("Popup flutuante da Farmação ocultado.")
                } else if (PopupFarmacaoOverlay.mostrar(this)) {
                    aviso("Popup flutuante da Farmação exibido na tela.")
                } else {
                    aviso("Ative o Modo Trabalho ou a permissão de sobreposição para exibir o popup flutuante.")
                }
            }
            acompanhamento.botaoSecundario("🏪 Ver filas por loja e vídeos concluídos") {
                startActivity(Intent(this, PainelActivity::class.java).putExtra("aba", 2))
            }

        }
        val operacao = raiz.card()
        operacao.tituloSecao("1. O que fazer com os produtos")
        val grupo = RadioGroup(this)
        fun opcao(texto: String) = RadioButton(this).apply {
            id = android.view.View.generateViewId(); text = texto; textSize = 15f; setTextColor(COR_TEXTO_PADRAO)
            setPadding(dp(4), dp(10), dp(4), dp(10)); grupo.addView(this)
        }
        val separar = opcao("Só separar produtos nas filas das lojas")
        gerar = opcao("Buscar produtos e produzir os vídeos")
        grupo.check(if (cfg.gerarVideos) gerar.id else separar.id)
        operacao.addView(grupo)
        operacao.textoMuted("Só separar não abre geradores. Os produtos aguardam seu comando de início. Produzir gera um vídeo por vez; o resultado continua dependendo da sua conferência para postar.")
        val botaoMetodo = operacao.botaoSecundario("Vídeos: ${MetodoGeracao.nome(metodo)}") {}
        botaoMetodo.setOnClickListener {
            val opcoes = MetodoGeracao.opcoesAtivas(FlowRepositorio.desativados(this))
            android.app.AlertDialog.Builder(this).setTitle("Método dos vídeos da Farmação")
                .setSingleChoiceItems(opcoes.map(MetodoGeracao::nome).toTypedArray(), opcoes.indexOf(metodo)) { d, i ->
                    metodo = opcoes[i]; botaoMetodo.text = "Vídeos: ${MetodoGeracao.nome(metodo)}"; d.dismiss()
                }.setNegativeButton("Cancelar", null).show()
        }

        val limites = raiz.card()
        limites.tituloSecao("2. Quando parar")
        limites.textoMuted("Combine limites. A sessão para quando atingir o primeiro deles. Bateria e tempo também interrompem a automação do vídeo atual, preservando o pedido já enviado ao gerador.")
        bateria = limite(limites, "Parar se a bateria chegar a (%)", cfg.bateriaMin, 60)
        tempo = limite(limites, "Trabalhar por até (minutos ativos)", cfg.duracaoMin, 30)
        val atalhos = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (min in listOf(15, 30, 60, 120)) atalhos.botaoSecundario("${min}min") {
            tempo.first.isChecked = true; tempo.second.setText(min.toString())
        }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        limites.addView(atalhos)
        quantidade = limite(limites, "Separar no máximo (produtos)", cfg.maxProdutos, 10)
        limites.textoMuted("A quantidade conta produtos novos separados nesta sessão. Em produção, o último vídeo termina antes do encerramento por quantidade; bateria e tempo continuam sendo respeitados. O tempo pausado não é contado.")

        val tipos = raiz.card()
        tipos.tituloSecao("3. Quantidade por tipo de produto")
        tiposAtivos = CheckBox(this).apply {
            text = "Definir quantidades por tipo"; setTextColor(COR_TEXTO_PADRAO); isChecked = cfg.porTipo.isNotEmpty()
        }.also(tipos::addView)
        tipos.textoMuted("Ative para escolher a distribuição. Zero exclui o tipo desta sessão. Sem esta opção, todos os tipos participam e o ranking favorece variedade. A classificação usa o título do anúncio.")
        val campos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = if (tiposAtivos.isChecked) android.view.View.VISIBLE else android.view.View.GONE }
        tipos.addView(campos)
        for (tipo in TipoFarmacao.entries) {
            campos.textoMuted(tipo.rotulo)
            camposTipo[tipo] = campos.campo("Quantidade de ${tipo.rotulo.lowercase()}", (cfg.porTipo[tipo.name] ?: 0).toString()).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
            }
        }
        tiposAtivos.setOnCheckedChangeListener { _, ativo -> campos.visibility = if (ativo) android.view.View.VISIBLE else android.view.View.GONE }
        tipos.textoMuted("Se o catálogo não tiver produtos suficientes de um tipo, o resumo mostrará o que foi encontrado. A sessão encerra após três buscas/páginas sem novos candidatos elegíveis.")
        palavra = tipos.campo("Busca específica opcional (ex.: organizador)", cfg.palavraChave)

        val comandos = raiz.card()
        if (configurarNoite) {
            comandos.tituloSecao("4. Salvar para o modo noturno")
            comandos.textoMuted("Uma sessão por janela. Além destes limites, a Farmação para quando o horário noturno terminar. Os vídeos produzidos aguardam sua conferência. Alterações valem para a próxima sessão.")
            comandos.botaoPrimario("Salvar opções da Farmação noturna") {
                try {
                    ModoNoturno.salvarFarmacao(this, config())
                    aviso("Opções noturnas salvas. A busca começará no horário configurado.")
                    finish()
                } catch (e: Exception) { aviso(e.message.orEmpty()) }
            }
        } else {
            comandos.tituloSecao("4. Iniciar com estas escolhas")
            comandos.textoMuted("Com API: busca no catálogo oficial e classifica por comissão, vendas, nota, diversidade e complexidade visual. Sem API: usa Tendências e Mais Vendidos, como o modo noturno. Uma falha na API pausa a sessão e permite retomar.")
            iniciar = comandos.botaoPrimario("▶ Iniciar nova sessão de Farmação") { iniciar(false) }
            retomar = comandos.botaoSecundario("▶ Retomar sessão com estes limites") { iniciar(true) }
            comandos.textoMuted("As escolhas são copiadas para a sessão ao iniciar ou retomar. Após interrupção ou reinício do app, a sessão fica pausada até você retomar. Os produtos separados e os vídeos concluídos são preservados.")
            resultados = raiz.card()
            resultados.tituloSecao("Produtos da sessão")
            tarefas.launch {
                withContext(Dispatchers.IO) { ModoFarmacao.recuperarInterrompida(this@FarmacaoActivity) }
                while (true) { atualizar(); delay(2_000) }
            }
        }
    }

    private fun limite(card: LinearLayout, titulo: String, valor: Int?, padrao: Int): Pair<CheckBox, EditText> {
        val ativo = CheckBox(this).apply { text = titulo; setTextColor(COR_TEXTO_PADRAO); isChecked = valor != null }.also(card::addView)
        val campo = card.campo(titulo, (valor ?: padrao).toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER; isEnabled = ativo.isChecked }
        ativo.setOnCheckedChangeListener { _, checked -> campo.isEnabled = checked }
        return ativo to campo
    }
    private fun config(): ConfigFarmacao {
        fun numero(p: Pair<CheckBox, EditText>): Int? = if (p.first.isChecked) p.second.text.toString().toIntOrNull()
            ?: error("Informe um número inteiro em ${p.first.text}.") else null
        val porTipo = if (tiposAtivos.isChecked) camposTipo.map { (tipo, campo) ->
            val qtd = campo.text.toString().toIntOrNull() ?: error("Informe a quantidade de ${tipo.rotulo}.")
            require(qtd in 0..1000) { "${tipo.rotulo}: use de 0 a 1.000." }
            tipo.name to qtd
        }.filter { it.second > 0 }.toMap().also { require(it.isNotEmpty()) { "Escolha pelo menos um tipo com quantidade maior que zero." } } else emptyMap()
        return ConfigFarmacao(gerar.isChecked, numero(bateria), numero(tempo), numero(quantidade), porTipo,
            palavra.text.toString().trim(), metodo).also { it.validar() }
    }
    private fun iniciar(retomar: Boolean) {
        val cfg = try { config() } catch (e: Exception) { aviso(e.message.orEmpty()); return }
        iniciar.isEnabled = false; this.retomar.isEnabled = false
        tarefas.launch {
            try {
                withContext(Dispatchers.IO) { ModoFarmacao.iniciar(this@FarmacaoActivity, cfg, retomar) }
                aviso("Farmação iniciada. Acompanhe a sessão nesta tela ou na notificação.")
            } catch (e: Exception) { aviso(e.message ?: "Não foi possível iniciar.") }
            atualizar()
        }
    }
    private fun suspender(estado: String) {
        tarefas.launch {
            val enviados = withContext(Dispatchers.IO) {
                ModoFarmacao.suspender(
                    this@FarmacaoActivity,
                    estado,
                    if (estado == "PAUSADA") "Pausada pelo operador. Produtos separados prontos para preparar."
                    else "Sessão encerrada. Produtos separados prontos para preparar nas filas das lojas.",
                )
            }
            FarmacaoService.instancia?.stopSelf()
            if (enviados > 0) aviso("$enviados produto(s) separado(s) enviado(s) para a fila prontos para preparar.")
            atualizar()
        }
    }
    private suspend fun atualizar() {
        val s = ModoFarmacao.sessao(this)
        val ativa = s?.ativa == true
        fonte.text = if ((s?.fonteApi ?: ConfigShopeeApi.ativa(this))) "Fonte: API oficial da Shopee" else "Fonte: Tendências / Mais Vendidos na interface da Shopee"
        estado.text = withContext(Dispatchers.IO) { ModoFarmacao.resumo(this@FarmacaoActivity) }
        iniciar.isEnabled = !ativa
        retomar.isEnabled = s != null && !ativa && s.estado !in setOf("CONCLUIDA", "ENCERRADA")
        pausar.isEnabled = ativa; encerrar.isEnabled = ativa
        if (s == null) return
        val itens = withContext(Dispatchers.IO) { db.dao().itensFarmacao(s.id) }
        val assinatura = itens.joinToString { "${it.id}:${it.estado}:${it.farmacaoPausada}" }
        if (assinatura == assinaturaResultados) return
        assinaturaResultados = assinatura
        resultados.removeAllViews(); resultados.tituloSecao("Produtos da sessão (${itens.size})")
        val produtos = withContext(Dispatchers.IO) { db.dao().todosProdutos().associateBy { it.id } }
        for (item in itens.takeLast(20).reversed()) {
            val p = produtos[item.produtoId] ?: continue
            val card = resultados.subcard()
            card.texto(p.titulo ?: p.origem, tamanhoSp = 14f)
            card.textoMuted("${TipoFarmacao.entries.firstOrNull { it.name == item.farmacaoTipo }?.rotulo ?: "Outros"} · ${if (item.farmacaoPausada) "Pausado" else item.estado}")
            card.botaoSecundario("Ver anúncio e vídeo") { startActivity(Intent(this, ConferenciaActivity::class.java).putExtra("id", item.id)) }
        }
        if (itens.size > 20) resultados.textoMuted("Mostrando os 20 mais recentes. Todos continuam nas filas por loja.")
    }
}
