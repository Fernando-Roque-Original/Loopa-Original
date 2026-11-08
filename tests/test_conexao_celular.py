"""Conexão do celular: ordem dos endereços por modo (mesma rede / Tailscale)."""
import unittest
from unittest import mock

from fabrica import conexao_celular as cx

TS_LIGADO = {"instalado": True, "ligado": True, "ip": "100.101.102.103", "nome": "pc", "aparelhos": []}
TS_DESLIGADO = {"instalado": True, "ligado": False, "ip": "", "nome": "", "aparelhos": []}


class TestConexao(unittest.TestCase):
    def test_auto_tenta_rede_depois_tailscale(self):
        with mock.patch.object(cx, "tailscale", return_value=TS_LIGADO):
            i = cx.info(8765, "auto", "192.168.1.15")
        self.assertEqual(i["ordem"], ["http://192.168.1.15:8765", "http://100.101.102.103:8765"])

    def test_so_tailscale(self):
        with mock.patch.object(cx, "tailscale", return_value=TS_LIGADO):
            i = cx.info(8765, "tailscale", "192.168.1.15")
        self.assertEqual(i["ordem"], ["http://100.101.102.103:8765"])

    def test_tailscale_desligado_fica_so_rede(self):
        with mock.patch.object(cx, "tailscale", return_value=TS_DESLIGADO):
            i = cx.info(8765, "auto", "192.168.1.15")
        self.assertEqual(i["ordem"], ["http://192.168.1.15:8765"])
        self.assertEqual(i["tailscale"], "")

    def test_modo_invalido_vira_auto(self):
        with mock.patch.object(cx, "tailscale", return_value=TS_LIGADO):
            self.assertEqual(cx.info(8765, "xyz", "192.168.1.15")["modo"], "auto")

    def test_eh_tailscale(self):
        self.assertTrue(cx.eh_tailscale("100.101.102.104"))
        self.assertFalse(cx.eh_tailscale("192.168.1.20"))
        self.assertFalse(cx.eh_tailscale("lixo"))


if __name__ == "__main__":
    unittest.main()
