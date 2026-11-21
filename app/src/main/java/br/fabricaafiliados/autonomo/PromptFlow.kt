package br.fabricaafiliados.autonomo

/** Descrições textuais não verificadas nunca substituem a referência visual. */
internal object PromptFlow {
    const val NEGATIVO = "CRITICAL NEGATIVE PROMPT: ABSOLUTELY NO WATERMARKS, NO TIKTOK LOGOS, NO SHOPEE LOGOS, NO UI ELEMENTS, NO SOCIAL MEDIA ICONS. DO NOT REPRODUCE ANY ARTIFACTS OR LOGOS FROM REFERENCE IMAGES. DO NOT GENERATE THE HUMAN MODEL."

    private val fidelidade = listOf(
        "The attached product reference image(s) are the sole visual source of truth. Build every scene directly from these uploaded images; do not use a generic product from memory. Preserve its exact shape, visible color, texture, proportions, seams, print placement and visible parts.",
        "If a title or any other description conflicts with the image, always prioritize the actual visible image, especially its color. Do not substitute a similar product.",
        "Do not invent unseen angles, hidden surfaces, buttons, pockets, accessories, features or mechanisms. Keep the camera on the supported visible side; use crops and shallow zooms instead of revealing an unseen back or inside.",
        "Only demonstrate a function when its parts and action are clearly supported by the reference. Otherwise show the visible finish and texture without inventing a function.",
        "Hands and objects/garments only. No faces, full bodies, human models or people wearing the garment. If the reference contains a person, isolate the product and never animate or reproduce the person.",
        "No protected character names, franchise names or brand names. Describe any protected visual motif generically, without recognizable character identity. Keep the visible garment shape, palette and print location; do not redesign the product.",
        "Ignore reference-image backgrounds, captions, badges, interface screenshots, logos and watermarks. Never animate these artifacts. Do not add accessories or extra products.",
        "Use natural lighting and realistic contact physics. Do not stretch, melt, morph or deform the item. Stretch fabric only if the actual reference supports elasticity; never invent elasticity from a title.",
        "No added text, subtitles or generated lettering. The final editor adds CONFIRA JÁ as the short centered uppercase closing caption inside the safe zone, never more than two words.",
        "Silent video: the final editor adds the Brazilian Portuguese narration starting at time zero and ending with the shopping-cart call to action. Do not generate speech, music or sound effects.",
    ).joinToString("\n")

    fun corrigir(prompt: String, motivos: List<String>): String {
        if (motivos.isEmpty()) return prompt
        return prompt + "\nMANDATORY VISUAL CORRECTION FOR A NEW GENERATION:\n" +
            "The previous video was rejected for the differences below. Compare all attached reference photos before creating each scene. " +
            "Correct only differences supported by visible evidence; never invent hidden details to satisfy the review. " +
            "Keep the same real product, model, color, straps, ties, seams and print throughout. " +
            "When a detail is uncertain, use a close crop of a clearly supported side instead.\n" +
            motivos.mapIndexed { i, motivo -> "${i + 1}. ${motivo.take(500)}" }.joinToString("\n")
    }

    fun gemini(produto: String, visual: String, roteiro: String): String {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        return listOf(
            "Create a single 10-second vertical 9:16 photorealistic UGC video, 720x1280, 30 fps, dynamic first-person POV.",
            fidelidade,
            "Use ALL attached reference photos (up to three) as complementary views of ONE product. The first photo defines the main variant; other photos only clarify matching visible details. Never combine different variants, colors or models. Only show angles present in the matching references. If a single attachment is a numbered contact sheet, treat each panel as a separate reference photo of the same product. These are product references for generating motion; never reproduce the panels, labels, layout, slideshow or collage in the video.",
            "Scene 1 (0.0-1.5s): quick drop/hook onto a suitable table, bed or mat, revealing the visible front or main detail with subtle natural kinetic camera shake. For fragile objects, gently set the item down instead of dropping it.",
            "Scene 2 (1.5-7.0s): quick POV cuts and close crops of the same visible side. Hands demonstrate the supported texture, finish, print or visible operation, without inventing any hidden detail. Maintain the exact same item and visible color in every cut.",
            "Scene 3 (7.0-10.0s): keep the product flat or stable, unobstructed, with empty central safe-zone space for a simple two-word uppercase caption. The editor will add CONFIRA JÁ and fade to black ending at 10.0s; do not draw that text or fade early in the source clip.",
            NEGATIVO,
        ).joinToString("\n")
    }

    fun cenas(produto: String, visual: String, roteiro: String): List<String> {
        require(produto.isNotBlank() && visual.isNotBlank() && roteiro.isNotBlank())
        return listOf(
            "0.0-1.5s: quick, safe drop/hook onto a suitable surface, revealing only the visible front/main detail, with subtle kinetic camera shake. Gently set fragile products down. 1.5-6.0s: quick POV cuts and close crops demonstrating only the supported visible finish, texture or function.",
            "0.0-3.5s: continue the same-item POV close-ups of supported visible texture, finish or function. 3.5-6.0s: hold the product flat or stable with empty central safe-zone space. The final editor adds a two-word uppercase closing caption and a fade to black at the end of the assembled video; do not generate text or fade early.",
        ).mapIndexed { i, acao ->
            listOf(
                "Create a 6-second vertical 9:16 photorealistic UGC video, 720x1280, 30 fps, dynamic first-person POV, scene ${i + 1} of 2.",
                fidelidade,
                acao,
                NEGATIVO,
            ).joinToString("\n")
        }
    }
}
