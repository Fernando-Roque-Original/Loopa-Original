package br.fabricaafiliados.autonomo

/** A posição sozinha não identifica um arquivo. Exige álbum correto e uma única mídia isolada. */
internal object SelecaoGaleria {
    const val ALBUM = "FabricaAfiliados"
    fun albumAberto(candidatos: List<CandidatoNo>): Boolean =
        candidatos.none { it.visible && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/rv_folder") } && candidatos.any {
        it.visible && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/tv_pick_title") && it.texto == ALBUM
    } && candidatos.any { it.visible && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/rv_gallery") }

    fun miniaturaUnica(candidatos: List<CandidatoNo>): CandidatoNo {
        val visiveis = candidatos.filter { it.visible && !it.password }
        check(visiveis.any { BoxDetector.idBate(it.resourceId, "com.shopee.br:id/tv_pick_title") &&
            it.texto == "FabricaAfiliados" }) { "O álbum aberto não é FabricaAfiliados." }
        check(visiveis.any { BoxDetector.idBate(it.resourceId, "com.shopee.br:id/rv_gallery") }) {
            "A grade da galeria não está disponível."
        }
        val checks = visiveis.filter { c ->
            c.caixa.valida && c.clickable &&
                BoxDetector.idBate(c.resourceId, "com.shopee.br:id/ll_check") &&
                c.resourceIdsAncestrais.any { BoxDetector.idBate(it, "com.shopee.br:id/rv_gallery") }
        }.distinctBy { it.caixa }.sortedWith(compareBy({ it.caixa.top }, { it.caixa.left }))
        check(checks.size == 1) { "Grade ambígua: ${checks.size} miniaturas; esperado somente o vídeo isolado." }
        return checks.single()
    }

    fun selecaoConfirmada(candidatos: List<CandidatoNo>): Boolean {
        val contador = candidatos.any { c ->
            c.visible && listOf("tv_pick_next", "tv_pick_top_next").any {
                BoxDetector.idBate(c.resourceId, "com.shopee.br:id/$it")
            } && Regex("\\(\\s*1\\s*\\)").containsMatchIn(c.texto)
        }
        val marcada = candidatos.any { c ->
            c.visible && BoxDetector.idBate(c.resourceId, "com.shopee.br:id/check") && c.texto == "1" &&
                listOf("rv_gallery", "ll_check").all { id -> c.resourceIdsAncestrais.any {
                    BoxDetector.idBate(it, "com.shopee.br:id/$id")
                } }
        }
        return contador && marcada
    }
}
