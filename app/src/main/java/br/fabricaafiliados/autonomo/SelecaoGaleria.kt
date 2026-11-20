package br.fabricaafiliados.autonomo

/** A posição sozinha não identifica um arquivo. Exige álbum correto e uma única mídia isolada. */
internal object SelecaoGaleria {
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

    fun selecaoConfirmada(candidatos: List<CandidatoNo>): Boolean = candidatos.any {
        it.visible && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/tv_pick_next") &&
            Regex("\\(\\s*1\\s*\\)").containsMatchIn(it.texto)
    }
}
