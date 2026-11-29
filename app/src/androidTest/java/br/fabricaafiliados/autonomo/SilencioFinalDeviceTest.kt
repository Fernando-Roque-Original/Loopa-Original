package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Sinal conhecido com início mudo, "fala" e cauda muda; sem rede, TTS ou banco. */
class SilencioFinalDeviceTest {
    @Test fun vozExternaComWhisperRetiraInicioEPreservaQuatroSegundosFinais() = validarVozExterna(true)
    @Test fun vozExternaSemWhisperRetiraInicioEPreservaQuatroSegundosFinais() = validarVozExterna(false)

    private fun validarVozExterna(comWhisper: Boolean) = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.cacheDir, "teste-silencio-final-${System.nanoTime()}").apply { mkdirs() }
        try {
            val foto = foto(pasta)
            val wav = File(pasta, "fonte.wav").apply { writeBytes(wav(1, 8, 4)) }
            val palavras = if (comWhisper) listOf(PalavraWhisper("Organizador", 1.0, 3.0),
                PalavraWhisper("Clica", 7.0, 8.0), PalavraWhisper("carrinho", 8.1, 9.0)) else emptyList()
            val saida = VideoRenderEngine(c).renderizarComVozExterna(listOf(foto),
                "Organizador pra separar os talheres? Clica no carrinho.", wav, pasta,
                palavrasWhisper = palavras, comLegendas = comWhisper, wavJaExtraido = wav)
            val ativo = File(pasta, if (comWhisper) "voz-gemini-aparado.wav" else "fala-ativa.wav")
            val env = requireNotNull(SincronizadorLegendaVoz.analisarWav(ativo))
            assertTrue("Início deveria sair: $env", env.inicioFalaSeg < 0.15)
            assertTrue("Cauda final deveria permanecer: $env", env.duracaoTotalSeg - env.fimFalaSeg >= 3.9)
            assertTrue("Fala precisa permanecer inteira: $env", env.fimFalaSeg - env.inicioFalaSeg >= 7.9)
            validarSaida(saida, pasta, 12.0, "externa-whisper-$comWhisper")
        } finally { pasta.deleteRecursively() }
    }

    @Test fun tresTrechosOfflinePreservamCaudaDoUltimoNaMontagem() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.cacheDir, "teste-trechos-final-${System.nanoTime()}").apply { mkdirs() }
        try {
            val plano = listOf(CenaNarracao("Organizador pra separar os talheres?", "curioso"),
                CenaNarracao("São dois compartimentos para manter cada tipo no seu lugar.", "precisao"),
                CenaNarracao("Clica no carrinho.", "conclusao"))
            val originais = listOf(Triple(1, 2, 2), Triple(1, 2, 2), Triple(1, 4, 5)).mapIndexed { i, (inicio, fala, fim) ->
                File(pasta, "original-$i.wav").apply { writeBytes(wav(inicio, fala, fim)) }
            }
            val wav = File(pasta, "fala.wav")
            val render = VideoRenderEngine(c)
            render.prepararNarracao(plano, originais, wav)
            val env = requireNotNull(SincronizadorLegendaVoz.analisarWav(wav))
            assertTrue("Cauda do CTA precisa permanecer: $env", env.duracaoTotalSeg - env.fimFalaSeg >= 4.9)
            val intermediario = requireNotNull(SincronizadorLegendaVoz.analisarWav(File(pasta, "voz-cena-0.wav")))
            assertTrue("Pausa interna deve ser curta: $intermediario", intermediario.duracaoTotalSeg - intermediario.fimFalaSeg < 0.3)
            val saida = render.renderizarComAudio(listOf(foto(pasta)), plano.joinToString(" ") { it.texto },
                wav, pasta, adicionarTrilhaInstrumental = false)
            validarSaida(saida, pasta, 13.0, "trechos-offline")
        } finally { pasta.deleteRecursively() }
    }

    private fun validarSaida(saida: File, pasta: File, duracaoMin: Double, nome: String) {
        val info = requireNotNull(FFprobeKit.getMediaInformation(saida.path).mediaInformation)
        val duracao = info.duration.toDouble()
        assertTrue("Duração não pode ser reduzida à fala: $duracao", duracao >= duracaoMin)
        val wav = File(pasta, "saida-extraida.wav")
        val extracao = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-i", saida.path,
            "-vn", "-ar", "24000", "-ac", "1", "-c:a", "pcm_s16le", wav.path))
        assertTrue(extracao.output, ReturnCode.isSuccess(extracao.returnCode))
        val env = requireNotNull(SincronizadorLegendaVoz.analisarWav(wav))
        assertTrue("MP4 precisa manter a cauda silenciosa: $env", env.duracaoTotalSeg - env.fimFalaSeg >= 3.9)
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val evidencias = File(alvo.filesDir, "homologacao-silencio-final").apply { mkdirs() }
        saida.copyTo(File(evidencias, "$nome.mp4"), overwrite = true)
        File(evidencias, "$nome.txt").writeText("duracao=$duracao\nenvelope=$env\n")
        println("SILENCIO_FINAL_OK $nome duracao=$duracao envelope=$env")
    }

    private fun foto(pasta: File): File = File(pasta, "foto.png").also { f ->
        val b = Bitmap.createBitmap(320, 560, Bitmap.Config.ARGB_8888)
        try {
            b.eraseColor(0xff275577.toInt())
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { b.recycle() }
    }

    private fun wav(inicio: Int, fala: Int, fim: Int): ByteArray {
        val taxa = 24000
        val amostras = taxa * (inicio + fala + fim)
        return ByteBuffer.allocate(44 + amostras * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + amostras * 2); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(taxa); putInt(taxa * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(amostras * 2)
            repeat(amostras) { i ->
                val ativo = i >= inicio * taxa && i < (inicio + fala) * taxa
                putShort(if (ativo) (sin(2 * PI * 440 * i / taxa) * 7000).toInt().toShort() else 0)
            }
        }.array()
    }
}
