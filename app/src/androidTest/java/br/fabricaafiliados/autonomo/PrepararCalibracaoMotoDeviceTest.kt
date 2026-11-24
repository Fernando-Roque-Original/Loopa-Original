package br.fabricaafiliados.autonomo

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Opt-in: prepara apenas mídia sintética para calibrar a galeria, sem produto ou postagem no banco. */
class PrepararCalibracaoMotoDeviceTest {
    @Test fun prepararGaleriaDoMotoSemPublicarOuGerar() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("prepararCalibracaoMoto") == "true")
        require(Build.MODEL.contains("g54", true)) { "Este preparo é exclusivo do Moto G54." }
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        MacroPadraoShopee.garantirMacroPadrao(c)
        val db = FabricaDb.obter(c)
        val macro = requireNotNull(db.dao().macroPorNomeEPacote("Moto G54", MacroPadraoShopee.PACOTE_SHOPEE))
        PerfisMacro.ativar(c, macro.id)
        assertEquals(macro.id, Configuracoes.macroDePublicacao(c))
        val registro = File(c.filesDir, "preparo-calibracao-moto.json")
        val arquivo = File(c.cacheDir, "calibracao-moto.mp4")
        try {
            val sessao = com.arthenica.ffmpegkit.FFmpegKit.executeWithArguments(arrayOf(
                "-nostdin", "-y", "-f", "lavfi", "-i", "color=c=blue:s=720x1280:r=30:d=10.1",
                "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-movflags", "+faststart", arquivo.path))
            check(com.arthenica.ffmpegkit.ReturnCode.isSuccess(sessao.returnCode)) { sessao.output }
            VideoRenderEngine.validarClipeFlow(arquivo)
            if (registro.exists()) {
                check(InstrumentationRegistry.getArguments().getString("atualizarMidiaCalibracao") == "true") {
                    "O preparo já existe; reutilize a mídia registrada."
                }
                val uri = android.net.Uri.parse(JSONObject(registro.readText()).getString("videoUri"))
                arquivo.inputStream().use { entrada ->
                    requireNotNull(c.contentResolver.openOutputStream(uri, "wt")).use(entrada::copyTo)
                }
                println("MIDIA_CALIBRACAO_ATUALIZADA_720P_10S uri=$uri")
            } else {
                val uri = VideoRenderEngine(c).exportar(arquivo, "FAB-CALIBRACAO-MOTO-G54.mp4")
                registro.writeText(JSONObject().put("macroId", macro.id).put("videoUri", uri.toString())
                    .put("nome", "FAB-CALIBRACAO-MOTO-G54.mp4").put("sintetico", true).toString())
                println("PREPARO_MOTO_OK macro=${macro.id} uri=$uri semPublicacao semProdutoNoBanco")
            }
        } finally { arquivo.delete() }
    }
}
