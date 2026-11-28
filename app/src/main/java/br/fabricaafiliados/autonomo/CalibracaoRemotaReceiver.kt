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
                        val appCtx = context.applicationContext
                        val dao = FabricaDb.obter(appCtx).dao()
                        val atual = dao.config()
                        val agora = System.currentTimeMillis()
                        ProvedoresIa.sincronizarLegado(appCtx, atual)

                        val provedorExtra = intent.getStringExtra("provedor")
                        val modelo = intent.getStringExtra("modelo").orEmpty().trim()
                        val endpoint = intent.getStringExtra("endpoint").orEmpty().trim()
                        val token = intent.getStringExtra("token").orEmpty().trim()
                        val aliasExistente = intent.getStringExtra("alias").orEmpty().trim()
                        val slotInformado = SlotIa.deId(intent.getStringExtra("slot"))
                        val definirPrincipal = if (intent.hasExtra("definir_principal")) {
                            intent.getBooleanExtra("definir_principal", true)
                        } else {
                            true
                        }
                        val principalExplicito = SlotIa.deId(intent.getStringExtra("principal"))

                        var validouPrimario: Result<Unit>? = null
                        if (token.isNotBlank() || aliasExistente.isNotBlank()) {
                            val provedor = provedorExtra?.takeIf { it.isNotBlank() }?.let(Provedor::valueOf)
                                ?: slotInformado?.provedor ?: Provedor.OPENAI_COMPATIVEL
                            val slot = slotInformado ?: SlotIa.deConfig(provedor.name, endpoint)
                            val modeloEfetivo = modelo.ifBlank { slot.modeloPadrao }
                            val endpointEfetivo = if (slot == SlotIa.GEMINI) "" else endpoint.ifBlank { slot.endpointPadrao }
                            if (token.isNotBlank()) {
                                validouPrimario = runCatching {
                                    ClienteIa(slot.provedor, modeloEfetivo, endpointEfetivo, token).validarChave()
                                }
                                ProvedoresIa.salvarSlot(
                                    c = appCtx,
                                    slot = slot,
                                    modelo = modeloEfetivo,
                                    endpoint = endpointEfetivo,
                                    token = token,
                                    definirPrincipal = definirPrincipal,
                                    agora = agora,
                                    cfgAtual = atual,
                                )
                            } else if (aliasExistente.isNotBlank()) {
                                val segredoLido = runCatching { Segredos(appCtx).ler(aliasExistente) }.getOrNull()
                                validouPrimario = if (!segredoLido.isNullOrBlank()) {
                                    runCatching {
                                        ClienteIa(slot.provedor, modeloEfetivo, endpointEfetivo, segredoLido).validarChave()
                                    }
                                } else {
                                    Result.failure(IllegalStateException("Alias não encontrado no cofre."))
                                }
                                if (validouPrimario.isSuccess) {
                                    ProvedoresIa.salvarSlotComAlias(
                                        c = appCtx,
                                        slot = slot,
                                        modelo = modeloEfetivo,
                                        endpoint = endpointEfetivo,
                                        alias = aliasExistente,
                                        definirPrincipal = definirPrincipal,
                                        agora = agora,
                                        cfgAtual = atual,
                                    )
                                }
                            }
                        }

                        val fbProvedor = intent.getStringExtra("fb_provedor")?.takeIf { it.isNotBlank() }?.let(Provedor::valueOf)
                        val fbModelo = intent.getStringExtra("fb_modelo").orEmpty().trim()
                        val fbEndpoint = intent.getStringExtra("fb_endpoint").orEmpty().trim()
                        val fbToken = intent.getStringExtra("fb_token").orEmpty().trim()
                        if (fbProvedor != null && fbModelo.isNotBlank() && fbToken.isNotBlank()) {
                            FallbackIa.salvar(appCtx, fbProvedor, fbModelo, fbEndpoint, fbToken)
                        }

                        if (principalExplicito != null) {
                            ProvedoresIa.definirPrincipal(appCtx, dao, principalExplicito, agora = agora)
                        } else {
                            ProvedoresIa.espelharPrincipalNoBanco(
                                c = appCtx,
                                dao = dao,
                                marcarSetupCompleto = true,
                                registrarConsentimento = true,
                                agora = agora,
                            )
                        }
                        val validou = validouPrimario ?: runCatching {
                            ClienteIa.deConfiguracao(appCtx, requireNotNull(dao.config())).validarChave()
                        }
                        FabricaLog.i(
                            TAG,
                            "config_ia aplicada: ${ProvedoresIa.resumo(appCtx, dao.config())} validou=${validou.isSuccess} erro=${validou.exceptionOrNull()?.message}"
                        )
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
                        ProvedoresIa.limparTodos(appCtx)
                        FabricaLog.i(TAG, "Credenciais de IA (todos os provedores) removidas.")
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
