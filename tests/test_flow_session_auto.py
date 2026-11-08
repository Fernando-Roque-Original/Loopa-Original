"""Fila do Flow em modo piloto automático (sem internet, sem créditos)."""
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from fabrica import flow_session


class TestSessaoAuto(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        base = Path(self.tmp.name)
        self.patches = [
            mock.patch.object(flow_session, "SESSION_DIR", base),
            mock.patch.object(flow_session, "ACTIVE_PATH", base / "sessao_ativa.json"),
        ]
        for p in self.patches:
            p.start()

    def tearDown(self):
        for p in self.patches:
            p.stop()
        self.tmp.cleanup()

    def test_auto_e_salvo_e_reaproveitar_liga_o_auto(self):
        s = flow_session.iniciar("pacote-v1", 2)["session"]
        self.assertFalse(s["auto"])
        r = flow_session.iniciar("pacote-v1", 2, auto=True)
        self.assertTrue(r["reused"])
        self.assertTrue(flow_session.carregar()["auto"])

    def test_cenas_avancam_e_montagem_fica_pendente(self):
        sid = flow_session.iniciar("pacote-v1", 2, auto=True)["session"]["session_id"]
        flow_session.registrar_evento(sid, "geracao_iniciada", scene_idx=0)
        flow_session.registrar_evento(sid, "clip_capturado", scene_idx=0, filename="1.mp4")
        s = flow_session.carregar()
        self.assertEqual((s["current_scene"], s["scenes"][1]["state"]), (1, "preparando"))
        flow_session.registrar_evento(sid, "clip_capturado", scene_idx=1, filename="2.mp4")
        self.assertTrue(flow_session.precisa_montagem(flow_session.carregar()))

    def test_erro_e_nova_tentativa(self):
        sid = flow_session.iniciar("pacote-v1", 1, auto=True)["session"]["session_id"]
        flow_session.registrar_evento(sid, "erro_cena", scene_idx=0, detalhe="sem créditos")
        self.assertEqual(flow_session.carregar()["scenes"][0]["state"], "erro")
        flow_session.registrar_evento(sid, "retry_cena", scene_idx=0)
        self.assertEqual(flow_session.carregar()["scenes"][0]["state"], "preparando")


if __name__ == "__main__":
    unittest.main()
