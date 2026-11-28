package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Opt-in: abre Gemini e anexa imagens sintéticas. NUNCA toca em Enviar/Gerar nem aceita Share/Compartilhar. */
@RunWith(AndroidJUnit4::class)
class ReferenciasGeminiShareDeviceTest {
    @Test fun confereAnexosNaInterfaceSemGerar() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirAnexosGemini") == "true")
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        repeat(60) { if (ShopeeAutoPosterService.instancia == null) delay(250) }
        val svc = requireNotNull(ShopeeAutoPosterService.instancia) { "Acessibilidade não conectada." }
        check(!svc.estaOcupado()) { "Outra automação em execução." }
        check(FabricaDb.obter(c).dao().producaoAtual() == null) { "Há produção autorizada pendente." }
        val id = System.currentTimeMillis()
        val dir = File(c.cacheDir, "share-referencias-$id").apply { mkdirs() }
        val uris = mutableListOf<Uri>()
        val ui = FlowInterface(svc, GeminiAutomatico.PACOTE)
        try {
            val fotos = (1..3).map { i ->
                File(dir, "$i.png").also { f ->
                    val b = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
                    try { b.eraseColor(0xff000000.toInt() or (i * 0x303030)); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    finally { b.recycle() }
                }
            }
            var confirmacaoPendente = false
            suspend fun compartilhar(anexos: List<Uri>): Boolean {
                c.startActivity(ReferenciasGemini.intent(anexos, "Teste de anexos. Não gerar nem enviar."))
                repeat(60) {
                    val nos = ui.todosNos()
                    val botao = MonitorGemini.botaoConfirmarShare(nos)
                    if (botao != null) {
                        // Share pode enviar imediatamente. Este teste só prepara o rascunho.
                        assertNull(EnvioGemini.localizar(nos))
                        confirmacaoPendente = true
                        return false
                    }
                    if (nos.any { it.editable } && ReferenciasGemini.anexosConfirmados(nos, anexos.size)) return true
                    delay(500)
                }
                File(c.filesDir, "teste-referencias-nos.txt").writeText(ui.todosNos().joinToString("\n") {
                    "${it.resourceId} | ${it.contentDesc} | ${it.texto}"
                })
                return false
            }
            uris += fotos.map { FlowRepositorio.exportarFoto(c, id, it, preservarOutras = true) }
            val multiplo = runCatching { compartilhar(uris.toList()) }.getOrDefault(false)
            var pranchaConfirmada = false
            if (!multiplo && !confirmacaoPendente) {
                val prancha = ReferenciasGemini.prancha(c, id, fotos)
                val uri = FlowRepositorio.exportarFoto(c, id, prancha, preservarOutras = true)
                uris += uri
                pranchaConfirmada = compartilhar(listOf(uri))
            }
            val resumo = "MULTIPLO=$multiplo PRANCHA=$pranchaConfirmada FOTOS=3 CONFIRMACAO_ENVIO_PENDENTE=$confirmacaoPendente SEM_ENVIO=true"
            File(c.filesDir, "teste-referencias-gemini.txt").writeText(resumo)
            FabricaLog.i("TesteReferencias", resumo)
            assertTrue(resumo, multiplo || pranchaConfirmada || confirmacaoPendente)
        } finally {
            uris.forEach { c.contentResolver.delete(it, null, null) }
            FotosBase.limpar(c, id)
            dir.deleteRecursively()
            // Descarta o compositor sem enviar nada; apenas volta ao painel.
            c.startActivity(android.content.Intent(c, PainelActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
