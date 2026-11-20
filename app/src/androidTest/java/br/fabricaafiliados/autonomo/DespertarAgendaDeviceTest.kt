package br.fabricaafiliados.autonomo

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.UiAutomation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/** Opt-in: usa alarme real e tela apagada, mas banco/prefs próprios e URI inválida antes da macro. */
@RunWith(AndroidJUnit4::class)
class DespertarAgendaDeviceTest {
    private val instrumentacao get() = InstrumentationRegistry.getInstrumentation()
    private val base get() = instrumentacao.targetContext
    private val ui get() = instrumentacao.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    private fun shell(comando: String) {
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(comando)).use { it.readBytes() }
    }

    private suspend fun conectar(): ShopeeAutoPosterService {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirTesteDespertar") == "true")
        assertFalse("O ensaio exige o bloqueio sem senha informado pelo dono.",
            base.getSystemService(KeyguardManager::class.java).isDeviceSecure)
        val componente = "br.fabricaafiliados.autonomo/br.fabricaafiliados.autonomo.ShopeeAutoPosterService"
        val existentes = Settings.Secure.getString(base.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        check(componente in existentes) { "Habilite a acessibilidade antes do ensaio." }
        val anterior = ShopeeAutoPosterService.instancia
        for (servicos in listOf(existentes.filter { it != componente }, existentes)) {
            val valor = servicos.joinToString(":")
            check(valor.all { it.isLetterOrDigit() || it in ".:/_" })
            shell(if (valor.isEmpty()) "settings delete secure enabled_accessibility_services"
                else "settings put secure enabled_accessibility_services $valor")
        }
        return withContext(Dispatchers.Main) {
            withTimeout(15_000L) {
                while (ShopeeAutoPosterService.instancia == null || ShopeeAutoPosterService.instancia === anterior) delay(100)
                requireNotNull(ShopeeAutoPosterService.instancia).also { check(!it.estaOcupado()) }
            }
        }
    }

    @Test fun alarmeRealAcordaAntesDeReservarPublicacaoESemExecutarMacro() = runBlocking {
        val svc = conectar()
        val prefixo = "teste-despertar-${System.nanoTime()}"
        val c = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$prefixo-$name", mode)
        }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        val am = base.getSystemService(AlarmManager::class.java)
        check(am.canScheduleExactAlarms()) { "Permita os alarmes exatos antes do ensaio." }
        val acao = "${base.packageName}.TESTE_DESPERTAR.${System.nanoTime()}"
        val recebido = CompletableDeferred<Unit>()
        val trabalho = AtomicReference<Job?>()
        var id = 0L
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pendente = goAsync()
                trabalho.set(CoroutineScope(Dispatchers.IO).launch {
                    try {
                        assertFalse("O alarme precisa chegar com a tela apagada.",
                            base.getSystemService(PowerManager::class.java).isInteractive)
                        AgendaReceiver().processarAlarme(c, db.dao()) { alvo, agora ->
                            assertEquals(id, alvo)
                            // O URI inválido falha antes de qualquer alteração de MediaStore ou
                            // execução de macro; ainda exercita a preparação real da publicação.
                            assertEquals(Publicacao.Resultado.FALHOU,
                                Publicacao.executar(c, alvo, agora, banco = db))
                        }
                        recebido.complete(Unit)
                    } catch (e: Throwable) { recebido.completeExceptionally(e)
                    } finally { pendente.finish() }
                })
            }
        }
        val pi = PendingIntent.getBroadcast(base, 0, Intent(acao).setPackage(base.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ContextCompat.registerReceiver(base, receiver, IntentFilter(acao), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val dao = db.dao()
            dao.salvarConfig(ConfiguracaoApp(setupCompleto = true, agendaLigada = true))
            Configuracoes.definirMacroDePublicacao(c, Long.MAX_VALUE)
            val item = db.receber("https://shopee.com.br/product/99001/99001")
            id = item.id
            assertEquals(1, dao.iniciarPreparacao(id, 1))
            assertEquals(1, dao.salvarVideo(id, "content://teste-despertar/sem-video", "sha-teste", "roteiro", "legenda", null, 2))
            assertEquals(1, dao.aprovar(id, 3))
            assertEquals(1, dao.agendar(id, System.currentTimeMillis() - 1_000L, 4))
            shell("input keyevent KEYCODE_HOME")
            shell("input keyevent KEYCODE_SLEEP")
            withTimeout(3_000L) { while (base.getSystemService(PowerManager::class.java).isInteractive) delay(100) }
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 2_000L, pi)
            withTimeout(20_000L) { recebido.await() }
            trabalho.get()?.join()
            assertTrue("A publicação precisa ter acordado e liberado a tela.", svc.telaLivre())
            val depois = requireNotNull(dao.postagem(id))
            assertEquals("Falha controlada de mídia devolve para conferência, sem publicar.", Estado.PRONTO.name, depois.estado)
            assertTrue(depois.detalhe.orEmpty().contains("URI"))
            assertNull(depois.publicadaEm)
            assertNull(depois.aprovadaEm)
            withContext(Dispatchers.Main) { assertFalse(svc.estaOcupado()) }
            println("DESPERTAR_ALARME_OK tela_ligada=true bloqueio=false estado=${depois.estado} sem_macro=true")
        } finally {
            am.cancel(pi)
            pi.cancel()
            base.unregisterReceiver(receiver)
            trabalho.get()?.cancelAndJoin()
            db.close()
            base.deleteSharedPreferences("$prefixo-operacao")
            shell("input keyevent KEYCODE_WAKEUP")
        }
    }

    @Test fun reservaImpedeConcorrenciaEEntregaEnergiaAteOFinallyDaMacro() = runBlocking {
        val svc = conectar()
        val reserva = requireNotNull(svc.reservarTelaPublicacao())
        try {
            assertNull(svc.reservarTelaPublicacao())
            withContext(Dispatchers.Main) {
                assertTrue(svc.estaOcupado())
                assertFalse(svc.executarMacro(Long.MAX_VALUE, emptyMap(), aoTerminar = null))
            }
            assertTrue(svc.prepararTelaPublicacao(reserva).pronta)
            assertTrue(reserva.mantendoTelaLigada)
            val resultado = CompletableDeferred<Result<Boolean>>()
            withContext(Dispatchers.Main) {
                assertTrue(svc.executarMacro(Long.MAX_VALUE, emptyMap(), reservaTela = reserva) { resultado.complete(it) })
            }
            // A macro inexistente falha antes de abrir qualquer aplicativo. O finally
            // precisa liberar a mesma energia que recebeu da preparação da tela.
            assertTrue(withTimeout(8_000L) { resultado.await() }.isFailure)
            assertFalse(reserva.mantendoTelaLigada)
            withTimeout(3_000L) { while (svc.estaOcupado()) delay(50) }
            println("DESPERTAR_RESERVA_OK concorrencia_bloqueada=true energia_liberada=true")
        } finally { svc.liberarTelaPublicacao(reserva) }
    }
}
