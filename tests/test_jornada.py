"""Testes da jornada guiada (próximo passo) e das regras de link/foto.

Rodar:  .venv\\Scripts\\python.exe -m unittest discover -s tests -v
Não usa rede nem as pastas reais do projeto (tudo em diretório temporário).
"""
from __future__ import annotations

import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from fabrica import jornada, planilha  # noqa: E402


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self._orig = {k: getattr(jornada, k) for k in ("RAIZ", "PLANILHA", "SAIDA", "SAIDA_FLOW")}
        jornada.RAIZ = self.tmp
        jornada.PLANILHA = self.tmp / "produtos.csv"
        jornada.SAIDA = self.tmp / "saida"
        jornada.SAIDA_FLOW = self.tmp / "saida" / "flow"
        (self.tmp / "fotos").mkdir()
        (self.tmp / "fotos" / "p.jpg").write_bytes(b"x" * 20_000)

    def tearDown(self):
        for k, v in self._orig.items():
            setattr(jornada, k, v)
        shutil.rmtree(self.tmp, ignore_errors=True)

    def produto(self, **kw):
        linha = {c: "" for c in planilha.COLUNAS}
        linha.update(produto="Mini Seladora", preco="29,90", foto="fotos/p.jpg",
                     link_shopee="https://shopee.com.br/product/1/2",
                     link_afiliado="https://s.shopee.com.br/abc", link_afiliado_proprio="1", status="novo")
        linha.update(kw)
        planilha.salvar(jornada.PLANILHA, [linha])

    def pacote(self, clipes=0, cenas=2, video=False, revisado=False, postado=None):
        pasta = jornada.SAIDA_FLOW / "mini-seladora-v1"
        (pasta / jornada.PASTA_CLIPES).mkdir(parents=True)
        (pasta / "roteiro.json").write_text(json.dumps({"gancho_tela": "G", "cenas": [{"fala": f"f{i}", "prompt_veo": "p"} for i in range(cenas)]}), encoding="utf-8")
        for i in range(clipes):
            (pasta / jornada.PASTA_CLIPES / f"{i + 1}.mp4").write_bytes(b"v")
        if video:
            (pasta / "video_final.mp4").write_bytes(b"v")
        if revisado:
            (pasta / jornada.REVISAO_ARQ).write_text('{"aprovado": true}', encoding="utf-8")
        if postado:
            (pasta / "status_postagem.json").write_text(json.dumps({p: {"postado": True} for p in postado}), encoding="utf-8")
        return pasta

    def proximo(self):
        return jornada.calcular("mini-seladora")["proximo"]


class TestLinksEFotos(unittest.TestCase):
    def test_link_afiliado(self):
        self.assertTrue(jornada.eh_link_afiliado("https://s.shopee.com.br/4LKjnRTscv"))
        self.assertTrue(jornada.eh_link_afiliado("https://shopee.com.br/x-i.1.2?utm_medium=affiliates&utm_source=an_123"))
        self.assertFalse(jornada.eh_link_afiliado("https://shopee.com.br/product/1/2"))
        self.assertFalse(jornada.eh_link_afiliado(""))

    def test_link_anuncio(self):
        self.assertTrue(jornada.eh_link_anuncio("https://shopee.com.br/product/1067413794/20797988035"))
        self.assertTrue(jornada.eh_link_anuncio("https://shopee.com.br/Nome-i.123.456"))
        self.assertFalse(jornada.eh_link_anuncio("https://shopee.com.br/search?keyword=mini%20seladora"))

    def test_foto_de_interface_e_suspeita(self):
        st, _ = jornada.foto_status("https://deo.shopeemobile.com/shopee/shopee-pcmall-live-sg/productdetailspage/26a4.png")
        self.assertEqual(st, jornada.ATENCAO)
        st, _ = jornada.foto_status("fotos/exemplo.jpg")
        self.assertEqual(st, jornada.ATENCAO)
        st, _ = jornada.foto_status("https://down-br.img.susercontent.com/file/br-11134207-abc")
        self.assertEqual(st, jornada.OK)

    def test_slug_igual_ao_cli(self):
        self.assertEqual(jornada.slug("4 Camisetas Feminina Blusa Academia Manga Dry Fit"), "4-camisetas-feminina-blusa-academia-mang")


class TestJornada(Base):
    def test_sem_produto_pede_cadastro(self):
        self.assertEqual(jornada.calcular()["proximo"]["acao"], "novo_produto")

    def test_foto_ruim_bloqueia_no_passo_1(self):
        self.produto(foto="https://deo.shopeemobile.com/x/productdetailspage/a.png")
        self.assertEqual(self.proximo()["acao"], "corrigir_produto")

    def test_link_de_busca_bloqueia(self):
        self.produto(link_shopee="https://shopee.com.br/search?keyword=x", link_afiliado="")
        self.assertEqual(self.proximo()["acao"], "corrigir_produto")

    def test_sequencia_completa(self):
        self.produto()
        self.assertEqual(self.proximo()["acao"], "preparar_flow")
        pasta = self.pacote(clipes=0)
        # Um botão só: "Gerar no Google Flow" liga o piloto automático e abre o Flow.
        self.assertEqual(self.proximo()["acao"], "gerar_no_flow")
        self.assertEqual(self.proximo()["rotulo"], "Gerar no Google Flow")
        cenas = [{"idx": 0, "state": "capturado"}, {"idx": 1, "state": "gerando"}]
        sessao = {"projeto_id": pasta.name, "current_scene": 1, "status": "ativa", "auto": True, "scenes": cenas}
        prox = jornada.calcular("mini-seladora", sessao)["proximo"]
        self.assertEqual((prox["acao"], prox["status"]), ("gerar_no_flow", "atencao"))
        self.assertIn("gerando a cena 2", prox["detalhe"])
        cenas[1] = {"idx": 1, "state": "erro"}
        self.assertEqual(jornada.calcular("mini-seladora", {**sessao, "last_error": "x"})["proximo"]["rotulo"], "Tentar de novo no Flow")
        for i in range(2):
            (pasta / jornada.PASTA_CLIPES / f"{i + 1}.mp4").write_bytes(b"v")
        self.assertEqual(self.proximo()["acao"], "montar")
        self.assertEqual(jornada.calcular("mini-seladora", None, {"rodando": True})["proximo"]["acao"], "")
        (pasta / "video_final.mp4").write_bytes(b"v")
        self.assertEqual(self.proximo()["acao"], "revisar")
        (pasta / jornada.REVISAO_ARQ).write_text('{"aprovado": true}', encoding="utf-8")
        self.assertEqual(self.proximo()["acao"], "publicar_tiktok")
        (pasta / "status_postagem.json").write_text('{"tiktok": {"postado": true}}', encoding="utf-8")
        self.assertEqual(self.proximo()["acao"], "publicar_shopee")
        (pasta / "status_postagem.json").write_text('{"tiktok": {"postado": true}, "shopee": {"postado": true}}', encoding="utf-8")
        j = jornada.calcular("mini-seladora")
        self.assertTrue(j["concluido"])
        self.assertIsNone(j["proximo"])

    def test_video_local_tambem_conta(self):
        self.produto()
        pasta = jornada.SAIDA / "2026-11-06" / "mini-seladora-v1"
        pasta.mkdir(parents=True)
        (pasta / "video_final.mp4").write_bytes(b"v")
        self.assertEqual(self.proximo()["acao"], "revisar")

    def test_nao_confunde_produto_com_prefixo_parecido(self):
        self.produto()
        outra = jornada.SAIDA_FLOW / "mini-seladora-grande-v1"
        outra.mkdir(parents=True)
        (outra / "roteiro.json").write_text('{"cenas": []}', encoding="utf-8")
        self.assertEqual(jornada.pastas_do_produto("Mini Seladora"), [])


class TestDiagnostico(unittest.TestCase):
    def test_formato(self):
        d = jornada.diagnostico()
        self.assertIn(d["geral"], {"PASS", "WARN", "FAIL"})
        chaves = {i["chave"] for i in d["itens"]}
        self.assertTrue({"ffmpeg", "gemini", "extensao", "downloads"} <= chaves)
        for i in d["itens"]:
            self.assertTrue(i["correcao"])


if __name__ == "__main__":
    unittest.main()
