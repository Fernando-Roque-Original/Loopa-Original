package br.fabricaafiliados.autonomo

/** Descrições textuais não verificadas nunca substituem a referência visual. */
internal object PromptFlow {
    fun videoStoryboard(produto: String, visual: String, roteiro: String, direcaoVoz: String, gerador: GeradorStoryboard, cenas: List<CenaNarracao> = emptyList()): String {
        val base = videoComercialStoryboard(produto, visual, roteiro, cenas = cenas)
        if (gerador == GeradorStoryboard.FLOW) return base
        SanitizadorComercial.exigirSeguro(direcaoVoz)
        return base.replace(
            "Silent commercial video (no speech, music or sound effects; voice-over is added in post).",
            "Create a single 10-second video. " + audioGemini(roteiro, direcaoVoz)
        )
    }
    const val NEGATIVO = "CRITICAL NEGATIVE PROMPT: ABSOLUTELY NO WATERMARKS, NO TIKTOK LOGOS, NO SHOPEE OVERLAYS, NO UI ELEMENTS, NO SOCIAL MEDIA ICONS, NO FLOATING OR LEVITATING CLOTHES OR OBJECTS, NO SUSPENDED PRODUCT IN MID-AIR. DO NOT REPRODUCE PLATFORM ARTIFACTS OR OVERLAY LOGOS FROM REFERENCE IMAGES. PRESERVE MARKINGS PRINTED ON THE PHYSICAL PRODUCT IN THEIR EXACT VISIBLE POSITION. DO NOT GENERATE THE HUMAN MODEL."

    private const val arcoUgc = "UGC editorial arc from a first-person observational viewpoint, with no visible presenter: HOOK, a clear immediate product introduction; DETAIL, select the supplied whole-product view that best supports one visible detail and its everyday purpose; CLOSING, an uncluttered stable product view for the shopping-cart invitation. Give each cut a narrative purpose instead of randomly repeating catalogue shots. Match the spoken idea when audio is requested. Never invent a demonstration to illustrate a claim."

    private fun audioGemini(roteiro: String, direcaoVoz: String): String = listOf(
        "AUDIO REQUIRED: Generate your own natural Brazilian Portuguese (pt-BR) speaking voice in the video. Voice-over only; never add a presenter, human model or lip-synced face. Start speaking at time zero, with the instantly visible product. Sound like a person sharing a useful product detail: interested in the hook, clear in the explanation, inviting in the CTA. No shouting, exaggerated retail-announcer cadence or artificial urgency. No greeting, silence or spoken introduction before the hook. Speak the complete supplied narration naturally, including the final shopping-cart call to action, without truncation, paraphrasing, adding words or speeding through the ending. Use brief natural idea pauses. Do not replace speech with subtitles. No background music or sound effects; the generated voice will be kept in the final video.",
        "Voice direction (delivery only): ${direcaoVoz.trim().ifBlank { "Brazilian Portuguese, conversational, confident, clear and engaged" }}",
        "Speak only this Brazilian Portuguese narration, without reading instructions: ${roteiro.trim()}",
    ).joinToString("\n")

    private val fidelidade = listOf(
        "The attached product reference image(s) are the sole visual source of truth. Build every scene directly from these uploaded images; do not use a generic product from memory. Preserve its exact shape, visible color, texture, proportions, seams, print placement and visible parts and original packaging. Never add accessories that imply extra included items.",
        "Before generating, compare every attached photo (or numbered contact-sheet panel) and choose the main reference that best represents the advertised product: correct model and parts, clearest recognizable whole-product view, sharp focus and minimal promotional overlays. Do not automatically choose the first photo. Its position is not a selection criterion. Prefer a complete product view over a detail crop, size chart or collage. Use up to three matching whole-product photos as the sources for different shots of that same variant. Ignore partial-detail photos and incompatible variants as scene sources. Never combine different variants, colors or models. If only one photo is attached, use that selected reference without inventing alternatives.",
        "If a title or any other description conflicts with the image, always prioritize the actual visible image, especially its color. Do not substitute a similar product.",
        "Show ONLY what the reference photos actually show, nothing else. Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Within each shot keep the side, lighting and faithful proportions shown in its source photo. A cut may switch to another view only when that view is explicitly photographed.",
        "NEVER show clothes or objects floating, levitating or suspended in mid-air. Always keep the product physically grounded with natural gravity and realistic contact shadows: display clothing on a plain faceless mannequin or neatly laid flat on a clean bed; place objects resting solidly on a clean bed, table, counter or shelf.",
        "If the reference photo already shows the product resting on a surface or mannequin, keep that grounded setup. If the reference has a cutout background or a human model, place only the exact visible product onto a plain faceless mannequin (for clothing) or resting naturally on a clean bed or tabletop instead of making it float, without reconstructing unseen parts.",
        "Keep the product recognizable from the first frame to the last. Preserve the entire product silhouette in every shot, with comfortable margins. NO CLOSE-UPS OF ANY KIND, including moderate close-ups. No texture close-ups, macro shots, detail-only crops or extreme zooms. Never zoom in, punch in or crop any part of the product. Ignore detail-only references as scene sources; if no complete view is available, preserve the widest supplied framing without reconstructing missing parts.",
        "Fast-paced reference-framed shots with clean HARD CUTS between the matching product photos. Each shot must keep the entire photographed product visible and supported. Open at time zero on the complete product, already fully visible: NO FADE-IN, no black frame, no intro, no slow reveal or entrance animation. Make the first hard cut within 0.8 seconds in the opening scene, then vary the supported whole-product views every 1.5 to 2.5 seconds. Create impact through editing and immediate delivery, never by zooming or moving, throwing or deforming the product. Only a subtle two-dimensional composition shift that preserves the full product is allowed. No rotation, orbit, flip, reveal, outpainting or new perspective. If there is only one usable photo, reuse its full-product framing with safe composition changes; never invent another side to force variety.",
        "A still photo proves appearance, not an action. No demonstrations, dropping, unboxing, opening, stretching, touching or operating the product. Never add hands, people, extra products or unrelated props. No faces, full bodies or human models.",
        "Do not reinterpret, simplify or redesign the visible product or its print. Do not introduce brand names or characters from text descriptions.",
        "Exclude reference captions, badges, interface screenshots and watermarks. Never animate these artifacts. Keep the photographed product clearly grounded on its original surface, a clean bed, a table or a plain faceless mannequin so it never floats.",
        "Preserve the original shape and material appearance. Do not stretch, melt, morph, deform or infer physical properties from a title.",
        "Never include prices, discounts, coupons or promotional claims in audio or imagery.",
        "Never speak product ratings, review scores or stars, even when visible in references. Never read the listing title, brand/model catalogue string or metadata. Use only the supplied natural narration and its common product name.",
        "No added text, subtitles or generated lettering. The final editor adds CONFIRA JÁ as the short uppercase closing caption in the upper safe area, never more than two words. Keep that upper area clear of the product when the reference framing permits, preserving the whole product.",
    ).joinToString("\n")

    fun corrigir(prompt: String, motivos: List<String>): String {
        if (motivos.isEmpty()) return prompt
        return prompt + "\nMANDATORY VISUAL CORRECTION FOR A NEW GENERATION:\n" +
            "The previous video was rejected for the differences below. Compare all attached reference photos before creating each scene. " +
            "Correct only differences supported by visible evidence; never invent hidden details to satisfy the review. " +
            "Keep the same real product, model, color, straps, ties, seams and print throughout. " +
            "When a detail is uncertain, keep the original supported framing with the visible product recognizable; never use ANY close-up or invent an action. Keep the instant opening and hard cuts between supported whole-product views; do not replace the dynamic edit with a single static shot. These constraints take priority over review suggestions.\n" +
            motivos.mapIndexed { i, motivo -> "${i + 1}. ${motivo.take(500)}" }.joinToString("\n")
    }

    fun gemini(produto: String, visual: String, roteiro: String, direcaoVoz: String = ""): String {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        SanitizadorComercial.exigirSeguro(direcaoVoz)
        return listOf(
            "Create a single 10-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, using dynamic reference-framed shots and hard cuts.",
            fidelidade,
            arcoUgc,
            "Use ALL attached reference photos (up to three) as complementary views of ONE product. The best-matching photo chosen after comparing all references defines the main variant; build different whole-product shots from the matching photos. Do not keep only the first photo for the entire video. Never combine different variants, colors or models. Only show angles present in the matching references. If a single attachment is a numbered contact sheet, treat each panel as a separate reference photo of the same product. Show one complete product view per shot, not a static collage or contact-sheet pan. Never reproduce panels, labels, layout or interface artifacts in the video.",
            audioGemini(roteiro, direcaoVoz),
            "0.0-0.8s: immediate full-product opening on the strongest matching reference, with the spoken hook starting on the very first frame. Hard cut at 0.8s to a second matching full-product view.",
            "0.8-2.4s: second supported full-product view. 2.4-4.6s: hard cut to a third matching full-product reference if available. 4.6-7.0s: hard cut back to another supported full-product composition. Keep the product whole and recognizable in every shot, with no close-ups or invented angles.",
            "7.0-10.0s: hard cut to the strongest unobstructed full-product reference for the closing, without moving or reshaping it to create space. The editor will add CONFIRA JÁ and fade to black ending at 10.0s; do not draw that text or fade early in the source clip.",
            NEGATIVO,
        ).joinToString("\n")
    }

    fun cenas(produto: String, visual: String, roteiro: String, quantidadeCenas: Int = 2): List<String> {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        val total = quantidadeCenas.coerceIn(2, 3)
        val acoes = if (total == 3) {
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
        return acoes.mapIndexed { i, acao ->
            listOf(
                "Create a 6-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, dynamic reference-framed shots and hard cuts, scene ${i + 1} of $total.",
                fidelidade,
                arcoUgc,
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
    fun storyboardComercial(produto: String, visual: String, roteiro: String = "", cenas: List<CenaNarracao> = emptyList()): String {
        require(produto.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        return listOf(
            "Create a single vertical 9:16 photorealistic UGC commercial storyboard arranged in a clean 2x3 grid (2 columns, 3 rows, 6 distinct editorial panels) featuring the EXACT physical product from the attached reference photo(s).",
            "Maintain complete visual fidelity to the reference product's exact shape, visible color, texture, print placement, seams and proportions across all 6 panels. Never invent extra accessories, alter the design or switch variants.",
            "Compare all attached references and choose the clearest whole-product photo of the correct variant. Only use photographed views, never invent three-quarter, side, rear or interior angles. Never add hands, bodies or human models. NO CLOSE-UPS OF ANY KIND; keep the photographed silhouette complete in every panel. With one photo, reuse its framing rather than reconstructing hidden surfaces.",
            "First-person observational UGC viewpoint, natural light and realistic contact shadows. Keep the product resting on a clean surface or clothing on a plain faceless mannequin, never floating.",
            "Panel 1: HOOK, immediate recognizable whole-product hero. Panel 2: reinforce the hook with another supported complete view. Panel 3: DETAIL, choose the reference where one real visible feature reads best without a close-up. Panel 4: reinforce that same detail with another supported full view. Panel 5: connect the product's everyday purpose through a clear full-product composition, without inventing operation or use. Panel 6: CLOSING, stable uncluttered hero for the shopping-cart invitation. Vary safe placement and negative space with editorial purpose; preserve the visible product.",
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
    ): String {
        require(produto.isNotBlank() && roteiro.isNotBlank())
        SanitizadorComercial.exigirSeguro(roteiro)
        LinguagemProduto.exigirNatural(roteiro, produto)
        return listOf(
            "Transform the attached 2x3 storyboard into one seamless, high-impact vertical 9:16 commercial video featuring the exact product shown in the 6 panels.",
            "Follow all 6 storyboard scenes in sequence: panels 1-2 HOOK, 3-5 DETAIL, 6 CLOSING. First frame: complete product, no fade-in; first hard cut by 0.8s. Keep natural UGC rhythm, not a static slideshow.",
            "Show one full-frame scene at a time; never display the grid layout or panel borders. Preserve shape, color, print and natural support. No close-ups, hidden angles, invented operation or added people. Hold the final whole-product view for the CTA; final editor adds text and fade.",
            StoryboardUgc.contexto(roteiro, cenas),
            "Silent commercial video (no speech, music or sound effects; voice-over is added in post). No added text.",
            NEGATIVO,
        ).filter(String::isNotBlank).joinToString(" ")
    }
}
