package br.fabricaafiliados.autonomo

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Teste opt-in: só consulta textual sintética; não salva chaves nem gera mídia/publicações. */
class ProvedoresIaDeviceTest {
    @Test fun informaEstadoLocalDoAprendizadoSemModificarDados() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        val dao = FabricaDb.obter(c).dao()
        val fim = System.currentTimeMillis() / 1000L
        val conversoes = dao.conversoes(fim - 90 * 86400L, fim + 3600L)
        val padroes = AprendizadoRoiIa.carregarPadroes(dao)
        inst.sendStatus(0, Bundle().apply { putString("stream",
            "\nROI LOCAL: conversoes=${conversoes.size}; padroes=${padroes.size}; API=${ConfigShopeeApi.ativa(c)}; sincronizacaoPeriodica=${SincronizadorShopee.periodico(c)}\n") })
    }
    @Test fun seteSlotsRespondemIndividualmenteSemFallbackESemAlterarCredenciais() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("validarIas") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        val cfg = FabricaDb.obter(c).dao().config()
        val antes = ProvedoresIa.salvos(c, cfg)
        val principal = ProvedoresIa.principal(c, cfg)
        assertEquals(7, antes.size)
        assertEquals(SlotIa.RIVER, principal)
        val falhas = mutableListOf<String>()
        for (slot in SlotIa.entries) {
            val perfil = antes.getValue(slot)
            val resultado = try {
                val cliente = ClienteIa(perfil.provedor, perfil.modelo, perfil.endpoint, Segredos(c).ler(perfil.alias), slot = slot)
                cliente.validarChave()
                "OK"
            } catch (e: Exception) {
                // Nunca inclui resposta remota, URL autenticada, mensagem bruta ou chave no relatório.
                val codigo = (e as? FalhaHttpIaException)?.codigoHttp
                "FALHA " + (codigo?.let { "HTTP $it" } ?: e.javaClass.simpleName)
            }
            inst.sendStatus(0, Bundle().apply { putString("stream", "\nIA ${slot.titulo}: $resultado\n") })
            if (resultado != "OK") falhas += "${slot.titulo}: $resultado"
        }
        assertEquals(antes, ProvedoresIa.salvos(c, cfg))
        assertEquals(principal, ProvedoresIa.principal(c, cfg))
        assertTrue("Provedores com pendência: ${falhas.joinToString("; ")}", falhas.isEmpty())
    }
}
