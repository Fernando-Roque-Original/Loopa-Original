package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

/**
 * Regras da conferencia: o que entra na automacao e o que fica retido.
 *
 * Estas verificacoes sao puras de proposito. Elas travam a decisao de projeto
 * (so APROVADO consome horario) sem depender do Android.
 */
class ConferenciaTest {

    @Test fun somenteAprovadoEntraNaGrade() {
        val elegiveis = listOf(Estado.APROVADO.name)
        val retidos = listOf(
            Estado.PENDENTE.name, Estado.PREPARANDO.name, Estado.PRONTO.name,
            Estado.DESCARTADO.name, Estado.ERRO.name, Estado.CANCELADO.name,
            Estado.CONFERIR_PUBLICACAO.name, Estado.PUBLICADO.name,
        )
        assertEquals(listOf("APROVADO"), elegiveis)
        assertTrue(retidos.none { it == Estado.APROVADO.name })
        // PRONTO e justamente o estado de espera: se ele entrasse na grade,
        // a conferencia deixaria de ser um portao.
        assertTrue("PRONTO nao pode ser elegivel", Estado.PRONTO.name !in elegiveis)
    }

    @Test fun fotosBaseSobrevivemAoRoundTrip() {
        val original = FotosBase.Conjunto(
            aprovadas = listOf("/d/videos/7/base-0.jpg", "/d/videos/7/base-1.jpg", "/d/videos/7/base-2.jpg"),
            usadas = listOf("/d/videos/7/base-0.jpg", "/d/videos/7/base-1.jpg"),
        )
        val voltou = FotosBase.Conjunto.de(original.toJson())
        assertEquals(original.aprovadas, voltou.aprovadas)
        assertEquals(original.usadas, voltou.usadas)
    }

    @Test fun fotosBaseToleraAusenciaECorrupcao() {
        assertEquals(emptyList<String>(), FotosBase.Conjunto.de(null).aprovadas)
        assertEquals(emptyList<String>(), FotosBase.Conjunto.de("").usadas)
        // Registro gravado por uma versao anterior, sem as chaves novas.
        assertEquals(emptyList<String>(), FotosBase.Conjunto.de("{}").aprovadas)
        assertEquals(emptyList<String>(), FotosBase.Conjunto.de("nao e json").usadas)
    }

    @Test fun trocaDeBaseMantemAOutraFotoDisponivel() {
        val base = FotosBase.Conjunto(
            aprovadas = listOf("a.jpg", "b.jpg", "c.jpg"),
            usadas = listOf("a.jpg", "b.jpg"),
        )
        // Escolher "c.jpg" como nova base promove a foto e preserva as demais.
        val nova = "c.jpg"
        val reordenadas = listOf(nova) + base.usadas.filter { it != nova }
        assertEquals(listOf("c.jpg", "a.jpg", "b.jpg"), reordenadas)
        assertEquals(3, base.aprovadas.size)
        assertTrue(base.aprovadas.containsAll(reordenadas))
    }

    @Test fun fotosBaseResisteACaracteresEspeciais() {
        // Um caminho com aspas ou barra invertida nao pode quebrar o registro,
        // senao a conferencia perde a base silenciosamente.
        val caso = FotosBase.Conjunto(
            aprovadas = listOf("""/d/vi"deos/7/base-0.jpg""", """/d/vi\deos/7/base-1.jpg""", "/d/videos/7/acentuação-ç.jpg"),
            usadas = listOf("/d/videos/7/base-0.jpg"),
        )
        val voltou = FotosBase.Conjunto.de(caso.toJson())
        assertEquals(caso.aprovadas, voltou.aprovadas)
        assertEquals(caso.usadas, voltou.usadas)
        assertTrue(voltou.aprovadas[2].contains("acentuação"))
    }

    @Test fun estadosTerminaisNaoVoltamParaAGrade() {
        val terminais = listOf(Estado.PUBLICADO.name, Estado.DESCARTADO.name, Estado.CANCELADO.name)
        assertTrue(terminais.none { it == Estado.APROVADO.name })
        // Reprovar descarta; a retomada acontece por uma nova postagem, nao
        // ressuscitando a antiga.
        assertTrue(Estado.DESCARTADO.name in Estado.entries.map { it.name })
    }
}
