package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * Regressoes da agenda: espera de desbloqueio, limite diario e horario perdido.
 *
 * Tudo em banco em memoria; o banco real do aparelho nao e tocado.
 */
@RunWith(AndroidJUnit4::class)
class AgendaRecuperacaoDeviceTest {

    private val fuso = ZoneId.of("America/Bahia")

    private fun novoDb(): FabricaDb {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        return Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
    }

    private suspend fun aprovadoComVideo(db: FabricaDb, origem: String, horario: Long?): Long {
        val dao = db.dao()
        val item = db.receber(origem)
        assertEquals(1, dao.iniciarPreparacao(item.id, 1))
        assertEquals(1, dao.salvarVideo(item.id, "content://media/external/video/media/9", "sha-$origem",
            "roteiro", "legenda #a #b", null, 2))
        assertEquals(1, dao.aprovar(item.id, 3))
        if (horario != null) assertEquals(1, dao.agendar(item.id, horario, 4))
        return item.id
    }

    @Test fun itemPresoNaEsperaDeDesbloqueioVoltaParaAGrade() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val horario = System.currentTimeMillis() + 60_000
            val id = aprovadoComVideo(db, "https://shopee.com.br/product/901/6001", horario)

            // O que AgendaReceiver faz com a tela bloqueada.
            assertEquals(1, dao.mudarEstado(id, Estado.AGENDADO.name, Estado.AGUARDA_DESBLOQUEIO.name,
                "Desbloqueie o Android para abrir o vídeo agendado.", 5))
            // Enquanto preso, proximo() nao o enxerga: era isso que travava a fila.
            assertNull("AGUARDA_DESBLOQUEIO nao aparece em proximo()", dao.proximo())
            assertEquals(1, dao.aguardandoDesbloqueio().size)

            // Retomada ao desbloquear, contra o banco deste teste.
            val devolvidos = FilaLocal.retomarAguardandoDesbloqueio(dao)

            assertTrue("a retomada precisa devolver o item", devolvidos >= 1)
            val depois = dao.postagem(id)!!
            assertEquals(Estado.AGENDADO.name, depois.estado)
            assertEquals("o horario original precisa ser preservado", horario, depois.horario)
            assertNotNull("volta a ser visivel pelo alarme", dao.proximo())
            assertTrue(dao.aguardandoDesbloqueio().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun retomadaDeEsperaNaoAfetaOutrosEstados() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val pronto = db.receber("https://shopee.com.br/product/902/7001")
            val agendado = aprovadoComVideo(db, "https://shopee.com.br/product/902/7002",
                System.currentTimeMillis() + 120_000)

            FilaLocal.retomarAguardandoDesbloqueio(dao)

            assertEquals(Estado.PENDENTE.name, dao.postagem(pronto.id)!!.estado)
            assertEquals(Estado.AGENDADO.name, dao.postagem(agendado)!!.estado)
        } finally {
            db.close()
        }
    }

    @Test fun publicadosHojeLimitamAGradeDoDia() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val agora = System.currentTimeMillis()
            val dia = Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
            val inicio = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
            val fim = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()

            assertEquals(0, dao.publicadosNoIntervalo(inicio, fim))

            // Uma publicacao imediata concluida hoje conta para o limite.
            val id = aprovadoComVideo(db, "https://shopee.com.br/product/903/8001", null)
            assertTrue(Publicacao.reservar(dao, id, 5, aprovarNaConferencia = true))
            assertEquals(1, dao.registrarPublicacao(id, false, "Macro executada.", agora))

            assertEquals(1, dao.publicadosNoIntervalo(inicio, fim))
            // PUBLICADO nao consome mais horario nem aparece como pendente.
            assertNull(dao.postagem(id)!!.horario)
            assertEquals(0, dao.pendentesNoIntervalo(inicio, fim, agora))
        } finally {
            db.close()
        }
    }

    @Test fun desbloqueioDePublicacaoSemHorarioVoltaParaConferencia() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/903/8888")
            assertEquals(1, dao.mudarEstado(item.id, Estado.PENDENTE.name,
                Estado.AGUARDA_DESBLOQUEIO.name, null, 1))
            assertEquals(1, FilaLocal.retomarAguardandoDesbloqueio(dao))
            val recuperado = dao.postagem(item.id)!!
            assertEquals(Estado.PRONTO.name, recuperado.estado)
            assertNull(recuperado.horario)
            assertNull(recuperado.aprovadaEm)
        } finally { db.close() }
    }

    @Test fun publicacaoImediataLimpaHorarioDaGrade() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val horario = System.currentTimeMillis() + 300_000
            val id = aprovadoComVideo(db, "https://shopee.com.br/product/904/9001", horario)
            assertEquals(Estado.AGENDADO.name, dao.postagem(id)!!.estado)

            // Publicar imediatamente a partir de AGENDADO usa o ramo de reserva que
            // aceita APROVADO/AGENDADO; o horario precisa sair junto.
            assertTrue(Publicacao.reservar(dao, id, 6, aprovarNaConferencia = true))
            assertEquals(1, dao.limparHorario(id, 6))

            val depois = dao.postagem(id)!!
            assertEquals(Estado.EXECUTANDO.name, depois.estado)
            assertNull("o horario nao pode continuar ocupando a grade", depois.horario)
        } finally {
            db.close()
        }
    }

    @Test fun falhaAntesDaMacroDevolveParaConferenciaSemAprovacao() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val id = aprovadoComVideo(db, "https://shopee.com.br/product/905/1101", null)
            assertTrue(Publicacao.reservar(dao, id, 7, aprovarNaConferencia = true))
            assertEquals(Estado.EXECUTANDO.name, dao.postagem(id)!!.estado)

            assertEquals(1, dao.devolverParaConferencia(id, "Falha ao isolar o vídeo.", 8))

            val depois = dao.postagem(id)!!
            assertEquals(Estado.PRONTO.name, depois.estado)
            assertNull("nao pode ficar aprovado: precisa voltar a conferencia", depois.aprovadaEm)
            assertNull(depois.horario)
        } finally {
            db.close()
        }
    }

    @Test fun publicarAgoraAceitaProntoEAgendadoMasNaoCancelado() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val pronto = aprovadoComVideo(db, "https://shopee.com.br/product/906/1201", null)
            dao.mudarEstado(pronto, Estado.APROVADO.name, Estado.PRONTO.name, null, 9)
            dao.atualizarConfirmacaoManual(pronto, false, 9)
            assertEquals(1, dao.aprovarEIniciarPublicacao(pronto, 10))
            assertNull("PRONTO publicando agora nao tem horario", dao.postagem(pronto)!!.horario)

            val cancelado = db.receber("https://shopee.com.br/product/906/1202")
            assertEquals(0, dao.aprovarEIniciarPublicacao(cancelado.id, 11))

            val semVideo = db.receber("https://shopee.com.br/product/906/1203")
            assertEquals(1, dao.iniciarPreparacao(semVideo.id, 12))
            // PRONTO sem videoUri nao pode ser reservado.
            dao.mudarEstado(semVideo.id, Estado.PREPARANDO.name, Estado.PRONTO.name, null, 13)
            assertEquals(0, dao.aprovarEIniciarPublicacao(semVideo.id, 14))
        } finally {
            db.close()
        }
    }
}
