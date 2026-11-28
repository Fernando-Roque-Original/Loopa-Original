package br.fabricaafiliados.autonomo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Radar de Produtos Virais e Mineração de Achadinhos.
 *
 * Permite:
 * 1. Colar diretamente qualquer link da Shopee sem precisar passar pelo menu de compartilhar.
 * 2. Minerar achadinhos virais em alta no Brasil por nicho usando a IA configurada.
 * 3. Abrir a busca direta das ofertas no app da Shopee com 1 clique.
 */
class RadarActivity : Tela() {
    private lateinit var cardColar: LinearLayout
    private lateinit var cardRadar: LinearLayout
    private lateinit var cardResultados: LinearLayout

    private lateinit var campoLink: EditText
    private lateinit var campoNicho: EditText
    private lateinit var statusRadar: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Radar de Achadinhos", "Descubra produtos virais ou adicione links diretamente à fila.")

        if (ConfigShopeeApi.ativa(this)) {
            val desempenho = raiz.card()
            desempenho.tituloSecao("Comissões Shopee · 30 dias")
            val resumo = desempenho.textoMuted("Carregando…")
            desempenho.botaoSecundario("Ver desempenho e sincronizar") { startActivity(Intent(this, RoiShopeeActivity::class.java)) }
            tarefas.launch {
                runCatching { SincronizadorShopee.resumo(this@RadarActivity, 30) }.onSuccess {
                    resumo.text = "Pendentes: " + ResumoFinanceiroShopee.dinheiro(it.pendentes) + " · validadas: " + ResumoFinanceiroShopee.dinheiro(it.validadas)
                }.onFailure { resumo.text = "Nenhum relatório disponível." }
            }
        }

        cardColar = raiz.card()
        cardRadar = raiz.card()
        cardResultados = raiz.card()

        construirCardColar()
        construirCardRadar()
        construirCardResultados()
    }

    private fun construirCardColar() {
        cardColar.removeAllViews()
        cardColar.tituloSecao("1. Colar Link Direto da Shopee")
        cardColar.textoMuted("Cole o link de qualquer anúncio da Shopee para extrair fotos e gerar o vídeo automaticamente.")

        campoLink = cardColar.campo("https://shopee.com.br/... ou https://shope.ee/...")

        val linhaBotoes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }

        linhaBotoes.botaoSecundario("📋 Colar do Clipboard") {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip
            val texto = clip?.getItemAt(0)?.text?.toString().orEmpty()
            if (texto.isNotBlank()) {
                campoLink.setText(texto)
                aviso("Link colado!")
            } else {
                aviso("Área de transferência vazia.")
            }
        }

        cardColar.addView(linhaBotoes)

        cardColar.botaoPrimario("Adicionar à fila em espera") {
            processarLinkManual()
        }
    }

    private fun processarLinkManual() {
        val textoBruto = campoLink.text.toString().trim()
        val origem = LinkShopee.doTexto(textoBruto)
        if (origem == null) {
            aviso("Cole um link HTTPS válido de um produto da Shopee.")
            return
        }

        val tituloCompartilhado = textoBruto.replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[#*]+"""), "")
            .trim()
            .trim(':', '-', '!', '|', '·')
            .takeIf { it.length >= 3 && it.length <= 350 }

        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.setupCompleto != true || Permissoes.faltam(this@RadarActivity, cfg).isNotEmpty()) {
                aviso("Complete a configuração inicial antes de adicionar produtos.")
                return@launch
            }
            try {
                val item = db.receber(origem.toString(), tituloCompartilhado, aguardarInicio = true)
                val risco = FiltroRelevanciaProduto.avaliar(tituloCompartilhado)
                aviso(if (risco.badges.isEmpty()) "Produto em espera. Toque em Começar no painel para produzir."
                    else risco.badges.joinToString(" · ") + ". Confira antes de produzir.")
                campoLink.text.clear()
                finish()
            } catch (e: Exception) {
                aviso("Falha ao adicionar: ${e.message ?: "Erro desconhecido"}")
            }
        }
    }

    private fun construirCardRadar() {
        cardRadar.removeAllViews()
        cardRadar.tituloSecao("2. Radar de Produtos Virais (IA)")
        cardRadar.textoMuted("A IA minera os achadinhos com maior volume de buscas e conversão no Brasil.")

        // Chips rápidos de nichos populares
        val scrollChips = HorizontalScrollView(this).apply { isFillViewport = false }
        val linhaChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(8))
        }

        val nichos = listOf(
            "🍳 Cozinha", "📦 Organização", "🧹 Limpeza",
            "💄 Beleza", "🏠 Casa & Decor", "⚡ Utilidades", "🐾 Pets"
        )

        for (n in nichos) {
            linhaChips.botaoSecundario(n) {
                val termoLimpo = n.replace(Regex("""[^\p{L}\s]"""), "").trim()
                campoNicho.setText(termoLimpo)
                minerarNicho(termoLimpo)
            }.apply {
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    width = LinearLayout.LayoutParams.WRAP_CONTENT
                    marginEnd = dp(6)
                }
            }
        }
        scrollChips.addView(linhaChips)
        cardRadar.addView(scrollChips)

        campoNicho = cardRadar.campo("Ou digite um nicho específico (ex: escritório, ferramentas)", "cozinha")

        cardRadar.botaoPrimario("🔥 Minerar Produtos em Alta") {
            val termo = campoNicho.text.toString().trim().ifBlank { "cozinha" }
            minerarNicho(termo)
        }

        statusRadar = cardRadar.textoMuted("")
    }

    private fun construirCardResultados() {
        cardResultados.removeAllViews()
        cardResultados.tituloSecao("3. Produtos Minerados")
        cardResultados.textoMuted("Escolha um nicho acima para minerar os achadinhos virais.")
    }

    private fun minerarNicho(nicho: String) {
        statusRadar.text = "Minerando achadinhos virais em '$nicho'..."
        cardResultados.removeAllViews()
        cardResultados.tituloSecao("3. Produtos Minerados: $nicho")
        cardResultados.texto("Consultando motor de IA...", cor = COR_AZUL_TEXTO)

        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.chaveValidadaEm == null || cfg.credencialAlias.isEmpty()) {
                aviso("Configure suas credenciais de IA antes de usar o radar.")
                return@launch
            }

            try {
                val ia = ClienteIa.deConfiguracao(this@RadarActivity, cfg)

                val resultados = withContext(Dispatchers.IO) {
                    val padroesRoi = runCatching {
                        AprendizadoRoiIa.resumoParaMineracao(AprendizadoRoiIa.carregarPadroes(db.dao()))
                    }.getOrNull()
                    ia.sugerirVirais(nicho, quantidade = 4, padroesVencedoresRoi = padroesRoi)
                }

                statusRadar.text = "✓ ${resultados.size} produtos virais encontrados!"
                cardResultados.removeAllViews()
                cardResultados.tituloSecao("3. Achadinhos Encontrados em '$nicho'")

                if (resultados.isEmpty()) {
                    cardResultados.textoMuted("Nenhum produto retornado para este nicho. Tente outro termo.")
                    return@launch
                }

                for (prod in resultados) {
                    val sub = cardResultados.subcard()
                    sub.texto(prod.nome, cor = COR_TEXTO_TITULO, tamanhoSp = 15f)
                    sub.texto("Gancho sugerido: \"${prod.gancho}\"", cor = COR_TEXTO_PADRAO, tamanhoSp = 13f)
                    sub.textoMuted("Busca Shopee: ${prod.buscaShopee}")

                    sub.botaoPrimario("🛒 Ver Ofertas no App da Shopee") {
                        abrirBuscaShopee(prod.buscaShopee)
                    }

                    sub.botaoSecundario("📋 Copiar Termo de Busca") {
                        val clip = getSystemService(ClipboardManager::class.java)
                        clip.setPrimaryClip(ClipData.newPlainText("Busca Shopee", prod.buscaShopee))
                        aviso("Termo copiado: '${prod.buscaShopee}'")
                    }
                }
            } catch (e: Exception) {
                statusRadar.text = "Erro ao minerar: ${e.message ?: "Tente novamente."}"
                cardResultados.removeAllViews()
                cardResultados.tituloSecao("3. Produtos Minerados")
                cardResultados.texto("Falha na consulta: ${e.message}", cor = COR_AMBER_TEXTO)
            }
        }
    }

    private fun abrirBuscaShopee(termo: String) {
        val url = "https://shopee.com.br/search?keyword=" + Uri.encode(termo)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.shopee.br")
        }
        try {
            startActivity(intent)
            aviso("Abra o anúncio que preferir e toque em Compartilhar -> Loopa!")
        } catch (_: Exception) {
            // Se o app não estiver instalado ou falhar a intent direta, abre no navegador
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}
