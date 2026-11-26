package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Calibração automática assistida por ADB.
 *
 * Em vez de exigir que o operador toque na tela para cada um dos 20 boxes,
 * este receptor é comandado por broadcasts do `adb`:
 *
 * ```
 * adb shell am broadcast -a br.fabricaafiliados.autonomo.CALIBRAR \
 *     --es acao capturar --es box live_video
 * adb shell am broadcast -a br.fabricaafiliados.autonomo.CALIBRAR \
 *     --es acao dump
 * ```
 *
 * A captura varre a árvore de acessibilidade da tela atual, encontra o elemento
 * que melhor casa com os metadados conhecidos do box, e grava as coordenadas
 * **reais** medidas no aparelho — nunca as estimadas da calibração de PC.
 *
 * O resultado é persistido em [BoxRepositorio], que já é lido pela detecção em
 * tempo de execução, e o resumo é gravado em `filesDir/calibracao_auto.json`
 * para ser puxado pelo host via `adb pull`.
 */
class CalibracaoRemotaReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val acao = intent.getStringExtra("acao") ?: "capturar"
        val svc = ShopeeAutoPosterService.instancia
        if (svc == null) {
            FabricaLog.w(TAG, "Serviço de acessibilidade inativo: calibração remota ignorada.")
            return
        }
        FabricaLog.i(TAG, "Comando remoto recebido: acao=$acao box=${intent.getStringExtra("box")}")

        when (acao) {
            "teste_album" -> if (BuildConfig.DEBUG) svc.testarSelecaoGaleria(intent.getLongExtra("id", 0), apenasLista = true)
            "teste_galeria" -> if (BuildConfig.DEBUG) svc.testarSelecaoGaleria(intent.getLongExtra("id", 0))
            "conferir" -> svc.mostrarConferenciaPronta(intent.getLongExtra("id", 0))
            "flow" -> if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) svc.iniciarFlow(intent.getLongExtra("id", 0))
            "capturar" -> {
                val nomeBox = intent.getStringExtra("box")
                if (nomeBox.isNullOrBlank()) {
                    FabricaLog.w(TAG, "Informe --es box <nome> para capturar.")
                    return
                }
                val pacote = intent.getStringExtra("pacote") ?: MacroPadraoShopee.PACOTE_SHOPEE
                // O receiver não pode segurar o processo por muito tempo, então o
                // trabalho corre no escopo do próprio serviço de acessibilidade.
                svc.calibrarBoxRemoto(nomeBox, pacote)
            }
            "dump" -> svc.despejarArvoreRemota(intent.getStringExtra("pacote") ?: MacroPadraoShopee.PACOTE_SHOPEE)
            "listar" -> svc.listarCalibracaoRemota()

            /**
             * Registra um box por coordenadas medidas fora da árvore de acessibilidade.
             *
             * Necessário para controles desenhados em Canvas (ex.: o switch
             * "Rótulo de conteúdo gerado por IA", que a Shopee não expõe como nó).
             * As coordenadas vêm em PIXELS da tela e são convertidas para 0..1.
             *
             * adb shell am broadcast -a ...CALIBRAR --es acao pixel \
             *     --es box rotulo_ia --ei px 911 --ei py 1296 --ei pw 144 --ei ph 94
             */
            "pixel" -> {
                val nome = intent.getStringExtra("box")
                if (nome.isNullOrBlank()) {
                    FabricaLog.w(TAG, "Informe --es box <nome> para registrar por pixel.")
                    return
                }
                svc.calibrarBoxPorPixel(
                    nomeBox = nome,
                    px = intent.getIntExtra("px", -1),
                    py = intent.getIntExtra("py", -1),
                    pw = intent.getIntExtra("pw", -1),
                    ph = intent.getIntExtra("ph", -1),
                    corRgb = intent.getIntExtra("cor", -1).takeIf { it >= 0 },
                    usarGesto = intent.getBooleanExtra("gesto", false),
                )
            }

            "tap" -> if (BuildConfig.DEBUG) {
                svc.tocarRemoto(intent.getIntExtra("px", -1), intent.getIntExtra("py", -1))
            }
            "deslizar" -> if (BuildConfig.DEBUG) {
                svc.deslizarRemoto(
                    intent.getIntExtra("x1", -1),
                    intent.getIntExtra("y1", -1),
                    intent.getIntExtra("x2", -1),
                    intent.getIntExtra("y2", -1),
                    intent.getLongExtra("duracao", 350L),
                )
            }
            "voltar" -> if (BuildConfig.DEBUG) {
                svc.voltarRemoto()
            }
            "manter_tela" -> if (BuildConfig.DEBUG) {
                svc.manterTelaRemoto(intent.getIntExtra("minutos", 15))
            }

            "config_ia" -> if (BuildConfig.DEBUG) {
                val pendente = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val provedor = Provedor.valueOf(intent.getStringExtra("provedor") ?: Provedor.OPENAI_COMPATIVEL.name)
                        val modelo = intent.getStringExtra("modelo").orEmpty().trim()
                        val endpoint = intent.getStringExtra("endpoint").orEmpty().trim()
                        val token = intent.getStringExtra("token").orEmpty().trim()
                        val fbProvedor = intent.getStringExtra("fb_provedor")?.takeIf { it.isNotBlank() }?.let(Provedor::valueOf)
                        val fbModelo = intent.getStringExtra("fb_modelo").orEmpty().trim()
                        val fbEndpoint = intent.getStringExtra("fb_endpoint").orEmpty().trim()
                        val fbToken = intent.getStringExtra("fb_token").orEmpty().trim()

                        val appCtx = context.applicationContext
                        val segredos = Segredos(appCtx)
                        val dao = FabricaDb.obter(appCtx).dao()
                        val atual = dao.config() ?: ConfiguracaoApp()
                        val agora = System.currentTimeMillis()
                        val alias = segredos.salvar(token)
                        dao.salvarConfig(
                            atual.copy(
                                provedor = provedor.name,
                                modelo = modelo,
                                endpoint = endpoint,
                                credencialAlias = alias,
                                chaveValidadaEm = agora,
                                consentimentoEm = atual.consentimentoEm ?: agora,
                                setupCompleto = true,
                            )
                        )
                        if (atual.credencialAlias.isNotEmpty() && atual.credencialAlias != alias) {
                            segredos.remover(atual.credencialAlias)
                        }
                        if (fbProvedor != null && fbModelo.isNotBlank() && fbToken.isNotBlank()) {
                            FallbackIa.salvar(appCtx, fbProvedor, fbModelo, fbEndpoint, fbToken)
                        }
                        val validou = runCatching { ClienteIa.deConfiguracao(appCtx, requireNotNull(dao.config())).validarChave() }
                        FabricaLog.i(TAG, "config_ia aplicada: primario=$provedor/$modelo fallback=${FallbackIa.resumo(appCtx)} validou=${validou.isSuccess} erro=${validou.exceptionOrNull()?.message}")
                    } catch (e: Exception) {
                        FabricaLog.e(TAG, "Falha em config_ia: ${e.message}")
                    } finally {
                        pendente.finish()
                    }
                }
            }

            "limpar_ia" -> if (BuildConfig.DEBUG) {
                val pendente = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val appCtx = context.applicationContext
                        val dao = FabricaDb.obter(appCtx).dao()
                        val atual = dao.config()
                        if (atual != null) {
                            if (atual.credencialAlias.isNotEmpty()) Segredos(appCtx).remover(atual.credencialAlias)
                            dao.salvarConfig(
                                atual.copy(
                                    modelo = "",
                                    endpoint = "",
                                    credencialAlias = "",
                                    chaveValidadaEm = null,
                                    setupCompleto = false,
                                )
                            )
                        }
                        FallbackIa.limpar(appCtx)
                        FabricaLog.i(TAG, "Credenciais de IA (primária e fallback) removidas.")
                    } finally {
                        pendente.finish()
                    }
                }
            }

            "limpar" -> {
                BoxRepositorio.restaurarPadroes(context)
                FabricaLog.i(TAG, "Boxes calibrados removidos; padrões restaurados.")
            }
            else -> FabricaLog.w(TAG, "Ação desconhecida: $acao")
        }
    }

    companion object {
        const val TAG = "CalibracaoAuto"
        const val ACAO = "br.fabricaafiliados.autonomo.CALIBRAR"
    }
}
