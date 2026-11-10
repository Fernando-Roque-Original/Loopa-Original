package br.fabricaafiliados.autonomo

import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class ShopeeShareReceiverActivity : Tela() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Receber anúncio da Shopee")
        val status = raiz.texto("Verificando o link…")
        val textoBruto = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val origem = if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            LinkShopee.doTexto(textoBruto)
        } else null
        if (origem == null) {
            status.text = "Compartilhe um link HTTPS de anúncio pelo app da Shopee."
            raiz.botao("Voltar") { finish() }
            return
        }
        val tituloCompartilhado = textoBruto.replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[#*]+"""), "")
            .trim()
            .trim(':', '-', '!', '|', '·')
            .takeIf { it.length >= 3 && it.length <= 350 }
        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.setupCompleto != true || Permissoes.faltam(this@ShopeeShareReceiverActivity, cfg).isNotEmpty()) {
                val pendentes = Permissoes.faltam(this@ShopeeShareReceiverActivity, cfg)
                android.util.Log.w("ShopeeShare", "bloqueado: setup=${cfg?.setupCompleto} pendentes=$pendentes")
                status.text = "Conclua a configuração inicial para receber anúncios.\n\nPendente: " +
                    pendentes.joinToString(", ").ifEmpty { "consentimento ou configuração" }
                raiz.botao("Abrir configuração") {
                    startActivity(Intent(this@ShopeeShareReceiverActivity, SetupWizardActivity::class.java))
                    finish()
                }
                return@launch
            }
            try {
                val item = db.receber(origem.toString(), tituloCompartilhado)
                FilaLocal.preparar(this@ShopeeShareReceiverActivity, item.id)
                aviso("Anúncio salvo na fila local.")
                finish()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                status.text = "Não foi possível gravar a fila local."
                raiz.botao("Voltar") { finish() }
            }
        }
    }
}

internal object LinkShopee {
    private val urls = Regex("""https://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val reItem = Regex("""(?:/product/|/opaanlp/|-i\.)(\d+)[/.](\d+)""")

    fun doTexto(texto: String): HttpUrl? = urls.findAll(texto.take(16_000))
        .mapNotNull { it.value.trimEnd(')', ']', '.', ',', ';', '!').toHttpUrlOrNull() }
        .firstOrNull(::anuncio)?.let { u ->
            val ids = ids(u)
            if (ids == null) u.newBuilder().fragment(null).build()
            else requireNotNull("https://shopee.com.br/product/${ids.first}/${ids.second}".toHttpUrlOrNull())
        }

    fun anuncio(u: HttpUrl): Boolean = urlHttps(u) &&
        (u.host == "shopee.com.br" || u.host.endsWith(".shopee.com.br") ||
         u.host == "shope.ee" || u.host.endsWith(".shope.ee") ||
         u.host == "shp.ee" || u.host.endsWith(".shp.ee"))

    fun imagem(u: HttpUrl): Boolean = urlHttps(u) && (anuncio(u) || u.host.endsWith(".susercontent.com") ||
        u.host.endsWith(".shopeemobile.com"))

    private fun urlHttps(u: HttpUrl) = u.isHttps && u.port == 443 && u.username.isEmpty() && u.password.isEmpty()

    fun ids(u: HttpUrl): Pair<String, String>? =
        reItem.find(u.encodedPath)?.let { it.groupValues[1] to it.groupValues[2] }
}
