package br.fabricaafiliados.autonomo

import java.security.MessageDigest

/** Evidência da montagem, vinculada ao MP4, produto, fala, legenda e fotos usados. */
internal object LiberacaoLocal {
    private val origens = setOf("LOCAL_OFFLINE", "LOCAL_GEMINI_AUDITADA")

    fun registrar(item: PostagemAgendada, motor: String, fotosDoProduto: Boolean,
                  roteiroValidado: Boolean, vozOffline: Boolean, vozGeminiAuditada: Boolean = false): String? {
        if (motor !in setOf("local", OrdemGeracao.MOTOR_LOCAL_GEMINI) || !fotosDoProduto || !roteiroValidado) return null
        val origem = when {
            vozOffline -> "LOCAL_OFFLINE"
            motor == OrdemGeracao.MOTOR_LOCAL_GEMINI && vozGeminiAuditada -> "LOCAL_GEMINI_AUDITADA"
            else -> return null
        }
        return assinatura(item)?.let { "$origem:$it" }
    }

    fun confere(item: PostagemAgendada): Boolean {
        val prova = item.validacaoLocal ?: return false
        val origem = prova.substringBefore(':')
        return origem in origens && assinatura(item)?.let { prova == "$origem:$it" } == true
    }

    fun semConferencia(cfg: ConfigPostagemMassa, item: PostagemAgendada): Boolean =
        cfg.dispensarConferenciaLocal && confere(item)

    fun copiarEvidencia(origem: PostagemAgendada, copia: PostagemAgendada): String? {
        if (!confere(origem) || origem.produtoId != copia.produtoId || origem.videoSha256 != copia.videoSha256 ||
            origem.roteiro != copia.roteiro || origem.legenda != copia.legenda) return null
        return assinatura(copia)?.let { "${requireNotNull(origem.validacaoLocal).substringBefore(':')}:$it" }
    }

    private fun assinatura(item: PostagemAgendada): String? {
        if (item.id <= 0 || item.produtoId <= 0 || item.videoUri.isNullOrBlank() ||
            item.videoSha256?.matches(Regex("[a-f0-9]{64}")) != true ||
            item.roteiro.isNullOrBlank() || item.legenda.isNullOrBlank() || item.fotosBase.isNullOrBlank()) return null
        val dados = listOf(item.id.toString(), item.produtoId.toString(), requireNotNull(item.videoUri),
            requireNotNull(item.videoSha256), requireNotNull(item.roteiro), requireNotNull(item.legenda), requireNotNull(item.fotosBase))
            .joinToString("") { "${it.length}:$it" }
        return MessageDigest.getInstance("SHA-256").digest(dados.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
