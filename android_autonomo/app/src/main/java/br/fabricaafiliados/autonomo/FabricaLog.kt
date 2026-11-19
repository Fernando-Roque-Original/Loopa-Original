package br.fabricaafiliados.autonomo

import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Monitoramento, métricas e logs unificados da Fábrica Shopee Autônoma.
 *
 * Todos os módulos (BoxDetector, ShopeeAutoPosterService, MacroEngine,
 * ProducaoWorker, SetupWizardActivity e TesteAutomatico) gravam na tag
 * única [TAG] (`FabricaAuto`) com métricas estruturadas de:
 * - Tempo por etapa
 * - Taxa de sucesso na detecção de boxes
 * - Contagem de falhas por tipo
 * - Screenshots automáticos em caso de falha
 */
internal object FabricaLog {
    const val TAG = "FabricaAuto"

    data class RegistroEtapa(
        val nome: String,
        val duracaoMs: Long,
        val sucesso: Boolean,
        val detalhe: String = "",
        val timestampMs: Long = System.currentTimeMillis(),
    )

    class SessaoMetricas(val nomeSessao: String) {
        val inicioMs: Long = System.currentTimeMillis()
        val etapas = CopyOnWriteArrayList<RegistroEtapa>()
        val boxesTentados = AtomicInteger(0)
        val boxesEncontrados = AtomicInteger(0)
        val deteccoesPorMetodo = ConcurrentHashMap<String, AtomicInteger>()
        val falhasPorTipo = ConcurrentHashMap<String, AtomicInteger>()
        val screenshotsFalha = CopyOnWriteArrayList<String>()

        fun registrarEtapa(nome: String, duracaoMs: Long, sucesso: Boolean, detalhe: String = "") {
            etapas.add(RegistroEtapa(nome, duracaoMs, sucesso, detalhe))
            val status = if (sucesso) "OK" else "FALHA"
            i("Metricas", "Etapa [$nome] $status em ${duracaoMs}ms${if (detalhe.isNotBlank()) " · $detalhe" else ""}")
        }

        fun registrarDeteccaoBox(nomeBox: String, encontrado: Boolean, metodo: String?) {
            boxesTentados.incrementAndGet()
            if (encontrado) {
                boxesEncontrados.incrementAndGet()
                val chave = metodo ?: "DESCONHECIDO"
                deteccoesPorMetodo.computeIfAbsent(chave) { AtomicInteger(0) }.incrementAndGet()
            } else {
                registrarFalha("box_nao_encontrado", "Box '$nomeBox' não localizado")
            }
        }

        fun registrarFalha(tipo: String, detalhe: String) {
            falhasPorTipo.computeIfAbsent(tipo) { AtomicInteger(0) }.incrementAndGet()
            w("Falha", "tipo=$tipo | $detalhe")
        }

        fun registrarScreenshot(arquivo: File?) {
            if (arquivo != null && arquivo.isFile) {
                screenshotsFalha.add(arquivo.absolutePath)
                i("Screenshot", "Screenshot de falha salvo em: ${arquivo.absolutePath} (${arquivo.length()} bytes)")
            }
        }

        fun duracaoTotalMs(): Long = (System.currentTimeMillis() - inicioMs).coerceAtLeast(0L)

        fun taxaSucessoBoxes(): Double {
            val tentados = boxesTentados.get()
            if (tentados == 0) return 100.0
            return (boxesEncontrados.get().toDouble() / tentados.toDouble()) * 100.0
        }

        fun resumoFormatado(): String = buildString {
            val totalSeg = duracaoTotalMs() / 1000.0
            appendLine("=== RESUMO [$nomeSessao] (${String.format(Locale.ROOT, "%.1fs", totalSeg)}) ===")
            val tentados = boxesTentados.get()
            val encontrados = boxesEncontrados.get()
            appendLine(
                "Boxes: $encontrados/$tentados (${String.format(Locale.ROOT, "%.1f%%", taxaSucessoBoxes())})"
            )
            if (deteccoesPorMetodo.isNotEmpty()) {
                val metodos = deteccoesPorMetodo.entries.sortedBy { it.key }
                    .joinToString(", ") { "${it.key}=${it.value.get()}" }
                appendLine("Métodos: $metodos")
            }
            if (etapas.isNotEmpty()) {
                appendLine("Etapas:")
                for (e in etapas) {
                    val icone = if (e.sucesso) "OK" else "ERR"
                    appendLine("  [$icone] ${e.nome}: ${e.duracaoMs}ms${if (e.detalhe.isNotBlank()) " (${e.detalhe})" else ""}")
                }
            }
            if (falhasPorTipo.isNotEmpty()) {
                val falhas = falhasPorTipo.entries.sortedBy { it.key }
                    .joinToString(", ") { "${it.key}=${it.value.get()}" }
                appendLine("Falhas por tipo: $falhas")
            }
            if (screenshotsFalha.isNotEmpty()) {
                appendLine("Screenshots de falha (${screenshotsFalha.size}):")
                screenshotsFalha.forEach { appendLine("  - $it") }
            }
        }.trimEnd()
    }

    @Volatile
    var sessaoAtual: SessaoMetricas = SessaoMetricas("padrao")
        private set

    fun iniciarSessao(nome: String): SessaoMetricas {
        val nova = SessaoMetricas(nome)
        sessaoAtual = nova
        i("Sessao", "Nova sessão de monitoramento iniciada: $nome")
        return nova
    }

    fun d(modulo: String, mensagem: String) {
        logSeguro(Log.DEBUG, "[$modulo] $mensagem", null)
    }

    fun i(modulo: String, mensagem: String) {
        logSeguro(Log.INFO, "[$modulo] $mensagem", null)
    }

    fun w(modulo: String, mensagem: String, erro: Throwable? = null) {
        logSeguro(Log.WARN, "[$modulo] $mensagem", erro)
    }

    fun e(modulo: String, mensagem: String, erro: Throwable? = null) {
        logSeguro(Log.ERROR, "[$modulo] $mensagem", erro)
    }

    /**
     * Em testes unitários JVM, `android.util.Log` não está mockado e lança
     * RuntimeException ("Method i in android.util.Log not mocked"). Fazemos
     * fallback silencioso para stdout nos testes locais sem afetar o Android.
     */
    private fun logSeguro(nivel: Int, msg: String, erro: Throwable?) {
        try {
            when (nivel) {
                Log.DEBUG -> Log.d(TAG, msg)
                Log.INFO -> Log.i(TAG, msg)
                Log.WARN -> if (erro != null) Log.w(TAG, msg, erro) else Log.w(TAG, msg)
                else -> if (erro != null) Log.e(TAG, msg, erro) else Log.e(TAG, msg)
            }
        } catch (_: RuntimeException) {
            val pref = when (nivel) {
                Log.DEBUG -> "D"
                Log.INFO -> "I"
                Log.WARN -> "W"
                else -> "E"
            }
            println("$pref/$TAG: $msg")
            if (erro != null) println("$pref/$TAG: ${erro.message}")
        }
    }
}
