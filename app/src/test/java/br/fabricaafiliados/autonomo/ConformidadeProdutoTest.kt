package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ConformidadeProdutoTest {
    @Test fun dimensoesNarradasNaoSaoPrecosMasMoedaEPromocaoContinuamBloqueadas() {
        val medidas = listOf("Cada uma mede 45 por 70 centímetros.", "Toalha 70 por 140 cm",
            "Toalha 75 x 1,50 m", "Caixa 30 por 20 por 15 centímetros",
            "Tapete 1,50 m por 2,00 metros", "Quadro 20 × 30 cm", "Toalha 45cmX70cm")
        for (texto in medidas) {
            assertFalse(texto, SanitizadorComercial.contem(texto))
            assertTrue(texto, SanitizadorComercial.ocorrencias(texto).isEmpty())
            assertEquals(texto.trimEnd('.'), SanitizadorComercial.limpar(texto))
        }
        for (texto in listOf("Toalha por 70", "Toalha por 70 reais", "45 por 70 reais",
            "70 por 140 cm por 19.90", "70 por 140 cm, R$ 20", "70 por 140 cm com 20% OFF",
            "70 por 140 cm em 3x de 10", "70 por 140 cm barato", "70 por 140 cm cashback")) {
            assertTrue(texto, SanitizadorComercial.contem(texto))
            assertFalse(texto, SanitizadorComercial.ocorrencias(texto).isEmpty())
        }
        assertEquals("Toalha 45 por 70 centímetros", SanitizadorComercial.nomeSeguro("Toalha 45 por 70 centímetros"))
        assertTrue(EspecificacoesProduto.extrair("Medidas: 45 por 70 cm.").contains("45 por 70 cm"))
    }

    @Test fun falaDeToalhasComMedidasPassaValidacaoCompletaSemTrocarProvedor() {
        val cenas = listOf(CenaNarracao("4 unidades de toalha de rosto pra dividir a semana."),
            CenaNarracao("Cada uma mede 45 por 70 centímetros."), CenaNarracao("Clica no carrinho."))
        val fala = cenas.joinToString(" ") { it.texto }
        RegrasUgc.validarGerado(ConteudoUgc(fala,
            "4 unidades de toalha de rosto, 45 por 70 cm, pro banheiro. #toalhas #banheiro #organizacao",
            "Show the same reference product.", cenas = cenas), "Kit 4 Toalhas de Rosto")
    }

    @Test fun bloqueiaPromocaoEmTodasAsSaidasSemConfundirMedidas() {
        listOf("R$ 20", "dez reais", "20% OFF", "vinte por cento de desconto", "ganhe vinte por cento", "cupom ABC",
            "oferta relâmpago", "promoção imperdível", "barato", "3x de 10", "por 19.90", "cashback").forEach {
            assertTrue(it, SanitizadorComercial.contem(it))
        }
        listOf("Tapete 60x40 cm", "Caixa 30x20x15", "Capacidade: 1,5 L", "Voltagem: 220V", "Kit 6 copos").forEach {
            assertFalse(it, SanitizadorComercial.contem(it))
        }
    }
    @Test fun retiraValorETermosComerciaisDoTituloSemPerderNome() {
        val nome = SanitizadorComercial.nomeSeguro("Suporte de mesa barato R$ 20,00 promoção")
        assertEquals("Suporte de mesa", nome)
        assertFalse(SanitizadorComercial.contem(nome))
    }
    @Test fun removeFrasesComerciaisEPreservaSomenteTecnicaComprovada() {
        val texto = "Material: aço inox.\nPreço R$ 20,00.\nCapacidade: 1,5 L.\nVoltagem: 220V.\nMelhor do mundo.\nCompre já."
        val tecnico = EspecificacoesProduto.extrair(texto)
        assertTrue(tecnico.contains("aço inox")); assertTrue(tecnico.contains("1,5 L")); assertTrue(tecnico.contains("220V"))
        assertFalse(tecnico.contains("20,00")); assertFalse(tecnico.contains("Compre")); assertFalse(tecnico.contains("Melhor"))
        assertFalse(SanitizadorComercial.contem(SanitizadorComercial.limpar(texto)))
    }
    @Test fun restritosNaoEntramNoGarimpoEManualRecebeAviso() {
        listOf("Suplemento whey", "Kit emagrecedor", "Perfume tester", "Vinho tinto", "Vape descartável",
            "Caixa surpresa", "Tênis réplica", "Muda de roseira", "Bolo caseiro", "Cosmético milagroso").forEach {
            val r = FiltroRelevanciaProduto.avaliar(it)
            assertFalse(it, r.podeGarimpar); assertTrue(it, r.bloqueios.isNotEmpty())
        }
        assertTrue(FiltroRelevanciaProduto.avaliar("Suporte para plantas artificiais").podeGarimpar)
    }
    @Test fun distingueKitMistoIdenticoESortido() {
        val misto = FiltroRelevanciaProduto.avaliar("Kit panela + frigideira")
        assertFalse(misto.podeGarimpar); assertNull(misto.quantidade)
        val com = FiltroRelevanciaProduto.avaliar("Combo com escova e pente")
        assertFalse(com.podeGarimpar)
        val copos = FiltroRelevanciaProduto.avaliar("Kit 6 copos de vidro")
        assertTrue(copos.podeGarimpar); assertEquals(6, copos.quantidade)
        assertFalse(FiltroRelevanciaProduto.avaliar("Caneca cor aleatória").podeGarimpar)
        assertTrue(FiltroRelevanciaProduto.avaliar("10 unidades de pano").podeGarimpar)
    }
    @Test fun quantidadeObrigatoriaNaFalaELegendaEImpossivelSalvarDivergencia() {
        FiltroRelevanciaProduto.validarQuantidade("São seis copos.", 6)
        FiltroRelevanciaProduto.validarQuantidade("Kit 6 unidades #casa #cozinha", 6)
        assertThrows(IllegalArgumentException::class.java) { FiltroRelevanciaProduto.validarQuantidade("São 10 copos.", 6) }
        assertThrows(IllegalArgumentException::class.java) { FiltroRelevanciaProduto.validarQuantidade("São copos de vidro.", 6) }
        val c = ConteudoUgc("Confira os seis copos. Clica no carrinho laranja aqui embaixo",
            "Seis copos de vidro para sua cozinha #casa #cozinha", "Same reference product")
        RegrasUgc.validar(c, "Kit 6 copos de vidro")
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(c.copy(legenda = "Kit copos de vidro #casa #cozinha"), "Kit 6 copos de vidro") }
    }
    @Test fun ugcRecusaPrecoTambemNoVisualENaDirecaoDeVoz() {
        val c = ConteudoUgc("Confira o suporte. Clica no carrinho laranja aqui embaixo",
            "Suporte de mesa #casa #organizacao", "Same reference product")
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(c.copy(promptVisual = "20% desconto")) }
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(c.copy(direcaoVoz = "barato")) }
        assertThrows(IllegalArgumentException::class.java) { PromptFlow.gemini("Suporte", "Reference", "Custa 20 reais") }
    }
    @Test fun promptDeKitNumericoGaranteQuantidadeNaInstrucaoDoSistemaENoRetry() {
        val relevanciaKit = FiltroRelevanciaProduto.avaliar(
            titulo = "Kit 4 Sungas Estampadas Variadas Moda Praia e Piscina",
            descricao = "Sunga boxer masculina.\nCOMPRE TAMBÉM NO ATACADO, A PARTIR 20 PEÇAS",
        )
        assertEquals(4, relevanciaKit.quantidade)
        val instrucao = ClienteIa.montarInstrucaoCriacao(relevanciaKit)
        assertTrue(instrucao.contains("KIT NUMÉRICO OBRIGATÓRIO"))
        assertTrue(instrucao.contains("4 unidades"))
        assertTrue(instrucao.contains("4 peças"))
        assertTrue(instrucao.contains("atacado", ignoreCase = true))

        val retry = ClienteIa.montarInstrucaoCriacao(
            relevancia = relevanciaKit,
            erroAnterior = "Informe exatamente 4 unidades do kit na fala e na legenda.",
        )
        assertTrue(retry.contains("CORREÇÃO OBRIGATÓRIA"))
        assertTrue(retry.contains("Inclua literalmente \"4 unidades\" ou \"4 peças\""))

        val semKit = FiltroRelevanciaProduto.avaliar("Tapete Infantil Decorativo 118x68cm")
        assertNull(semKit.quantidade)
        assertFalse(ClienteIa.montarInstrucaoCriacao(semKit).contains("KIT NUMÉRICO OBRIGATÓRIO"))

        // Validação original permanece estrita: rejeita ausência de unidade e divergência (20 peças), aceita 4 peças/unidades.
        assertThrows(IllegalArgumentException::class.java) { FiltroRelevanciaProduto.validarQuantidade("Kit 4 sungas estampadas", 4) }
        assertThrows(IllegalArgumentException::class.java) { FiltroRelevanciaProduto.validarQuantidade("Kit 4 peças ou atacado 20 peças", 4) }
        FiltroRelevanciaProduto.validarQuantidade("Kit 4 peças de sungas estampadas para praia e piscina", 4)
    }
}

class FidelidadeVisualTest {
    @Test fun exigeTodasAsDimensoesIncluindoEmbalagemSemExtras() {
        val ok=FidelidadeVisual(true,true,true,true,true,true)
        assertTrue(ok.aprovada)
        assertFalse(ok.copy(cor=false).aprovada); assertFalse(ok.copy(formato=false).aprovada)
        assertFalse(ok.copy(estampa=false).aprovada); assertFalse(ok.copy(embalagem=false).aprovada)
        assertFalse(ok.copy(proporcao=false).aprovada); assertFalse(ok.copy(semExtras=false).aprovada)
    }

    @Test fun aprovacaoCalibradaToleraEmbalagemAusenteEConfiancaRealista() {
        val ok = FidelidadeVisual(true, true, true, true, true, true)
        assertTrue(ok.aprovadaParaVideo(true, 0.70))
        assertTrue(ok.aprovadaParaVideo(true, 0.65))
        assertFalse(ok.aprovadaParaVideo(true, 0.64))
        assertFalse(ok.aprovadaParaVideo(false, 0.95))

        // Produto fiel mostrado sem a caixa/embalagem passa com confiança >= 0.72
        val semCaixa = ok.copy(embalagem = false)
        assertTrue(semCaixa.aprovadaParaVideo(true, 0.75))
        assertFalse(semCaixa.aprovadaParaVideo(true, 0.70))

        // Produto errado (cor/formato/estampa/proporção/extras) continua reprovado
        assertFalse(ok.copy(cor = false).aprovadaParaVideo(true, 0.95))
        assertFalse(ok.copy(formato = false).aprovadaParaVideo(true, 0.95))
        assertFalse(ok.copy(estampa = false).aprovadaParaVideo(true, 0.95))
        assertFalse(ok.copy(proporcao = false).aprovadaParaVideo(true, 0.95))
        assertFalse(ok.copy(semExtras = false).aprovadaParaVideo(true, 0.95))
    }
}
