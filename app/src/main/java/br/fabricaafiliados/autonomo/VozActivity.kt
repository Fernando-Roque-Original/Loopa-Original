package br.fabricaafiliados.autonomo

import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.widget.SeekBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class VozActivity : Tela() {
    private var player: MediaPlayer? = null
    private var previa: Job? = null
    private var arquivoPrevia: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        val raiz = layout("Vozes offline", "Narração do anúncio no próprio celular")
        val card = raiz.card()
        val config = ConfigVoz(this)
        val atual = config.obter()
        card.texto("Voz")
        val voz = card.seletor(VozNarracao.entries.map { it.rotulo }, VozNarracao.entries.indexOf(atual.voz))
        card.texto("Ritmo")
        val ritmo = card.seletor(RitmoVoz.entries.map { it.rotulo }, RitmoVoz.entries.indexOf(atual.ritmo))
        val velocidade = card.texto("")
        val controle = SeekBar(this).apply { max = 45; progress = ((atual.velocidade - .8f) * 100).roundToInt() }
        fun valor() = ((80 + controle.progress) / 100f).coerceIn(.8f, 1.25f)
        fun rotulo() { velocidade.text = "Velocidade base: " + String.format(Locale.forLanguageTag("pt-BR"), "%.2f×", valor()) }
        controle.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) = rotulo()
            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })
        card.addView(controle); rotulo()
        card.textoMuted("Emocional adapta a cadência a cada cena. Dora + Alex alterna os trechos. A emoção depende da escrita e do ritmo da fala.")
        card.textoMuted("Para ouvir as prévias, ajuste o volume de mídia nos botões do celular. As prévias usam o ritmo e a velocidade acima.")
        val status = card.textoMuted("")
        listOf(VozNarracao.DORA, VozNarracao.ALEX, VozNarracao.ANDROID).forEach { v ->
            card.botaoSecundario("Ouvir ${if (v == VozNarracao.ANDROID) "voz do Android" else v.name.lowercase().replaceFirstChar(Char::uppercase)}") {
                if (previa?.isActive == true) { aviso("Aguarde a prévia atual ou toque em Parar."); return@botaoSecundario }
                parar()
                val escolha = EscolhaVoz(v, valor(), RitmoVoz.entries[ritmo.selectedItemPosition])
                previa = tarefas.launch {
                    val f = File(cacheDir, "previa-voz-${System.nanoTime()}.wav")
                    arquivoPrevia = f
                    try {
                        status.text = "Preparando prévia offline…"
                        Narrador.comSessao(this@VozActivity, escolha) {
                            it.narrar("Quer conhecer este produto? Confira os detalhes no anúncio. Clica no carrinho laranja aqui embaixo.", f,
                                escolha.paraCena(0, ClimaCena.CURIOSO))
                        }
                        player = MediaPlayer().apply {
                            setDataSource(f.path); prepare()
                            setOnCompletionListener { parar(); status.text = "Prévia concluída." }
                            start()
                        }
                        status.text = "Tocando ${v.rotulo}."
                    } catch (e: CancellationException) { throw e
                    } catch (e: Exception) {
                        parar(); status.text = "Não foi possível ouvir: ${e.message}. Você pode selecionar a voz offline do Android."
                    }
                }
            }
        }
        card.botaoSecundario("Parar prévia") { previa?.cancel(); parar(); status.text = "Prévia interrompida." }
        card.botaoPrimario("Salvar voz e ritmo") {
            config.salvar(EscolhaVoz(VozNarracao.entries[voz.selectedItemPosition], valor(), RitmoVoz.entries[ritmo.selectedItemPosition]))
            aviso("Voz salva para as próximas montagens. Para um vídeo pronto, aplique pela conferência.")
            finish()
        }
    }

    private fun parar() {
        player?.release(); player = null
        arquivoPrevia?.delete(); arquivoPrevia = null
    }
    override fun onStop() { previa?.cancel(); parar(); super.onStop() }
}
