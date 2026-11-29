package br.fabricaafiliados.autonomo

/** Direção editorial e verificações apenas para conteúdo novo; pacotes antigos continuam válidos. */
internal object RoteiroUgc {
    const val CTA = "Clica no carrinho."
    private val palavras = Regex("""[\p{L}\p{N}]+(?:[.,'-][\p{L}\p{N}]+)*""")
    fun contarCta(texto: String): Int = Regex("\\b(?:clica|clique|toca|toque)\\s+no\\s+carrinho\\b")
        .findAll(RegrasUgc.removerAcentos(texto).lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ")).count()
    private val cliches = Regex("""\b(?:voce precisa conhecer|voce nao vai acreditar|vai mudar (?:a|sua) vida|qualidade e praticidade|ideal para qualquer ocasiao|perfeito para voce|nao fique de fora)\b""")
    private val depoimento = Regex("""\b(?:eu (?:comprei|testei|uso|adorei|amei)|aqui em casa|depois que comprei|minha experiencia)\b""")
    private val marcacoes = Regex("""(?iu)\[[^\]]+]|\([^)]*(?:voz|pausa|tom|cena)[^)]*\)|\b(?:gancho|detalhe(?:/uso)?|cta|demonstra[cç][aã]o|encerramento|cena\s*\d|voz\s+(?:feminina|masculina)|dire[cç][aã]o\s+de\s+voz)\s*:|<[^>]+>""")

    fun validar(c: ConteudoUgc) {
        val total = palavras.findAll(c.roteiro).count()
        require(total in 18..32) {
            "Reescreva a fala em 18 a 32 palavras, preferindo 22 a 28, para caber em cerca de 10 segundos sem acelerar nem cortar o CTA. Atualize também as cenas."
        }
        val normalizado = RegrasUgc.removerAcentos(c.roteiro).lowercase(java.util.Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        require(!cliches.containsMatchIn(normalizado)) {
            "Troque a frase genérica por um gancho específico deste produto e um detalhe comprovado ligado ao uso."
        }
        require(!depoimento.containsMatchIn(normalizado)) {
            "Retire o depoimento de uso inventado; apresente o produto sem alegar experiência pessoal."
        }
        require(!marcacoes.containsMatchIn(c.roteiro)) {
            "A fala deve conter somente palavras para locução, sem rótulos, instruções de cena, pausas ou tags."
        }
        require(c.cenas.size == 3) {
            "Divida a fala em exatamente três cenas: gancho, detalhe/uso e CTA, reproduzindo o roteiro inteiro."
        }
        PlanoNarracao.validar(c.roteiro, c.cenas)
        require(contarCta(c.roteiro) == 1) { "O CTA deve aparecer uma única vez, somente no encerramento." }
        require(palavras.findAll(c.cenas.first().texto).count() <= 10) {
            "Encurte o gancho para até 10 palavras; deixe o detalhe para a segunda cena."
        }
        require(palavras.findAll(c.cenas[1].texto).count() >= 5) {
            "Desenvolva a segunda cena com um detalhe comprovado e sua relação com o uso, sem apenas repetir o gancho."
        }
        require(c.cenas.last().texto.trim() == CTA) {
            "A terceira cena deve conter somente o CTA exato: $CTA"
        }
    }

    val instrucao = """
        DIREÇÃO EDITORIAL UGC — FALA DE PESSOA, NÃO LEITURA DE CATÁLOGO:
        Planeje silenciosamente dois ganchos diferentes e escolha o mais específico para ESTE produto; devolva somente a versão final.
        Antes de escrever, escolha UM detalhe comprovado nas fotos recebidas ou nas especificações verificáveis e UMA situação concreta em que ele importa. Se faltarem dados, fale da finalidade básica do objeto; não preencha a lacuna com adjetivos ou recursos inventados.
        Construa uma micro-história em exatamente três cenas de fala, com 18 a 32 palavras no total (alvo: 22 a 28, incluindo CTA), para cerca de 10 segundos em ritmo natural:
        1. GANCHO: frase curta, até 10 palavras, que já identifica o nome comum do produto e desperta interesse por uma situação, escolha ou detalhe específico. Pode ser pergunta, contraste ou observação direta; não use sempre a mesma fórmula. Sem gritar, anunciar uma lista ou dizer apenas "olha esse produto".
        2. DETALHE/USO: conecte UM atributo comprovado a UMA utilidade concreta em uma frase falável. Mostre por que aquele detalhe interessa a quem vê. Não enumere especificações nem repita o gancho. A fala deve combinar com o produto que aparece na tela, sem dizer "veja funcionar" se só temos fotos.
        3. CTA: termine com "$CTA" UMA ÚNICA VEZ em uma cena própria, clima conclusao, sem palavras depois. Nunca use o CTA no gancho ou no detalhe.
        Para maior impacto, abra com uma observação curta de até seis palavras; faça o desenvolvimento acrescentar uma informação visível em vez de repetir o nome do produto. Alterne perguntas, contrastes e observações entre produtos, sem uma fórmula fixa. Alvo de 20 a 24 palavras para terminar a locução até 9,7 segundos com voz natural.
        Prefira "esse", "essa", "pra" quando soar natural, frases ligadas entre si e vocabulário de conversa. Não use depoimento pessoal fictício, chavão de vendedor ou entusiasmo vazio. Evite "você precisa conhecer", "você não vai acreditar", "vai mudar sua vida", "qualidade e praticidade", "ideal para qualquer ocasião" e "perfeito para você".
        Não transforme finalidade em promessa absoluta: sem "nunca mais", "resolve tudo" ou resultado garantido. Não invente dor do público, desempenho, sensação tátil, resistência ou experiência de uso a partir da aparência.
        Exemplo de construção, SOMENTE se houver prova de dois compartimentos: "Organizador pra separar os talheres? São dois compartimentos pra manter cada tipo no seu lugar, sem misturar as peças na gaveta. Clica no carrinho."
        Outro exemplo, SOMENTE se alças reguláveis estiverem comprovadas: "Mochila pra acompanhar sua rotina? As alças reguláveis permitem ajustar a altura antes de sair, sem complicar a escolha. Clica no carrinho."
        Não copie os exemplos nem seus atributos em outro produto. Se for kit, encaixe a quantidade obrigatória na fala sem transformá-la em catálogo.
        Faça uma leitura mental em voz alta e revise antes de responder: cada frase acrescenta algo? O detalhe tem prova? Soa como alguém falando? Cabe no tempo sem atropelar o final?
        direcao_voz: indique voz feminina ou masculina em PT-BR e uma direção curta adequada ao produto, com intenção por trecho: curiosidade no gancho, clareza no detalhe e convite no CTA. Fala desde t=0, próxima, confiante e com energia; sem voz de locutor de varejo, gritos ou pressa artificial.
        Nas cenas, use curioso ou tensao no gancho, precisao ou processo no detalhe, conclusao no CTA. Pontuação simples, pausa breve só entre ideias; evite reticências que alongam a locução. Não narre os rótulos GANCHO, DETALHE/USO e CTA, nem tempos ou instruções.
    """.trimIndent()
}
