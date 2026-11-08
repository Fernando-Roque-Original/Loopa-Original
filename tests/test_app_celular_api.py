"""Pareamento e fila do app Fábrica Celular."""
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from fabrica import app_celular_api as appcel


class TestPareamento(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        b = Path(self.tmp.name)
        self.p = [mock.patch.object(appcel, "ARQ_APARELHOS", b / "a.json"),
                  mock.patch.object(appcel, "ARQ_CODIGO", b / "c.json"),
                  mock.patch.object(appcel, "ARQ_STATUS", b / "s.json")]
        for p in self.p:
            p.start()

    def tearDown(self):
        for p in self.p:
            p.stop()
        self.tmp.cleanup()

    def test_codigo_certo_da_token_e_e_de_uso_unico(self):
        cod = appcel.novo_codigo()["codigo"]
        st, res = appcel.parear(cod, "Galaxy A54")
        self.assertEqual(st, 200)
        self.assertTrue(appcel.autenticar(res["token"]))
        self.assertFalse(appcel.autenticar("token-falso"))
        self.assertEqual(appcel.parear(cod, "outro")[0], 403)  # já usado

    def test_limite_de_tentativas(self):
        cod = appcel.novo_codigo()["codigo"]
        errado = "000000" if cod != "000000" else "111111"
        for _ in range(appcel.MAX_TENTATIVAS):
            self.assertEqual(appcel.parear(errado, "x")[0], 403)
        self.assertEqual(appcel.parear(cod, "x")[0], 429)  # bloqueado mesmo com o certo

    def test_remover_aparelho_invalida_token(self):
        st, res = appcel.parear(appcel.novo_codigo()["codigo"], "A")
        ap = appcel.aparelhos()[0]
        self.assertTrue(appcel.remover_aparelho(ap["id"]))
        self.assertIsNone(appcel.autenticar(res["token"]))

    def test_fila_so_aprovados_nao_postados(self):
        with tempfile.TemporaryDirectory() as d:
            vids = []
            for nome, shopee, tiktok in (("a", False, False), ("b", True, True), ("c", False, False), ("d", True, False)):
                pasta = Path(d) / nome
                pasta.mkdir()
                (pasta / "video_final.mp4").write_bytes(b"x" * 10)
                vids.append({"id": nome, "pasta": str(pasta), "video_path": str(pasta / "video_final.mp4"),
                             "legenda": "L", "postado_shopee": shopee, "postado_tiktok": tiktok, "link_afiliado": ""})
            fila = appcel.montar_fila(vids, lambda p: p.name != "c", lambda n: n)
            self.assertEqual([f["id"] for f in fila], ["a", "d"])  # b já foi às 2 redes; c não aprovado
            self.assertEqual(fila[1]["pendente_em"], ["tiktok"])
            appcel.registrar_status("d", "baixado", plataforma="tiktok")
            d_ = appcel.montar_fila(vids, lambda p: True, str)
            self.assertEqual(next(f for f in d_ if f["id"] == "d")["status_por_rede"]["tiktok"], "baixado")
            appcel.registrar_status("d", "rascunho", plataforma="tiktok")  # celular salvou: sai da fila
            self.assertNotIn("d", [f["id"] for f in appcel.montar_fila(vids, lambda p: True, str)])
            appcel.registrar_status("a", "publicado", plataforma="shopee")
            self.assertEqual(appcel.montar_fila(vids, lambda p: True, str)[0]["pendente_em"], ["tiktok"])
            ARQ = appcel.ARQ_STATUS
            ARQ.unlink()
            vids = vids[:1]
            appcel.registrar_status("a", "baixado")
            self.assertEqual(appcel.montar_fila(vids, lambda p: True, str)[0]["status"], "baixado")


class TestLegendaCurta(unittest.TestCase):
    def test_cabe_no_limite_da_shopee(self):
        leg = ("Chega de pacotes murchos! 🔥 O Mini Seladora Teste (sela em 2s) está saindo por R$ 29,90. "
               "Garanta o seu clicando no produto marcado no vídeo!\n\n#achadinhos #shopeevideo #achadinhosdashopee #utilidades")
        c = appcel.legenda_curta(leg)
        self.assertLessEqual(len(c), 150)
        self.assertTrue(c.startswith("Chega de pacotes murchos!"))
        self.assertIn("#achadinhos", c)
        self.assertEqual(appcel.legenda_curta("curta #a"), "curta #a")
        self.assertLessEqual(len(appcel.legenda_curta("x" * 400)), 150)


if __name__ == "__main__":
    unittest.main()
