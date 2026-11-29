package br.fabricaafiliados.autonomo

/**
 * Descrições textuais não verificadas nunca substituem a referência visual.
 *
 * [NivelCriatividade.FIEL] produz exatamente os pedidos históricos. Os demais níveis
 * só afrouxam câmera, enquadramento e cenário; a identidade do produto (forma, cor,
 * estampa, proporção, apoio físico, sem extras, sem ação inventada) é a mesma em todos.
 */
internal object PromptFlow {
    private val FIEL = NivelCriatividade.FIEL

    fun videoStoryboard(produto: String, visual: String, roteiro: String, direcaoVoz: String, gerador: GeradorStoryboard, cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL): String {
        val base = videoComercialStoryboard(produto, visual, roteiro, cenas = cenas, nivel = nivel)
        if (gerador == GeradorStoryboard.FLOW) return base
        SanitizadorComercial.exigirSeguro(direcaoVoz)
        return base.replace(
            "Silent commercial video (no speech, music or sound effects; voice-over is added in post).",
            "Create a single 10-second video. " + audioGemini(roteiro, direcaoVoz, nivel)
        )
    }
    const val NEGATIVO = "CRITICAL NEGATIVE PROMPT: ABSOLUTELY NO WATERMARKS, NO TIKTOK LOGOS, NO SHOPEE OVERLAYS, NO UI ELEMENTS, NO SOCIAL MEDIA ICONS, NO FLOATING OR LEVITATING CLOTHES OR OBJECTS, NO SUSPENDED PRODUCT IN MID-AIR. DO NOT REPRODUCE PLATFORM ARTIFACTS OR OVERLAY LOGOS FROM REFERENCE IMAGES. PRESERVE MARKINGS PRINTED ON THE PHYSICAL PRODUCT IN THEIR EXACT VISIBLE POSITION. DO NOT GENERATE THE HUMAN MODEL."

    private const val arcoUgc = "UGC editorial arc from a first-person observational viewpoint, with no visible presenter: HOOK, a clear immediate product introduction; DETAIL, select the supplied whole-product view that best supports one visible detail and its everyday purpose; CLOSING, an uncluttered stable product view for the shopping-cart invitation. Give each cut a narrative purpose instead of randomly repeating catalogue shots. Match the spoken idea when audio is requested. Never invent a demonstration to illustrate a claim."

    private const val arcoUgcCriativo = "UGC editorial arc from a first-person creator viewpoint, with no visible face: HOOK, a striking first frame that makes the viewer stop scrolling, with the product instantly recognizable; DETAIL, medium shots and gentle close-ups of features that are visible in the reference photos, tied to the product's everyday purpose in the chosen setting; CLOSING, a clean hero shot of the complete product for the shopping-cart invitation. Every shot must have a narrative purpose and a different composition, so the video feels like a short commercial, not a slideshow of catalogue photos. Match the spoken idea when audio is requested. Never invent a demonstration to illustrate a claim."

    private fun arco(nivel: NivelCriatividade) = if (nivel == FIEL) arcoUgc else arcoUgcCriativo

    private fun audioGemini(roteiro: String, direcaoVoz: String, nivel: NivelCriatividade = FIEL): String {
        val tom = if (nivel == NivelCriatividade.CRIATIVO)
            "Sound like an enthusiastic creator who genuinely loves this find: energetic in the hook, lively and clear in the explanation, warm and inviting in the CTA."
        else "Sound like a person sharing a useful product detail: interested in the hook, clear in the explanation, inviting in the CTA."
        return listOf(
            "AUDIO REQUIRED: Generate your own natural Brazilian Portuguese (pt-BR) speaking voice in the video. Voice-over only; never add a presenter, human model or lip-synced face. Start speaking at time zero, with the instantly visible product. $tom No shouting, exaggerated retail-announcer cadence or artificial urgency. No greeting, silence or spoken introduction before the hook. Speak the complete supplied narration naturally, including the final shopping-cart call to action, without truncation, paraphrasing, adding words or speeding through the ending. Use brief natural idea pauses. Do not replace speech with subtitles. No background music or sound effects; the generated voice will be kept in the final video.",
            "Voice direction (delivery only): ${direcaoVoz.trim().ifBlank { "Brazilian Portuguese, conversational, confident, clear and engaged" }}",
            "Speak only this Brazilian Portuguese narration, without reading instructions: ${roteiro.trim()}",
        ).joinToString("\n")
    }

    // ---------- Regras comuns a todos os níveis (identidade do produto) ----------
    private const val R_FONTE = "The attached product reference image(s) are the sole visual source of truth. Build every scene directly from these uploaded images; do not use a generic product from memory. Preserve its exact shape, visible color, texture, proportions, seams, print placement and visible parts and original packaging. Never add accessories that imply extra included items."
    private const val R_ESCOLHA = "Before generating, compare every attached photo (or numbered contact-sheet panel) and choose the main reference that best represents the advertised product: correct model and parts, clearest recognizable whole-product view, sharp focus and minimal promotional overlays. Do not automatically choose the first photo. Its position is not a selection criterion. Prefer a complete product view over a detail crop, size chart or collage. Use up to three matching whole-product photos as the sources for different shots of that same variant. Ignore partial-detail photos and incompatible variants as scene sources. Never combine different variants, colors or models. If only one photo is attached, use that selected reference without inventing alternatives."
    private const val R_CONFLITO = "If a title or any other description conflicts with the image, always prioritize the actual visible image, especially its color. Do not substitute a similar product."
    private const val R_SO_FOTOS = "Show ONLY what the reference photos actually show, nothing else. Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Within each shot keep the side, lighting and faithful proportions shown in its source photo. A cut may switch to another view only when that view is explicitly photographed."
    private const val R_SO_FOTOS_LIVRE = "Show ONLY the product features the reference photos actually show. Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Camera position, lighting and setting may change, but every visible side of the product must match a photographed view with faithful proportions."
    private const val R_GRAVIDADE = "NEVER show clothes or objects floating, levitating or suspended in mid-air. Always keep the product physically grounded with natural gravity and realistic contact shadows: display clothing on a plain faceless mannequin or neatly laid flat on a clean bed; place objects resting solidly on a clean bed, table, counter or shelf."
    private const val R_APOIO = "If the reference photo already shows the product resting on a surface or mannequin, keep that grounded setup. If the reference has a cutout background or a human model, place only the exact visible product onto a plain faceless mannequin (for clothing) or resting naturally on a clean bed or tabletop instead of making it float, without reconstructing unseen parts."
    private const val R_REDESENHO = "Do not reinterpret, simplify or redesign the visible product or its print. Do not introduce brand names or characters from text descriptions."
    private const val R_ARTEFATOS = "Exclude reference captions, badges, interface screenshots and watermarks. Never animate these artifacts. Keep the photographed product clearly grounded on its original surface, a clean bed, a table or a plain faceless mannequin so it never floats."
    private const val R_MATERIAL = "Preserve the original shape and material appearance. Do not stretch, melt, morph, deform or infer physical properties from a title."
    private const val R_PRECO = "Never include prices, discounts, coupons or promotional claims in audio or imagery."
    private const val R_NOTAS = "Never speak product ratings, review scores or stars, even when visible in references. Never read the listing title, brand/model catalogue string or metadata. Use only the supplied natural narration and its common product name."
    private const val R_TEXTO = "No added text, subtitles or generated lettering. The final editor adds CONFIRA JÁ as the short uppercase closing caption in the upper safe area, never more than two words. Keep that upper area clear of the product when the reference framing permits, preserving the whole product."

    // ---------- Regras que variam com o nível ----------
    private const val F_ENQUADRAMENTO = "Keep the product recognizable from the first frame to the last. Preserve the entire product silhouette in every shot, with comfortable margins. NO CLOSE-UPS OF ANY KIND, including moderate close-ups. No texture close-ups, macro shots, detail-only crops or extreme zooms. Never zoom in, punch in or crop any part of the product. Ignore detail-only references as scene sources; if no complete view is available, preserve the widest supplied framing without reconstructing missing parts."
    private const val F_RITMO = "Fast-paced reference-framed shots with clean HARD CUTS between the matching product photos. Each shot must keep the entire photographed product visible and supported. Open at time zero on the complete product, already fully visible: NO FADE-IN, no black frame, no intro, no slow reveal or entrance animation. Make the first hard cut within 0.8 seconds in the opening scene, then vary the supported whole-product views every 1.5 to 2.5 seconds. Create impact through editing and immediate delivery, never by zooming or moving, throwing or deforming the product. Only a subtle two-dimensional composition shift that preserves the full product is allowed. No rotation, orbit, flip, reveal, outpainting or new perspective. If there is only one usable photo, reuse its full-product framing with safe composition changes; never invent another side to force variety."
    private const val F_ACAO = "A still photo proves appearance, not an action. No demonstrations, dropping, unboxing, opening, stretching, touching or operating the product. Never add hands, people, extra products or unrelated props. No faces, full bodies or human models."

    private const val E_ENQUADRAMENTO = "Keep the product recognizable in every shot. The opening and closing shots show the complete product with comfortable margins. In between, use a mix of wide, medium and gentle detail close-up shots, but a close-up may only frame a feature that is clearly visible in a reference photo, copied exactly as photographed; never close in on an area the photos do not show and never crop so tightly that the product becomes unrecognizable. No extreme macro and no invented texture."
    private const val E_RITMO = "Dynamic reference-framed commercial shots with clean cuts. Open at time zero on the complete product, already fully visible: NO FADE-IN, no black frame, no intro and no slow reveal. Make the first cut within 0.8 seconds, then change shot every 1.5 to 2.5 seconds. Add energy with smooth, realistic camera motion: slow push-in, gentle dolly or slide, subtle parallax, rack focus and soft light sweeps across the surface. The camera moves; the product itself never moves, bends or changes. No orbit or rotation that would reveal unphotographed sides, no flip, no outpainting of hidden parts. If there is only one usable photo, create variety with framing, camera motion and light, never by inventing another side."
    private const val C_RITMO = "Bold, fast-paced commercial editing. Open at time zero on the complete product, already fully visible: NO FADE-IN, no black frame, no intro and no slow reveal. Make the first cut within 0.8 seconds, then change shot every 1.2 to 2.2 seconds. Use expressive but realistic camera work: push-ins, dolly and slide moves, parallax, rack focus, light sweeps, whip-pan or match-cut transitions and short speed ramps between shots. The camera moves; the product itself never bends, morphs or changes. No orbit or rotation that would reveal unphotographed sides, no flip, no outpainting of hidden parts. If there is only one usable photo, create variety with framing, camera motion, light and setting, never by inventing another side."
    private const val E_CENARIO = "Place the product in one clean, plausible everyday setting that fits its category (for example a kitchen counter for kitchenware, a styled bedroom for bedding, a vanity for beauty items, a desk for office items, a living room for home decor), with tasteful styling, natural light and realistic contact shadows. Clothing stays on a plain faceless mannequin or neatly laid flat. Background props stay softly out of focus, clearly secondary, and never look like items included with the product."
    private const val C_CENARIO = "Tell a small visual story in an aspirational lifestyle setting that fits the product's category and everyday purpose, with styled natural light, depth and realistic contact shadows. You may vary the setting between shots (for example a wider room shot and a closer surface shot). One short context shot may show only the environment or the everyday situation the product helps with, but the product must be on screen in the opening shot, the closing shot and most of the video. Clothing stays on a plain faceless mannequin or neatly laid flat. Props stay clearly secondary and never look like items included with the product."
    private const val E_ACAO = "A still photo proves appearance, not an action. No demonstrations, dropping, unboxing, opening, stretching, touching or operating the product. Never add hands, people or extra products. No faces, full bodies or human models."
    private const val C_ACAO = "A still photo proves appearance, not an action. Hands (no faces or bodies) may appear only to hold, place, slide or present the product naturally, and the product must keep exactly its photographed shape while held. Never demonstrate a function, mechanism, stretch, opening, filling or result that the photos do not prove. No dropping, unboxing or operating the product. Never add extra products. No faces, full bodies or human models."

    private fun fidelidade(nivel: NivelCriatividade): String = when (nivel) {
        NivelCriatividade.FIEL -> listOf(R_FONTE, R_ESCOLHA, R_CONFLITO, R_SO_FOTOS, R_GRAVIDADE, R_APOIO, F_ENQUADRAMENTO, F_RITMO, F_ACAO, R_REDESENHO, R_ARTEFATOS, R_MATERIAL, R_PRECO, R_NOTAS, R_TEXTO)
        NivelCriatividade.EQUILIBRADO -> listOf(R_FONTE, R_ESCOLHA, R_CONFLITO, R_SO_FOTOS_LIVRE, R_GRAVIDADE, E_CENARIO, E_ENQUADRAMENTO, E_RITMO, E_ACAO, R_REDESENHO, R_ARTEFATOS, R_MATERIAL, R_PRECO, R_NOTAS, R_TEXTO)
        NivelCriatividade.CRIATIVO -> listOf(R_FONTE, R_ESCOLHA, R_CONFLITO, R_SO_FOTOS_LIVRE, R_GRAVIDADE, C_CENARIO, E_ENQUADRAMENTO, C_RITMO, C_ACAO, R_REDESENHO, R_ARTEFATOS, R_MATERIAL, R_PRECO, R_NOTAS, R_TEXTO)
    }.joinToString("\n")

    fun corrigir(prompt: String, motivos: List<String>, nivel: NivelCriatividade = FIEL): String {
        if (motivos.isEmpty()) return prompt
        val enquadramento = if (nivel == FIEL)
            "When a detail is uncertain, keep the original supported framing with the visible product recognizable; never use ANY close-up or invent an action. Keep the instant opening and hard cuts between supported whole-product views; do not replace the dynamic edit with a single static shot."
        else
            "When a detail is uncertain, show it in a wider shot copied from the reference instead of a close-up, and never invent an action. Keep the instant opening, the camera motion and the varied shots; do not replace the dynamic edit with a single static shot."
        return prompt + "\nMANDATORY VISUAL CORRECTION FOR A NEW GENERATION:\n" +
            "The previous video was rejected for the differences below. Compare all attached reference photos before creating each scene. " +
            "Correct only differences supported by visible evidence; never invent hidden details to satisfy the review. " +
            "Keep the same real product, model, color, straps, ties, seams and print throughout. " +
            "$enquadramento These constraints take priority over review suggestions.\n" +
            motivos.mapIndexed { i, motivo -> "${i + 1}. ${motivo.take(500)}" }.joinToString("\n")
    }

    private val linhaTempoGemini = listOf(
        "0.0-0.8s: immediate full-product opening on the strongest matching reference, with the spoken hook starting on the very first frame. Hard cut at 0.8s to a second matching full-product view.",
        "0.8-2.4s: second supported full-product view. 2.4-4.6s: hard cut to a third matching full-product reference if available. 4.6-7.0s: hard cut back to another supported full-product composition. Keep the product whole and recognizable in every shot, with no close-ups or invented angles.",
        "7.0-10.0s: hard cut to the strongest unobstructed full-product reference for the closing, without moving or reshaping it to create space. The editor will add CONFIRA JÁ and fade to black ending at 10.0s; do not draw that text or fade early in the source clip.",
    )

    private fun linhaTempoGeminiLivre(nivel: NivelCriatividade) = listOf(
        "0.0-0.8s: striking complete-product opening built from the strongest matching reference in the chosen setting, with a slow push-in and the spoken hook starting on the very first frame. Cut at 0.8s.",
        "0.8-7.0s: DETAIL and everyday-purpose shots, one every 1.5 to 2.5 seconds: alternate medium shots and gentle close-ups of features visible in the references, each with smooth camera motion and a different composition." +
            if (nivel == NivelCriatividade.CRIATIVO) " One of these shots may be a short context shot of the setting, or hands naturally placing or holding the product." else "",
        "7.0-10.0s: cut to a clean, unobstructed hero shot of the complete product for the closing, with only a slight camera drift, without moving or reshaping the product to create space. The editor will add CONFIRA JÁ and fade to black ending at 10.0s; do not draw that text or fade early in the source clip.",
    )

    fun gemini(produto: String, visual: String, roteiro: String, direcaoVoz: String = "", nivel: NivelCriatividade = FIEL): String {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        SanitizadorComercial.exigirSeguro(direcaoVoz)
        val abertura = if (nivel == FIEL)
            "Create a single 10-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, using dynamic reference-framed shots and hard cuts."
        else
            "Create a single 10-second vertical 9:16 photorealistic product commercial, 720x1280, 30 fps, using dynamic reference-framed shots, cinematic camera motion and clean cuts."
        return (listOf(
            abertura,
            fidelidade(nivel),
            arco(nivel),
            "Use ALL attached reference photos (up to three) as complementary views of ONE product. The best-matching photo chosen after comparing all references defines the main variant; build different whole-product shots from the matching photos. Do not keep only the first photo for the entire video. Never combine different variants, colors or models. Only show angles present in the matching references. If a single attachment is a numbered contact sheet, treat each panel as a separate reference photo of the same product. Show one complete product view per shot, not a static collage or contact-sheet pan. Never reproduce panels, labels, layout or interface artifacts in the video.",
            audioGemini(roteiro, direcaoVoz, nivel),
        ) + (if (nivel == FIEL) linhaTempoGemini else linhaTempoGeminiLivre(nivel)) + NEGATIVO).joinToString("\n")
    }

    private fun acoesCenasLivres(total: Int, nivel: NivelCriatividade): List<String> {
        val contexto = if (nivel == NivelCriatividade.CRIATIVO) " One short shot may show the setting, or hands naturally placing or holding the product." else ""
        return if (total == 3) listOf(
            "0.0-0.8s: striking complete-product opening from this attached reference in the chosen setting, already visible on the first frame, with a slow push-in. Cut at 0.8s. 0.8-6.0s: two or three varied shots (medium shot, gentle close-up of a photographed feature, parallax move) of this same reference view.",
            "0.0-6.0s: start immediately on this second photographed view. Three varied shots with smooth camera motion that connect a visible feature to the product's everyday purpose in the setting, preserving the exact shape, color and proportions.$contexto",
            "0.0-4.0s: start immediately on this third photographed view with two varied shots and smooth camera motion. 4.0-6.0s: clean hero shot of the complete product for the closing, with only a slight drift. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
        ) else listOf(
            "0.0-0.8s: striking complete-product opening from the strongest matching reference in the chosen setting, already visible on the first frame, with a slow push-in. Cut at 0.8s. 0.8-6.0s: three varied shots (medium shot, gentle close-up of a photographed feature, parallax or dolly move) using the matching photos.",
            "0.0-4.0s: start immediately on another matching photographed view; two varied shots with smooth camera motion that connect a visible feature to the product's everyday purpose.$contexto 4.0-6.0s: clean hero shot of the complete product for the closing, with only a slight drift. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
        )
    }

    fun cenas(produto: String, visual: String, roteiro: String, quantidadeCenas: Int = 2, nivel: NivelCriatividade = FIEL): List<String> {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        val total = quantidadeCenas.coerceIn(2, 3)
        val acoes = if (nivel != FIEL) acoesCenasLivres(total, nivel) else if (total == 3) {
            listOf(
                "0.0-0.8s: instant full-product opening using this attached reference photo, already visible on the first frame. Hard cut at 0.8s. 0.8-6.0s: subtle, realistic grounded presentation of the complete product from this exact reference angle, keeping every part in frame. No close-ups.",
                "0.0-2.0s: start immediately on this second photographed full-product view. 2.0-6.0s: clean grounded visual continuation preserving the exact shape, color and proportions visible in this reference photo. No close-ups or invented angles.",
                "0.0-2.0s: start immediately on this third photographed full-product view. 2.0-4.0s: keep the complete product grounded and clear. 4.0-6.0s: hold the strongest complete-product composition for the closing. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
            )
        } else {
            listOf(
                "0.0-0.8s: instant full-product opening using the strongest matching reference, already visible on the first frame. Hard cut at 0.8s. 0.8-2.6s: use a second matching full-product photo if available. 2.6-4.4s: hard cut to a third matching full-product photo if available. 4.4-6.0s: hard cut back to the strongest complete-product view, keeping every part in frame. No close-ups.",
                "0.0-2.0s: start immediately on a matching whole-product reference. 2.0-4.0s: hard cut to another photographed full-product view. 4.0-6.0s: hard cut to the strongest complete-product composition. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
            )
        }
        val abertura = if (nivel == FIEL) "dynamic reference-framed shots and hard cuts" else "dynamic reference-framed shots, cinematic camera motion and clean cuts"
        return acoes.mapIndexed { i, acao ->
            listOf(
                "Create a 6-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, $abertura, scene ${i + 1} of $total.",
                fidelidade(nivel),
                arco(nivel),
                "If the attachment is a numbered contact sheet, its up to three panels are separate product reference photos. Select only matching whole-product views of the same variant; show one view at a time through hard cuts. Never reproduce the contact sheet, panel labels, borders or a collage in the video.",
                "Silent video: the final editor adds the Brazilian Portuguese narration starting at time zero and ending with the shopping-cart call to action. Do not generate speech, music or sound effects.",
                acao,
                NEGATIVO,
            ).joinToString("\n")
        }
    }

    /**
     * Etapa 1 do Flow Comercial Cinematográfico: gera 1 imagem 9:16 com storyboard
     * realista de 6 cenas em grade 2×3 destacando o produto exato da referência.
     */
    fun storyboardComercial(produto: String, visual: String, roteiro: String = "", cenas: List<CenaNarracao> = emptyList(), nivel: NivelCriatividade = FIEL): String {
        require(produto.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        val enquadramento = if (nivel == FIEL)
            "Compare all attached references and choose the clearest whole-product photo of the correct variant. Only use photographed views, never invent three-quarter, side, rear or interior angles. Never add hands, bodies or human models. NO CLOSE-UPS OF ANY KIND; keep the photographed silhouette complete in every panel. With one photo, reuse its framing rather than reconstructing hidden surfaces."
        else
            "Compare all attached references and choose the clearest whole-product photo of the correct variant. Only show product sides that were photographed, never invent three-quarter, side, rear or interior angles. " +
                (if (nivel == NivelCriatividade.CRIATIVO) "Hands (no faces or bodies) may appear in at most one panel, only holding or placing the product naturally. " else "Never add hands, bodies or human models. ") +
                "Vary the shot sizes: wide, medium and gentle close-ups of features clearly visible in a reference photo, never of hidden areas. Panels 1 and 6 show the complete product. With one photo, create variety with framing, light and setting rather than reconstructing hidden surfaces."
        val ambiente = when (nivel) {
            NivelCriatividade.FIEL -> "First-person observational UGC viewpoint, natural light and realistic contact shadows. Keep the product resting on a clean surface or clothing on a plain faceless mannequin, never floating."
            NivelCriatividade.EQUILIBRADO -> "First-person UGC viewpoint in one clean, plausible everyday setting that fits the product's category, with tasteful styling, natural light and realistic contact shadows. Keep the product resting on a surface or clothing on a plain faceless mannequin, never floating. Background props stay secondary and never look like included items."
            NivelCriatividade.CRIATIVO -> "Cinematic first-person UGC viewpoint in an aspirational lifestyle setting that fits the product's everyday purpose, with styled natural light, depth and realistic contact shadows; the setting may vary between panels. Keep the product resting on a surface or clothing on a plain faceless mannequin, never floating. Props stay secondary and never look like included items."
        }
        val paineis = if (nivel == FIEL)
            "Panel 1: HOOK, immediate recognizable whole-product hero. Panel 2: reinforce the hook with another supported complete view. Panel 3: DETAIL, choose the reference where one real visible feature reads best without a close-up. Panel 4: reinforce that same detail with another supported full view. Panel 5: connect the product's everyday purpose through a clear full-product composition, without inventing operation or use. Panel 6: CLOSING, stable uncluttered hero for the shopping-cart invitation. Vary safe placement and negative space with editorial purpose; preserve the visible product."
        else
            "Panel 1: HOOK, scroll-stopping complete-product hero in the setting. Panel 2: reinforce the hook with a different composition or camera height. Panel 3: DETAIL, gentle close-up of one real feature visible in a reference photo. Panel 4: medium shot connecting that feature to the setting. Panel 5: the product's everyday purpose shown through placement and context, without inventing operation or results. Panel 6: CLOSING, clean uncluttered hero of the complete product for the shopping-cart invitation. Every panel uses a different shot size or angle so the sequence feels like a commercial, not a catalogue."
        return listOf(
            "Create a single vertical 9:16 photorealistic UGC commercial storyboard arranged in a clean 2x3 grid (2 columns, 3 rows, 6 distinct editorial panels) featuring the EXACT physical product from the attached reference photo(s).",
            "Maintain complete visual fidelity to the reference product's exact shape, visible color, texture, print placement, seams and proportions across all 6 panels. Never invent extra accessories, alter the design or switch variants.",
            enquadramento,
            ambiente,
            paineis,
            StoryboardUgc.contexto(roteiro, cenas),
            "Strictly no text, no letters, no labels, no promotional overlays, no watermarks, no platform UI elements and no human faces. Preserve the original physical product print.",
            NEGATIVO,
        ).filter(String::isNotBlank).joinToString(" ")
    }

    /**
     * Etapa 2 do Flow Comercial Cinematográfico: prompt curto, direto e cinematográfico
     * para animar o storyboard 2×3 em 1 único vídeo comercial fluido multi-cena.
     */
    fun videoComercialStoryboard(
        produto: String,
        visual: String,
        roteiro: String,
        direcaoCinematografica: String = "",
        cenas: List<CenaNarracao> = emptyList(),
        nivel: NivelCriatividade = FIEL,
    ): String {
        require(produto.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        val regras = when (nivel) {
            NivelCriatividade.FIEL -> "Show one full-frame scene at a time; never display the grid layout or panel borders. Preserve shape, color, print and natural support. No close-ups, hidden angles, invented operation or added people. Hold the final whole-product view for the CTA; final editor adds text and fade."
            NivelCriatividade.EQUILIBRADO -> "Show one full-frame scene at a time; never display the grid layout or panel borders. Bring each panel to life with smooth, realistic camera motion (slow push-in, dolly, parallax, rack focus, light sweeps); the product itself never moves or changes. Preserve shape, color, print and natural support. No hidden angles, invented operation or added people. Hold the final whole-product view for the CTA; final editor adds text and fade."
            NivelCriatividade.CRIATIVO -> "Show one full-frame scene at a time; never display the grid layout or panel borders. Bring each panel to life with expressive but realistic camera work (push-ins, dolly, parallax, rack focus, light sweeps) and energetic transitions (whip-pan, match cut, short speed ramp); the product itself never bends or changes. Preserve shape, color, print and natural support. No hidden angles, invented operation or added faces. Hold the final whole-product view for the CTA; final editor adds text and fade."
        }
        return listOf(
            "Transform the attached 2x3 storyboard into one seamless, high-impact vertical 9:16 commercial video featuring the exact product shown in the 6 panels.",
            "Follow all 6 storyboard scenes in sequence: panels 1-2 HOOK, 3-5 DETAIL, 6 CLOSING. First frame: complete product, no fade-in; first hard cut by 0.8s. Keep natural UGC rhythm, not a static slideshow.",
            regras,
            StoryboardUgc.contexto(roteiro, cenas),
            "Silent commercial video (no speech, music or sound effects; voice-over is added in post). No added text.",
            NEGATIVO,
        ).filter(String::isNotBlank).joinToString(" ")
    }
}
