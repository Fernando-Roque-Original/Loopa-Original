package br.fabricaafiliados.autonomo

/** Descrições textuais não verificadas nunca substituem a referência visual. */
internal object PromptFlow {
    const val NEGATIVO = "CRITICAL NEGATIVE PROMPT: ABSOLUTELY NO WATERMARKS, NO TIKTOK LOGOS, NO SHOPEE OVERLAYS, NO UI ELEMENTS, NO SOCIAL MEDIA ICONS, NO FLOATING OR LEVITATING CLOTHES OR OBJECTS, NO SUSPENDED PRODUCT IN MID-AIR. DO NOT REPRODUCE PLATFORM ARTIFACTS OR OVERLAY LOGOS FROM REFERENCE IMAGES. PRESERVE MARKINGS PRINTED ON THE PHYSICAL PRODUCT IN THEIR EXACT VISIBLE POSITION. DO NOT GENERATE THE HUMAN MODEL."

    private val fidelidade = listOf(
        "The attached product reference image(s) are the sole visual source of truth. Build every scene directly from these uploaded images; do not use a generic product from memory. Preserve its exact shape, visible color, texture, proportions, seams, print placement and visible parts.",
        "If a title or any other description conflicts with the image, always prioritize the actual visible image, especially its color. Do not substitute a similar product.",
        "Show ONLY what the reference photos actually show, nothing else. Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Keep the same visible side, lighting and faithful proportions.",
        "NEVER show clothes or objects floating, levitating or suspended in mid-air. Always keep the product physically grounded with natural gravity and realistic contact shadows: display clothing on a plain faceless mannequin or neatly laid flat on a clean bed; place objects resting solidly on a clean bed, table, counter or shelf.",
        "If the reference photo already shows the product resting on a surface or mannequin, keep that grounded setup. If the reference has a cutout background or a human model, place only the exact visible product onto a plain faceless mannequin (for clothing) or resting naturally on a clean bed or tabletop instead of making it float, without reconstructing unseen parts.",
        "Keep the product recognizable from the first frame to the last. Preserve the entire product silhouette visible in the main reference, with comfortable margins; if the photo is partial, preserve that view without reconstructing missing parts. No texture close-ups, macro shots, detail-only crops or extreme zooms.",
        "One continuous product shot. Locked camera; only a very subtle two-dimensional drift inside the original image boundaries is allowed while keeping the visible product unobstructed. If movement would hide the product or expose new content, keep the shot still. No rotation, orbit, flip, reveal, outpainting or new perspective.",
        "A still photo proves appearance, not an action. No demonstrations, dropping, unboxing, opening, stretching, touching or operating the product. Never add hands, people, extra products or unrelated props. No faces, full bodies or human models.",
        "Do not reinterpret, simplify or redesign the visible product or its print. Do not introduce brand names or characters from text descriptions.",
        "Exclude reference captions, badges, interface screenshots and watermarks. Never animate these artifacts. Keep the photographed product clearly grounded on its original surface, a clean bed, a table or a plain faceless mannequin so it never floats.",
        "Preserve the original shape and material appearance. Do not stretch, melt, morph, deform or infer physical properties from a title.",
        "No added text, subtitles or generated lettering. The final editor adds CONFIRA JÁ as the short centered uppercase closing caption inside the safe zone, never more than two words.",
        "Silent video: the final editor adds the Brazilian Portuguese narration starting at time zero and ending with the shopping-cart call to action. Do not generate speech, music or sound effects.",
    ).joinToString("\n")

    fun corrigir(prompt: String, motivos: List<String>): String {
        if (motivos.isEmpty()) return prompt
        return prompt + "\nMANDATORY VISUAL CORRECTION FOR A NEW GENERATION:\n" +
            "The previous video was rejected for the differences below. Compare all attached reference photos before creating each scene. " +
            "Correct only differences supported by visible evidence; never invent hidden details to satisfy the review. " +
            "Keep the same real product, model, color, straps, ties, seams and print throughout. " +
            "When a detail is uncertain, keep the original supported framing with the visible product recognizable; never use texture close-ups or invent an action. These constraints take priority over review suggestions.\n" +
            motivos.mapIndexed { i, motivo -> "${i + 1}. ${motivo.take(500)}" }.joinToString("\n")
    }

    fun gemini(produto: String, visual: String, roteiro: String): String {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        return listOf(
            "Create a single 10-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, using one continuous reference-framed shot.",
            fidelidade,
            "Use ALL attached reference photos (up to three) as complementary views of ONE product. The first photo defines the main variant; other photos only clarify matching visible details. Never combine different variants, colors or models. Only show angles present in the matching references. If a single attachment is a numbered contact sheet, treat each panel as a separate reference photo of the same product. These are product references for generating motion; never reproduce the panels, labels, layout, slideshow or collage in the video.",
            "0.0-1.5s: the photographed product is already clearly visible, in the main reference framing. The spoken hook will be added by the editor.",
            "1.5-7.0s: hold the same visible side and composition, with at most the subtle image-plane drift described above. Keep the photographed product recognizable throughout; do not cut to details.",
            "7.0-10.0s: settle on the same unobstructed product view without moving or reshaping it to create space. The editor will add CONFIRA JÁ and fade to black ending at 10.0s; do not draw that text or fade early in the source clip.",
            NEGATIVO,
        ).joinToString("\n")
    }

    fun cenas(produto: String, visual: String, roteiro: String): List<String> {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        return listOf(
            "0.0-1.5s: show the photographed product clearly from the first frame, exactly in the reference pose. 1.5-6.0s: hold that recognizable product view with at most subtle image-plane drift; keep the same side and all visible parts inside the framing.",
            "0.0-3.5s: continue the same reference-framed view of the same product, without details-only shots. 3.5-6.0s: settle into a stable unobstructed view. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
        ).mapIndexed { i, acao ->
            listOf(
                "Create a 6-second vertical 9:16 photorealistic product video, 720x1280, 30 fps, one continuous reference-framed shot, scene ${i + 1} of 2.",
                fidelidade,
                acao,
                NEGATIVO,
            ).joinToString("\n")
        }
    }
}
