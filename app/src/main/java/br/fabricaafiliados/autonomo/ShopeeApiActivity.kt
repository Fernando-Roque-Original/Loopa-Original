package br.fabricaafiliados.autonomo

import android.os.Bundle
import android.text.InputType
import android.widget.RadioButton
import android.widget.RadioGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Credenciais só na instalação, nunca no APK. */
class ShopeeApiActivity : Tela() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("API de Afiliados Shopee", "Conexão opcional da sua conta. A publicação continua pela Shopee.")
        val card = raiz.card()
        val status = card.textoMuted("")
        fun atualizarStatus() {
            status.text = ConfigShopeeApi.validadaEm(this)?.let { "Conexão validada em ${DateFormat.getDateTimeInstance().format(Date(it))}" }
                ?: "Sem conexão validada. O modo padrão é Sem API."
        }
        atualizarStatus()
        val modos = RadioGroup(this)
        val sem = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "Sem API (padrão / atual)"; setTextColor(COR_TEXTO_PADRAO) }
        val com = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "Com API (Shopee GraphQL)"; setTextColor(COR_TEXTO_PADRAO) }
        modos.addView(sem); modos.addView(com); card.addView(modos)
        modos.check(if (ConfigShopeeApi.ativa(this)) com.id else sem.id)
        modos.setOnCheckedChangeListener { _, id ->
            try {
                ConfigShopeeApi.definirModo(this, if (id == com.id) ModoShopee.COM_API else ModoShopee.SEM_API)
                aviso(if (id == com.id) "Catálogo oficial ativado." else "Fluxo Sem API ativado.")
            } catch (e: Exception) { modos.check(sem.id); aviso(e.message.orEmpty()) }
        }
        val appId = card.campo("AppID", ConfigShopeeApi.appId(this)).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val secret = card.campo("Secret (deixe vazio para manter)").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
        }
        val botao = card.botaoPrimario("Testar conexão e salvar") {}
        botao.setOnClickListener {
            botao.isEnabled = false
            val id = appId.text.toString(); val senha = secret.text.toString()
            tarefas.launch {
                try {
                    withContext(Dispatchers.IO) {
                        if (senha.isBlank() && id == ConfigShopeeApi.appId(this@ShopeeApiActivity)) {
                            requireNotNull(ConfigShopeeApi.clienteParaTeste(this@ShopeeApiActivity)).ofertas(limit = 1, fresco = true)
                            ConfigShopeeApi.revalidar(this@ShopeeApiActivity)
                        } else ConfigShopeeApi.testarESalvar(this@ShopeeApiActivity, id, senha)
                    }
                    secret.text.clear(); atualizarStatus()
                    aviso("Conexão confirmada. Selecione Com API para usar.")
                } catch (e: Exception) { aviso(e.message ?: "Não foi possível validar a conexão.") }
                finally { botao.isEnabled = true }
            }
        }
        card.textoMuted("AppID e Secret são cifrados no Android Keystore deste aparelho. Cada instalação configura a própria conta.")
        val piso = card.campo("Comissão mínima (%)", (ConfigShopeeApi.piso(this) * 100).toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        card.botaoSecundario("Salvar comissão mínima") {
            val valor = piso.text.toString().replace(',', '.').toDoubleOrNull()
            if (valor == null || !valor.isFinite() || valor !in 0.0..100.0) piso.error = "Informe de 0 a 100"
            else { ConfigShopeeApi.definirPiso(this, valor / 100.0); aviso("Piso salvo.") }
        }
        card.botaoSecundario("Comissões e desempenho da conta") {
            startActivity(android.content.Intent(this, RoiShopeeActivity::class.java))
        }
        card.textoMuted("Preço, desconto e comissão aparecem somente na conferência interna. Nunca entram no vídeo ou na legenda.")
    }
}
