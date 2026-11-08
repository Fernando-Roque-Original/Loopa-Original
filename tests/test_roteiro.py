"""Testes unitários para o gerador de roteiro, skill ugc-ecommerce-prompt-creator e cliente IA."""
import re
import unittest

from fabrica import ia_cliente, roteiro


class TestRoteiroUGCEcommerce(unittest.TestCase):
    def setUp(self):
        self.produto_teste = {
            "produto": "Mini Selador de Embalagens Portátil a Pilha",
            "preco": "29.90",
            "dor": "Sacos de comida abertos estragando na despensa?",
            "detalhes": "Excelente selador térmico portátil; funciona com 2 pilhas AA; sela sacos plásticos instantaneamente; mantém alimentos crocantes e frescos.",
        }

    def test_gerar_teste_sem_mencao_a_preco(self):
        r = roteiro.gerar_teste(self.produto_teste, n=3, variacao=1)
        for cena in r.cenas:
            # Não pode conter menção a reais, centavos ou valor
            self.assertFalse(re.search(r"\breais\b", cena.fala, re.I), f"Preço encontrado na fala: {cena.fala}")
            self.assertFalse(re.search(r"\b29\b", cena.fala), f"Preço encontrado na fala: {cena.fala}")
            self.assertFalse(re.search(r"R\$", cena.fala, re.I), f"Preço encontrado na fala: {cena.fala}")

    def test_gerar_teste_prompts_ugc_hands_only(self):
        r = roteiro.gerar_teste(self.produto_teste, n=2, variacao=1)
        for cena in r.cenas:
            pv = cena.prompt_veo.lower()
            self.assertIn("9:16", pv)
            self.assertIn("10s", pv)
            self.assertIn("hands", pv)
            self.assertIn("no human faces", pv)
            self.assertIn("no watermarks", pv)
            self.assertIn("reference image", pv)

    def test_gerar_teste_legenda_seo_limite_150_chars(self):
        r = roteiro.gerar_teste(self.produto_teste, n=2, variacao=1)
        texto_completo = f"{r.legenda} {' '.join(r.hashtags)}".strip()
        self.assertLess(len(texto_completo), 150)
        # Zero emojis
        from fabrica.texto_utils import PADRAO_EMOJIS
        self.assertFalse(PADRAO_EMOJIS.search(r.legenda))

    def test_limpar_roteiro_sanitiza_precos_e_emojis(self):
        cenas_sujas = [
            roteiro.Cena(
                fala="Olha esse selador top demais 😍 e custa só 19,90 reais! 🔥",
                prompt_veo="Woman smiling holding product",
            ),
            roteiro.Cena(
                fala="Sela tudo na hora por apenas R$ 20 reais. Toca no link!",
                prompt_veo="Vertical 9:16 video of product",
            ),
        ]
        r_sujo = roteiro.Roteiro(
            gancho_tela="Para tudo e olha isso! 😱",
            cenas=cenas_sujas,
            cta_tela="Clica no carrinho! 🛒",
            legenda="Esse achadinho vai mudar sua vida na cozinha 😍 compre agora mesmo por 19 reais e aproveite essa super oportunidade imperdível para sua casa inteira!",
            hashtags=["#achadinhos", "#shopee", "#utilidades", "#compras"],
        )
        r_limpo = roteiro.limpar_roteiro(r_sujo, self.produto_teste)

        for c in r_limpo.cenas:
            self.assertNotIn("reais", c.fala.lower())
            self.assertNotIn("19,90", c.fala)
            self.assertNotIn("20", c.fala)
            self.assertNotIn("😍", c.fala)
            self.assertIn("hands", c.prompt_veo.lower())
            self.assertIn("watermark", c.prompt_veo.lower())

        total_leg = f"{r_limpo.legenda} {' '.join(r_limpo.hashtags)}".strip()
        self.assertLess(len(total_leg), 150)
        self.assertNotIn("😍", r_limpo.legenda)
        self.assertNotIn("reais", r_limpo.legenda.lower())

    def test_obter_config_ia(self):
        cfg = ia_cliente.obter_config_ia()
        self.assertIn("endpoint", cfg)
        self.assertIn("modelo", cfg)


if __name__ == "__main__":
    unittest.main()
