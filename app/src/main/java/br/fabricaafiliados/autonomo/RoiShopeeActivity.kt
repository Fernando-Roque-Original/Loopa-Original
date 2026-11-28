package br.fabricaafiliados.autonomo

import android.os.Bundle
import android.widget.LinearLayout
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class RoiShopeeActivity : Tela() {
    private lateinit var card: LinearLayout
    private var dias = 30
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        card = layout("Comissões e desempenho Shopee", "Dados da API de Afiliados · uso interno").card()
    }
    override fun onResume() { super.onResume(); desenhar() }
    private fun desenhar() {
        card.removeAllViews()
        if (!ConfigShopeeApi.ativa(this)) { card.texto("Disponível ao ativar Com API."); return }
        card.tituloSecao("Últimos $dias dias")
        for (periodo in listOf(7, 30, 90)) card.botaoSecundario("$periodo dias") { dias = periodo; desenhar() }
        val status = card.textoMuted("Carregando comissões salvas…")
        val sync = card.botaoPrimario("Sincronizar relatório agora") {}
        sync.setOnClickListener {
            sync.isEnabled = false; status.text = "Consultando relatório de $dias dias…"
            tarefas.launch {
                try {
                    val n = SincronizadorShopee.sincronizar(this@RoiShopeeActivity, dias)
                    aviso("$n itens de conversão sincronizados."); desenhar()
                } catch (e: Exception) { status.text = e.message ?: "Relatório indisponível; dados anteriores preservados."; sync.isEnabled = true }
            }
        }
        card.addView(android.widget.Switch(this).apply {
            text = "Sincronizar a cada 12 horas (opcional)"
            setTextColor(COR_TEXTO_PADRAO)
            isChecked = SincronizadorShopee.periodico(this@RoiShopeeActivity)
            setOnCheckedChangeListener { _, ativo -> SincronizadorShopee.definirPeriodico(this@RoiShopeeActivity, ativo) }
        })
        val resultados = card.subcard()
        tarefas.launch {
            try {
                val r = SincronizadorShopee.resumo(this@RoiShopeeActivity, dias)
                val ultima = getSharedPreferences("shopee_roi", MODE_PRIVATE).getLong("sincronizadoEm", 0)
                status.text = if (ultima > 0) "Última sincronização: " + DateFormat.getDateTimeInstance().format(Date(ultima)) else "Ainda sem sincronização."
                resultados.texto("Pendentes: " + ResumoFinanceiroShopee.dinheiro(r.pendentes))
                resultados.texto("Validadas: " + ResumoFinanceiroShopee.dinheiro(r.validadas))
                if (r.atribuicoesExatasUtm > 0) resultados.textoMuted("Atribuição precisa por subId/utmContent: ${r.atribuicoesExatasUtm} conversão(ões)")
                if (r.clientesNovos > 0) resultados.textoMuted("Compradores novos detectados (buyerType): ${r.clientesNovos}")
                if (r.semStatusConhecido > 0) resultados.textoMuted("Status não reconhecido (fora dos totais): " + ResumoFinanceiroShopee.dinheiro(r.semStatusConhecido))
                val nomes = db.dao().todosProdutos().associate { it.itemId to it.titulo.orEmpty() }
                resultados.tituloSecao("Produtos que converteram")
                if (r.produtos.isEmpty()) resultados.textoMuted("Nenhuma conversão encontrada neste período.")
                r.produtos.entries.sortedByDescending { it.value }.take(10).forEach {
                    resultados.textoMuted((nomes[it.key]?.takeIf(String::isNotBlank) ?: "Item " + it.key) + " · " + ResumoFinanceiroShopee.dinheiro(it.value))
                }
                resultados.tituloSecao("Por motor de vídeo")
                r.motores.entries.sortedByDescending { it.value }.forEach { resultados.textoMuted(it.key + " · " + ResumoFinanceiroShopee.dinheiro(it.value)) }
                resultados.tituloSecao("Categorias com comissão")
                r.categorias.entries.sortedByDescending { it.value }.take(8).forEach { resultados.textoMuted(it.key + " · " + ResumoFinanceiroShopee.dinheiro(it.value)) }
                if (r.semPostagem > 0) resultados.textoMuted("Sem postagem publicada anterior correspondente: " + ResumoFinanceiroShopee.dinheiro(r.semPostagem))
                resultados.textoMuted("Prioriza atribuição precisa por subIds/utmContent (post + motor), com fallback por itemId e última postagem publicada antes da compra. Sem custos registrados, os valores são comissões, não lucro.")
            } catch (e: Exception) { status.text = e.message ?: "Não foi possível ler o relatório." }
        }
    }
}
