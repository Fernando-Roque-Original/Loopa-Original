"""Editor de vídeo: o que fica salvo por cena (sem precisar de FFmpeg)."""
import tempfile
import unittest
from pathlib import Path

from fabrica import editor_video


class TestEditor(unittest.TestCase):
    def test_salva_so_cenas_com_mudanca_e_limpa_corte_do_final(self):
        with tempfile.TemporaryDirectory() as d:
            pasta = Path(d)
            editor_video.salvar_edicao(pasta, {"final": {"inicio": 0, "fim": 10}})
            cenas = editor_video.salvar_cenas(pasta, [
                {"n": 1, "inicio": 0, "fim": None, "audio": "padrao"},
                {"n": 2, "inicio": "0,5", "fim": "5", "audio": "mudo"},
                {"n": 3, "audio": "inventado"},
            ])
            self.assertEqual(cenas, {"2": {"inicio": 0.5, "fim": 5.0, "audio": "mudo"}})
            self.assertNotIn("final", editor_video.ler_edicao(pasta))

    def test_clipe_sem_corte_volta_igual(self):
        with tempfile.TemporaryDirectory() as d:
            pasta = Path(d)
            editor_video.salvar_cenas(pasta, [{"n": 1, "audio": "narrado"}])
            bruto = pasta / "1.mp4"
            clipe, audio = editor_video.preparar_clipe(bruto, 1, pasta)
            self.assertEqual((clipe, audio), (bruto, "narrado"))


if __name__ == "__main__":
    unittest.main()
