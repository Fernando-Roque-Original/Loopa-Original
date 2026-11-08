"""Agenda do TikTok: distribuição automática, janela do TikTok e atrasados."""
import tempfile
import unittest
from datetime import datetime
from pathlib import Path

from fabrica import agenda_tiktok as ag


def _cands(n):
    return [{"video_rel": f"saida/v{i}/video_final.mp4", "id": f"v{i}", "produto": f"P{i}"} for i in range(n)]


class TestAgenda(unittest.TestCase):
    def setUp(self):
        self._orig = ag.ARQ
        ag.ARQ = Path(tempfile.mkdtemp()) / "agenda.json"
        self.agora = datetime(2026, 11, 8, 13, 0)

    def tearDown(self):
        ag.ARQ = self._orig

    def test_distribui_n_por_dia_pulando_horario_passado(self):
        ag.salvar_config(2, ["19:00", "12:07"])
        self.assertEqual(ag.distribuir(_cands(5), self.agora), 5)
        quando = [x["quando"] for x in ag.listar(_cands(5))]
        # 12:00 de hoje já passou; minutos arredondados para múltiplos de 5
        self.assertEqual(quando, ["2026-11-08 19:00", "2026-11-09 12:05", "2026-11-09 19:00",
                                  "2026-11-10 12:05", "2026-11-10 19:00"])

    def test_so_da_data_a_quem_nao_tem(self):
        ag.definir("saida/v0/video_final.mp4", "2026-11-09T08:00")
        ag.salvar_config(1, ["19:00"])
        ag.distribuir(_cands(2), self.agora)
        itens = {x["id"]: x["quando"] for x in ag.listar(_cands(2))}
        self.assertEqual(itens["v0"], "2026-11-09 08:00")
        self.assertEqual(itens["v1"], "2026-11-08 19:00")

    def test_proximo_respeita_janela_e_atrasados(self):
        ag.definir("saida/v0/video_final.mp4", "2026-11-08 13:10")   # perto demais
        ag.definir("saida/v1/video_final.mp4", "2026-11-25 10:00")   # longe demais (>10 dias)
        ag.definir("saida/v2/video_final.mp4", "2026-11-09 19:00")
        self.assertEqual(ag.proximo(self.agora)[0], "saida/v2/video_final.mp4")
        self.assertEqual(ag.atrasados(self.agora), ["saida/v0/video_final.mp4"])

    def test_agendado_nao_muda_de_data(self):
        ag.definir("saida/v0/video_final.mp4", "2026-11-09 19:00")
        ag.marcar("saida/v0/video_final.mp4", "agendado")
        with self.assertRaises(ValueError):
            ag.definir("saida/v0/video_final.mp4", "2026-11-10 19:00")


if __name__ == "__main__":
    unittest.main()
