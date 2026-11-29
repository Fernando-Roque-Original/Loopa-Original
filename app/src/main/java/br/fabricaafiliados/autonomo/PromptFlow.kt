package br.fabricaafiliados.autonomo

/** As fotos comprovam a identidade; cada plano recebe uma ação e uma referência. */
internal object PromptFlow {
    private val FIEL = NivelCriatividade.FIEL
    const val NEGATIVO = "CRITICAL NEGATIVE PROMPT: ABSOLUTELY NO WATERMARKS, NO TIKTOK LOGOS, NO SHOPEE OVERLAYS, NO UI ELEMENTS, NO SOCIAL MEDIA ICONS, NO FLOATING OR LEVITATING CLOTHES OR OBJECTS, NO SUSPENDED PRODUCT IN MID-AIR. DO NOT REPRODUCE PLATFORM ARTIFACTS OR OVERLAY LOGOS FROM REFERENCE IMAGES. PRESERVE MARKINGS PRINTED ON THE PHYSICAL PRODUCT IN THEIR EXACT VISIBLE POSITION. DO NOT GENERATE THE HUMAN MODEL."
    private fun negativo(modelo: Boolean) = if (modelo) NEGATIVO.replace("DO NOT GENERATE THE HUMAN MODEL.", "ONE ADULT CLOTHING MODEL ONLY, FACE OUT OF FRAME. NO EXTRA ACCESSORIES.") else NEGATIVO

    private const val IDENTIDADE = "The attached product reference image(s) are the sole visual source of truth. Preserve its exact shape, visible color, proportions, seams, print placement and visible parts. Do not reinterpret, simplify or redesign the product. Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Only use photographed views of the same variant. If a title conflicts with an image, prioritize the actual visible image. A still photo proves appearance, not an action: never demonstrate a function, elasticity or result without source evidence. NEVER show clothes or objects floating: keep natural support and realistic contact shadows. Never include prices, discounts, product ratings or review scores."
    private const val TEXTO = "No added text, subtitles, lettering or promotional overlays. The final editor adds CONFIRA JÁ, at most two uppercase words, centered in the safe zone. The SEO post caption is separate metadata, never narration or on-screen subtitles."
    private const val ARCO = "UGC editorial arc from a first-person observational viewpoint: HOOK, DETAIL, CLOSING. Give each cut a narrative purpose tied to the approved speech and the visible product, never randomly repeating catalogue photos. Maintain continuity of product and setting."

    private fun regras(nivel: NivelCriatividade, modelo: Boolean = false) = listOf(
        IDENTIDADE, DirecaoComercial.REFERENCIAS,
        if (modelo) DirecaoComercial.MODELO else DirecaoComercial.MAOS,
        DirecaoComercial.SEM_TEXTURA,
        if (nivel == FIEL) "NO CLOSE-UPS OF ANY KIND, including moderate close-ups; keep the complete photographed silhouette in every shot." else "Use wide and medium shots; a gentle approach must retain the product's recognizable silhouette, never isolate its surface.",
        DirecaoComercial.ritmo(nivel), ARCO, TEXTO,
    ).joinToString("\n")

    private fun validar(produto: String, roteiro: String, direcaoVoz: String = "") {
        require(produto.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        SanitizadorComercial.exigirSeguro(direcaoVoz)
        LinguagemProduto.exigirNatural(roteiro, produto)
    }

    private fun audioGemini(roteiro: String, direcaoVoz: String, nivel: NivelCriatividade): String {
        val tom = if (nivel == NivelCriatividade.CRIATIVO) "Sound like an enthusiastic creator: engaged, lively and clear." else "Sound interested in the hook, clear in the explanation, inviting in the CTA."
        return listOf(
            "AUDIO REQUIRED: one continuous Brazilian Portuguese (pt-BR) voice-over. Start speaking at time zero, no greeting or opening silence. $tom No shouting or artificial urgency. Speak the supplied narration exactly once, without truncation, paraphrasing, adding words or speeding through the ending. Do not restart the sentence after a cut. The shopping-cart call to action occurs ONCE, only at the end; never echo or repeat it. Use brief natural idea pauses. Finish speaking before 9.7s. No music, sound effects, subtitles or visible speaker.",
            "Voice direction (delivery only): ${direcaoVoz.trim().ifBlank { "Conversational, confident and clear" }}",
            "Speak only this Brazilian Portuguese narration, without reading instructions: ${roteiro.trim()}",
        ).joinToString("\n")
    }

    fun gemini(produto: String, visual: String, roteiro: String, direcaoVoz: String = "", nivel: NivelCriatividade = FIEL): String {
        require(visual.isNotBlank() && roteiro.isNotBlank())
        validar(produto, roteiro, direcaoVoz)
        return listOf(
            "Create a single 10-second vertical 9:16 photorealistic UGC product commercial, 720x1280, 30 fps, filmed with a handheld phone. NO FADE-IN.",
            regras(nivel), DirecaoComercial.TEMPOS, audioGemini(roteiro, direcaoVoz, nivel), NEGATIVO,
        ).joinToString("\n")
    }

    fun cenas(produto: String, visual: String, roteiro: String, quantidadeCenas: Int = 2, nivel: NivelCriatividade = FIEL): List<String> {
        require(visual.isNotBlank() && roteiro.isNotBlank())
        validar(produto, roteiro)
        val total = quantidadeCenas.coerceIn(2, 3)
        val acoes = if (total == 3) listOf(
            "HOOK source: 0.0-1.5s hands quickly place the complete product on a surface, immediately visible, no fade-in. Use the strongest matching reference; preserve its photographed side. Then continue small natural hand movement with the product fully in frame.",
            "DETAIL source: start immediately, no fade-in. Use reference 2 when compatible, then reference 3 if available. Purposeful quick cuts and lateral handheld movement; hands gently reposition the product while its photographed side remains visible. No texture zoom.",
            "CLOSING source: start immediately, no fade-in. Use the clearest complete reference. Hands align the product and withdraw. Keep the final complete-product view stable for the CTA; no generated text or fade.",
        ) else listOf(
            "HOOK and DETAIL source: product visible from time zero, no fade-in. Hands quickly place it on a surface. Cut to the other compatible references, each assigned to its own wide/medium shot. Keep simple natural hand interaction and handheld camera motion. No texture zoom.",
            "DETAIL and CLOSING source: start immediately on another matching reference, no fade-in. 0.0-3.0s purposeful cuts between photographed views; 3.0-6.0s hands align the complete product, then withdraw for a steady closing. No generated text or fade.",
        )
        return acoes.mapIndexed { i, acao -> listOf(
            "Create a 6-second vertical 9:16 photorealistic UGC product video, 720x1280, 30 fps, scene ${i+1} of $total.",
            regras(nivel), "Silent video: no speech, music or sound effects; one continuous narration is added in post.", acao, NEGATIVO,
        ).joinToString("\n") }
    }

    fun storyboardComercial(produto: String, visual: String, roteiro: String = "", cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL, roupaComModelo: Boolean = false): String {
        validar(produto, roteiro)
        return listOf(
            "Create a single vertical 9:16 photorealistic UGC commercial storyboard arranged in a clean 2x3 grid (2 columns, 3 rows, 6 distinct editorial panels). Deliver exactly ONE image containing all six panels, never separate image files.",
            regras(nivel, roupaComModelo),
            "Panel 1: HOOK, complete recognizable product from the strongest matching reference. Panel 2: reinforce that hook with simple hand interaction or the same adult wearing the garment. Panel 3: DETAIL, a medium composition from reference 2 when compatible. Panel 4: another supported composition from reference 3 when compatible, never invent another side. Panel 5: reinforce the visible feature and everyday purpose. Panel 6: CLOSING, complete aligned product, stable and uncluttered. Only use photographed views. With one photo, reuse its framing with safe hand and composition changes. No texture close-ups.",
            StoryboardUgc.contexto(roteiro, cenas),
            "Strictly no text, no watermarks, no labels, no faces, no UI or panel numbers. Preserve the original physical product print.", negativo(roupaComModelo),
        ).filter(String::isNotBlank).joinToString("\n")
    }

    fun videoComercialStoryboard(produto: String, visual: String, roteiro: String, direcaoCinematografica: String = "", cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL, roupaComModelo: Boolean = false): String {
        validar(produto, roteiro)
        require(roteiro.isNotBlank())
        return listOf(
            "Transform the attached 2x3 storyboard into one 10-second photorealistic vertical 9:16 UGC commercial, 30 fps. Follow all 6 storyboard scenes in sequence, one full-frame shot at a time, never the grid, borders or panel labels. First frame: complete recognizable product, no fade-in.",
            if (roupaComModelo) DirecaoComercial.MODELO else DirecaoComercial.MAOS,
            DirecaoComercial.SEM_TEXTURA, DirecaoComercial.ritmo(nivel),
            "Preserve exact shape, color, print and proportions. No hidden angles, invented operation or extra products. HOOK panels 1-2 (0-1.5s), DETAIL panels 3-5 (1.5-7s), CLOSING panel 6 (7-10s). Animate real simple actions from the panels, not a static slideshow. Final editor adds CONFIRA JÁ and fade at 10.0s.",
            StoryboardUgc.contexto(roteiro, cenas),
            "Silent commercial video (no speech, music or sound effects; voice-over is added in post). No added text.", negativo(roupaComModelo),
        ).joinToString("\n")
    }

    fun videoStoryboard(produto: String, visual: String, roteiro: String, direcaoVoz: String, gerador: GeradorStoryboard, cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL, roupaComModelo: Boolean = false): String {
        val base = videoComercialStoryboard(produto, visual, roteiro, cenas = cenas, nivel = nivel, roupaComModelo = roupaComModelo)
        if (gerador == GeradorStoryboard.FLOW) return base
        validar(produto, roteiro, direcaoVoz)
        // A fala aparece só uma vez no pedido de vídeo, evitando eco entre JSON editorial e locução.
        val planoNarracao = PlanoNarracao.resolver(roteiro, cenas)
        val climas = planoNarracao.mapIndexed { i, c -> ClimaCena.resolver(c, i, planoNarracao.size).codigo }.joinToString(", ")
        val semFalaDuplicada = base.replace(StoryboardUgc.contexto(roteiro, cenas),
            "EDITORIAL SEQUENCE: 1-2 HOOK, 3-5 DETAIL, 6 CLOSING. Delivery beats: $climas. Photos remain the sole visual evidence. Never draw this narration as text.")
        return semFalaDuplicada.replace("Silent commercial video (no speech, music or sound effects; voice-over is added in post).", audioGemini(roteiro, direcaoVoz, nivel))
    }

    /** Flow recebe três pedidos independentes; todos usam a mesma imagem 2×3 já salva. */
    fun videosStoryboardFlow(produto: String, visual: String, roteiro: String, cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL, roupaComModelo: Boolean = false): List<String> {
        require(visual.isNotBlank() && roteiro.isNotBlank())
        validar(produto, roteiro)
        val partes = listOf(
            "HOOK: animate ONLY panels 1-2. Show the complete recognizable product immediately, no fade-in. Reinforce the hook with safe natural movement. Keep the opening action within the first 1.5 seconds.",
            "DETAIL: animate ONLY panels 3-5 in their order. Use purposeful cuts between supported photographed views, no texture zoom or invented operation.",
            "CLOSING: animate ONLY panel 6. Align the complete product and hold a stable uncluttered composition for the closing call to action.",
        )
        val contexto = StoryboardUgc.contexto(roteiro, cenas)
        return partes.mapIndexed { i, parte -> listOf(
            "Create a single 6-second vertical 9:16 photorealistic UGC product video, 720x1280, 30 fps, scene ${i + 1} of 3, from the attached 2x3 storyboard image.",
            "This is one separate clip for a later edit, not the entire commercial. Use the SAME supplied storyboard; do not generate another storyboard image. Render one full-frame shot at a time, never the grid, borders or panel labels.",
            regras(nivel, roupaComModelo), parte, contexto,
            "Silent commercial video (no speech, music or sound effects; one continuous voice-over is added in post). Animate simple real actions, not a static slideshow. No generated text or fade.",
            negativo(roupaComModelo),
        ).joinToString("\n") }
    }

    fun corrigir(prompt: String, motivos: List<String>, nivel: NivelCriatividade = FIEL): String {
        if (motivos.isEmpty()) return prompt
        return prompt + "\nMANDATORY VISUAL CORRECTION FOR A NEW GENERATION:\n" +
            "Correct only differences supported by the reference photos; never invent hidden details or an action. Keep instant opening, camera motion and purposeful cuts. ${DirecaoComercial.SEM_TEXTURA} These constraints take priority over review suggestions.\n" +
            motivos.mapIndexed { i, motivo -> "${i+1}. ${motivo.take(500)}" }.joinToString("\n")
    }
}
