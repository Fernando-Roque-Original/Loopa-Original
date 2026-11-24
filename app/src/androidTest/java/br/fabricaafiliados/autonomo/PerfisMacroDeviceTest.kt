package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Banco em memória, arquivos e preferências isolados. Nenhum toque ou publicação na Shopee. */
class PerfisMacroDeviceTest {
    private suspend fun isolado(bloco: suspend (Context, FabricaDb) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefixo = "teste-perfis-${System.nanoTime()}"
        val dir = File(base.cacheDir, prefixo).apply { mkdirs() }
        val arquivosPrefs = mutableSetOf<String>()
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$prefixo-$name".also(arquivosPrefs::add), mode)
        }
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try { bloco(c, db) }
        finally { db.close(); dir.deleteRecursively(); arquivosPrefs.forEach(base::deleteSharedPreferences) }
    }

    @Test fun migraNomeSemPerderIdPassosCoordenadasOuTemplatesLegados() = runBlocking {
        isolado { c, db ->
            val passos = MacroPadraoShopee.obterPassos().map { it.copy(esperaMs = it.esperaMs + 321, x = .37f) }
            val id = db.salvarMacro(Macro(nome = MacroPadraoShopee.NOME_LEGADO, pacote = MacroPadraoShopee.PACOTE_SHOPEE), passos)
            Configuracoes.definirMacroDePublicacao(c, id)
            c.getSharedPreferences("operacao", 0).edit().putInt("versaoMacroShopee", 4).commit()
            val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            val template = try { BoxRepositorio.salvarTemplateBitmap(c, "criar", bmp, macroId = null) } finally { bmp.recycle() }
            BoxRepositorio.salvar(c, MacroPadraoShopee.BOXES_PADRAO.getValue("criar").copy(x = .23f, templateArquivo = template), macroId = null)
            assertEquals(id, MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8"))
            assertEquals("Redmi Note 8", db.dao().macro(id)!!.nome)
            assertEquals(passos.mapIndexed { i, p -> p.copy(macroId = id, ordem = i) }, db.dao().passos(id))
            assertEquals(id, Configuracoes.macroDePublicacao(c))
            assertEquals(.23f, BoxRepositorio.obter(c, "criar", id)!!.x, .0001f)
            val lido = requireNotNull(BoxRepositorio.carregarTemplateBitmap(c, BoxRepositorio.obter(c, "criar", id)!!.templateArquivo))
            try { assertEquals(Color.RED, lido.getPixel(0, 0)) } finally { lido.recycle() }
            val moto = db.dao().macroPorNome("Moto G54")!!
            assertNotEquals(id, moto.id)
            assertEquals(0, BoxRepositorio.quantidadeCalibrados(c, moto.id))
            assertEquals(2, db.dao().macros().first().size)
        }
    }

    @Test fun alternaPerfisSemVazarCacheCoordenadasTemplatesOuResetEntreEles() = runBlocking {
        isolado { c, db ->
            val note = MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8")
            val moto = db.dao().macroPorNome("Moto G54")!!.id
            fun calibrar(id: Long, x: Float, cor: Int): String {
                val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(cor) }
                val arquivo = try { requireNotNull(BoxRepositorio.salvarTemplateBitmap(c, "criar", bmp, id)) } finally { bmp.recycle() }
                BoxRepositorio.salvar(c, MacroPadraoShopee.BOXES_PADRAO.getValue("criar").copy(x = x, templateArquivo = arquivo), id)
                return arquivo
            }
            val tNote = calibrar(note, .20f, Color.RED)
            val tMoto = calibrar(moto, .70f, Color.GREEN)
            assertNotEquals(tNote, tMoto)
            PerfisMacro.ativar(c, moto, db)
            assertEquals(.70f, BoxRepositorio.obter(c, "criar")!!.x, .0001f)
            MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8")
            assertEquals(moto, Configuracoes.macroDePublicacao(c))
            PerfisMacro.ativar(c, note, db)
            assertEquals(.20f, BoxRepositorio.obter(c, "criar")!!.x, .0001f)
            assertEquals(.70f, BoxRepositorio.obter(c, "criar", moto)!!.x, .0001f)
            BoxRepositorio.restaurarPadroes(c, moto)
            assertEquals(0, BoxRepositorio.quantidadeCalibrados(c, moto))
            assertEquals(.20f, BoxRepositorio.obter(c, "criar", note)!!.x, .0001f)
            BoxRepositorio.restaurarPadroes(c, note)
            MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8")
            assertEquals(0, BoxRepositorio.quantidadeCalibrados(c, note))
            val verde = requireNotNull(BoxRepositorio.carregarTemplateBitmap(c, tMoto))
            try { assertEquals(Color.GREEN, verde.getPixel(0, 0)) } finally { verde.recycle() }
        }
    }

    @Test fun cadastroValidaNomeEAdicionaBaseSemTrocarMacroAtiva() = runBlocking {
        isolado { c, db ->
            val externaMesmoNome = db.salvarMacro(Macro(nome = "redmi note 8", pacote = "com.android.settings"), listOf(PassoMacro(tipo = "DELAY")))
            val note = MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8")
            assertNotEquals(externaMesmoNome, note)
            val novo = PerfisMacro.adicionar(c, "  Galaxy A55  ", db)
            assertEquals("Galaxy A55", db.dao().macro(novo)!!.nome)
            assertEquals(note, Configuracoes.macroDePublicacao(c))
            assertEquals(MacroPadraoShopee.obterPassos().size, db.dao().passos(novo).size)
            assertEquals(0, BoxRepositorio.quantidadeCalibrados(c, novo))
            for (invalido in listOf("", "   ", "gALaxy A55", "redmi NOTE 8", "x".repeat(81))) {
                try { PerfisMacro.adicionar(c, invalido, db); fail("Nome inválido aceito: $invalido") }
                catch (_: IllegalArgumentException) { }
            }
            assertEquals(4, db.dao().macros().first().size)
            val externa = db.salvarMacro(Macro(nome = "Outro app", pacote = "com.android.settings"), listOf(PassoMacro(tipo = "DELAY")))
            try { PerfisMacro.ativar(c, externa, db); fail("Aceitou macro externa") } catch (_: IllegalArgumentException) { }
            assertEquals(note, Configuracoes.macroDePublicacao(c))
            PerfisMacro.ativar(c, novo, db)
            assertEquals(novo, Configuracoes.macroDePublicacao(c))
        }
    }

    @Test fun inicializacaoConcorrenteNaoDuplicaBasesNemSobrescreveEdicao() = runBlocking {
        isolado { c, db ->
            val ids = coroutineScope { listOf(async { MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8") },
                async { MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8") }).map { it.await() } }
            assertEquals(ids[0], ids[1])
            assertEquals(2, db.dao().macros().first().size)
            val macro = db.dao().macro(ids.first())!!
            val editados = db.dao().passos(macro.id).reversed().map { it.copy(esperaMs = 4321) }
            db.salvarMacro(macro, editados)
            MacroPadraoShopee.garantirMacroPadrao(c, banco = db, modelo = "Redmi Note 8")
            assertEquals(editados.map { it.tipo to it.esperaMs }, db.dao().passos(macro.id).map { it.tipo to it.esperaMs })
        }
    }
}
