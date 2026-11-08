"""Radar de tendências: números reais, notas transparentes e crescimento entre leituras."""
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

from fabrica import shopee, tendencias


class TestNumeros(unittest.TestCase):
    def test_vendidos(self):
        self.assertEqual(tendencias.vendidos_do_texto("1,2 mil vendidos"), 1200)
        self.assertEqual(tendencias.vendidos_do_texto("10mil+ vendidos"), 10000)
        self.assertEqual(tendencias.vendidos_do_texto("523 vendidos"), 523)
        self.assertEqual(tendencias.vendidos_do_texto("R$ 29,90 · 2,5mil vendidos"), 2500)
        self.assertIsNone(tendencias.vendidos_do_texto("sem dado"))

    def test_preco(self):
        self.assertEqual(tendencias.numero("R$ 1.299,90"), 1299.9)
        self.assertEqual(tendencias.numero("29,90"), 29.9)
        self.assertEqual(tendencias.numero("1.234"), 1234)

    def test_comissao_da_api(self):
        self.assertEqual(shopee.comissao_pct({"commissionRate": "0.14"}), "14")
        self.assertEqual(shopee.comissao_pct({"commissionRate": "0.105"}), "10.5")
        self.assertEqual(shopee.comissao_pct({}), "")


class TestRadar(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        base = Path(self.tmp.name)
        self.p = [mock.patch.object(tendencias, "ARQ_CANDIDATOS", base / "c.json"),
                  mock.patch.object(tendencias, "ARQ_EXTRAS", base / "e.json"),
                  mock.patch.object(tendencias, "ARQ_PEDIDO", base / "p.json")]
        for p in self.p:
            p.start()

    def tearDown(self):
        for p in self.p:
            p.stop()
        self.tmp.cleanup()

    def item(self, vendas, **kw):
        return {"item_id": "123", "produto": "Mini seladora portátil USB", "preco": "29,90",
                "vendas": vendas, "nota": "4.8", "comissao": "14", "foto": "https://x/y.jpg", **kw}

    def test_sem_segunda_leitura_nao_inventa_crescimento(self):
        tendencias.registrar([self.item(5000)], "teste")
        dados = tendencias.listar()
        c = dados["em_alta"][0]
        self.assertIsNone(c["vendas_dia"])
        self.assertEqual(dados["ascensao"], [])
        self.assertIn("precisa de uma 2ª leitura", " ".join(c["alertas"]))
        self.assertEqual(c["nicho"], "cozinha")

    def test_crescimento_entre_leituras_vira_ascensao(self):
        agora = time.time()
        with mock.patch("time.time", return_value=agora - 86400):
            tendencias.registrar([self.item(2000)], "teste")
        with mock.patch("time.time", return_value=agora):
            tendencias.registrar([self.item(2600)], "teste")
        c = tendencias.listar()["ascensao"][0]
        self.assertAlmostEqual(c["vendas_dia"], 600, delta=1)
        self.assertAlmostEqual(c["crescimento_pct_dia"], 30, delta=0.5)
        self.assertEqual(c["rotulo"], "ascensao")
        self.assertTrue(any("vendas/dia" in m for m in c["motivos"]))

    def test_descartar_esconde(self):
        tendencias.registrar([self.item(100)], "teste")
        self.assertTrue(tendencias.descartar("shopee:123"))
        self.assertEqual(tendencias.listar()["total"], 0)

    def test_fila_do_piloto_so_tem_reais_e_some_quando_usado(self):
        self.assertEqual(tendencias.fila_para_piloto(), [])  # vazio = piloto deve parar
        tendencias.registrar([self.item(5000), {"item_id": "7", "produto": "Sem foto nenhuma aqui", "vendas": 9000}], "t")
        fila = tendencias.fila_para_piloto()
        self.assertEqual([c["id"] for c in fila], ["shopee:123"])
        tendencias.marcar_usado("shopee:123")
        self.assertEqual(tendencias.fila_para_piloto(), [])

    def test_pedido_de_coleta_entregue_uma_vez_e_com_intervalo(self):
        p = tendencias.pedir_coleta_navegador()
        self.assertTrue(all("sortBy=sales" in u and "fab_radar=1" in u for u in p["urls"]))
        self.assertLessEqual(len(p["urls"]), tendencias.MAX_PAGINAS_POR_PEDIDO)
        self.assertIsNotNone(tendencias.pegar_pedido_coleta())
        self.assertIsNone(tendencias.pegar_pedido_coleta())  # não repete
        mesmo = tendencias.pedir_coleta_navegador(intervalo_min_s=3600)
        self.assertEqual(mesmo["id"], p["id"])  # dentro do intervalo reaproveita

    def test_item_sem_nome_e_ignorado(self):
        self.assertEqual(tendencias.registrar([{"produto": "ab"}], "teste")["novos"], 0)


if __name__ == "__main__":
    unittest.main()
