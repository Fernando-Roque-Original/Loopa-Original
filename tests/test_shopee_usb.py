import json
import tempfile
import unittest
from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import patch

from app_celular.macros_prontas.gerar_macros import macro_shopee_usb
from fabrica import shopee_usb as usb


class TestShopeeUsb(unittest.TestCase):
    def setUp(self):
        self.raiz = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(usb, "RAIZ", self.raiz))
        self.enterContext(patch.object(usb, "ARQ", self.raiz / "saida" / "fila.json"))
        self.enterContext(patch.object(usb.calibracao_shopee, "ARQ", self.raiz / "saida" / "calibracao.json"))
        self.enterContext(patch.object(usb, "_ja_enviado", return_value=False))
        self.rel = "saida/flow/demo/video_final.mp4"
        self.video = self.raiz / self.rel
        self.video.parent.mkdir(parents=True)
        self.video.write_bytes(b"video aprovado")
        self.legenda = self.video.with_name("legenda.txt")
        self.legenda.write_text("Legenda aprovada", encoding="utf-8")
        self.video.with_name("produto.json").write_text('{"produto": "Produto de teste"}', encoding="utf-8")

    def aprovar(self):
        revisao = {"aprovado": True, "shopee_usb": usb.assinatura(self.video)}
        self.video.with_name("revisao.json").write_text(json.dumps(revisao), encoding="utf-8")

    def para_agora(self, item):
        item["quando"] = (datetime.now(usb.TZ) - timedelta(seconds=5)).isoformat()
        usb._salvar({self.rel: item})

    def test_exige_aprovacao_da_versao_atual(self):
        with self.assertRaisesRegex(ValueError, "aprovação|aprove"):
            usb.agendar(self.rel)
        self.aprovar()
        self.legenda.write_text("Legenda editada", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "aprove"):
            usb.agendar(self.rel)

    def test_aborta_se_arquivo_muda_apos_agendar(self):
        self.aprovar()
        self.para_agora(usb.agendar(self.rel))
        self.video.write_bytes(b"video substituido")
        with patch.object(usb, "_serial", return_value="USB"), patch.object(usb, "_mensagem", return_value=(1, "")), \
                patch.object(usb.celular_adb, "_adb") as adb:
            usb.processar()
        adb.assert_not_called()
        self.assertEqual(usb.listar()[0]["status"], "cancelado")

    def test_perda_da_resposta_nao_repete_comando(self):
        self.aprovar()
        self.para_agora(usb.agendar(self.rel))
        with patch.object(usb, "_serial", return_value="USB"), patch.object(usb.celular_adb, "_adb"), \
                patch.object(usb, "_mensagem", side_effect=[(1, ""), RuntimeError("USB desconectado"), (5, "Conferir")]) as msg:
            usb.processar()
            self.assertEqual(usb.listar()[0]["status"], "executando")
            usb.processar()
            self.assertEqual(usb.listar()[0]["status"], "conferir")
            usb.processar()
            self.assertEqual([c.args[1] for c in msg.call_args_list], ["PRONTO", "INICIAR", "STATUS"])
        with self.assertRaisesRegex(ValueError, "Já existe"):
            usb.agendar(self.rel)
        usb.decidir(self.rel, "confirmar")
        self.assertEqual(usb.listar()[0]["status"], "rascunho")

    def test_wifi_exige_selecao_explicita(self):
        wifi = {"serial": "192.168.2.42:37119", "estado": "device", "modelo": "Redmi", "usb": False}
        cabo = {"serial": "redmi", "estado": "device", "modelo": "Redmi", "usb": True}
        with patch.object(usb.celular_adb, "dispositivos", return_value=[wifi, cabo]), \
                patch.dict(usb.os.environ, {"FABRICA_ADB_SERIAL": ""}):
            self.assertEqual(usb._serial(), cabo["serial"])
        with patch.object(usb.celular_adb, "dispositivos", return_value=[wifi, cabo]), \
                patch.dict(usb.os.environ, {"FABRICA_ADB_SERIAL": wifi["serial"]}), \
                patch.object(usb, "_mensagem", return_value=(1, "Android pronto.")) as mensagem:
            self.assertEqual(usb.diagnostico()["transporte"], "Wi-Fi")
            mensagem.assert_called_once_with(wifi["serial"], "PRONTO", "0" * 32, "Wi-Fi")
        with patch.object(usb.celular_adb, "dispositivos", return_value=[wifi]), \
                patch.dict(usb.os.environ, {"FABRICA_ADB_SERIAL": ""}):
            with self.assertRaisesRegex(RuntimeError, "selecione"):
                usb._serial()

    def test_redescobre_o_android_pareado_em_outro_endereco(self):
        serial = "adb-redmi-id._adb-tls-connect._tcp"
        wifi = {"serial": "192.168.2.42:37119", "estado": "device", "modelo": "Redmi", "usb": False}
        anuncio = "=;wlan0;IPv4;adb-redmi-id;_adb-tls-connect._tcp;local;Android.local;192.168.2.42;37119;"
        with patch.dict(usb.os.environ, {"FABRICA_ADB_SERIAL": serial}), \
                patch.object(usb.celular_adb.subprocess, "check_output", return_value=anuncio), \
                patch.object(usb.celular_adb, "dispositivos", side_effect=[[], [wifi]]), \
                patch.object(usb.celular_adb, "_adb") as adb:
            self.assertEqual(usb._serial(), wifi["serial"])
        adb.assert_called_once_with(["connect", wifi["serial"]], timeout=5)

    def test_macro_abre_todos_antes_da_busca_e_do_adicionar(self):
        passos = macro_shopee_usb()["passos"]
        self.assertFalse(any(p["texto"] == "Minhas Curtidas" for p in passos))
        por_zona = {p.get("zonaUsb"): i for i, p in enumerate(passos)}
        aba, consulta, adicionar = (por_zona[k] for k in ("produtos_todos", "pesquisar_produto", "adicionar_produto"))
        self.assertEqual(consulta, aba + 1)
        self.assertEqual(adicionar, consulta + 1)
        self.assertEqual(passos[aba]["texto"], "Todos")
        self.assertEqual(passos[consulta]["valor"], "{PRODUTO}")
        self.assertTrue(passos[consulta]["enter"])
        self.assertEqual(passos[adicionar]["ancora"], "{PRODUTO}")
        self.assertNotIn("reservaAba", passos[adicionar])

    def test_calibracao_salva_zonas_de_acoes_conhecidas(self):
        cal = usb.calibracao_shopee
        tela, zona = [1080, 2340], [0.12, 0.2, 0.22, 0.3]
        self.assertEqual(cal.salvar("biblioteca", tela, zona)["zonas"]["biblioteca"], zona)
        self.assertEqual(cal.carregar()["tela"], tela)
        with self.assertRaisesRegex(ValueError, "função"):
            cal.salvar("publicar", tela, zona)
        with self.assertRaisesRegex(ValueError, "retângulo"):
            cal.salvar("biblioteca", tela, [0.5, 0.5, 0.1, 0.1])
        with self.assertRaisesRegex(ValueError, "resolução"):
            cal.salvar("rascunhos", [720, 1280], zona)
        self.assertEqual(cal.salvar("biblioteca", None, None)["zonas"], {})

    def test_calibracao_estado_tela_identifica_resolucao_e_foco(self):
        cal = usb.calibracao_shopee
        def falso_adb(args, serial=None, timeout=5, binario=False):
            if "dumpsys" in args:
                return "mCurrentFocus=Window{123 u0 com.shopee.br/com.shopee.app.MainActivity}"
            if "wm" in args:
                return "Physical size: 1080x2340\n"
            return ""

        with patch.object(cal.celular_adb, "_adb", side_effect=falso_adb):
            estado = cal.estado_tela("fake-serial")
            self.assertEqual(estado, {"tela": [1080, 2340], "shopee": True})

    def test_calibracao_adicionar_remover_e_mover_cliques(self):
        cal = usb.calibracao_shopee
        tela, zona = [1080, 2340], [0.15, 0.25, 0.35, 0.45]
        # Adiciona um clique personalizado após "criar"
        dados = cal.adicionar_passo("Fechar popup", depois_de="criar")
        passos = dados["passos"]
        novo = next((p for p in passos if p["nome"] == "Fechar popup"), None)
        self.assertIsNotNone(novo)
        self.assertFalse(novo["padrao"])
        idx_criar = next(i for i, p in enumerate(passos) if p["id"] == "criar")
        idx_novo = next(i for i, p in enumerate(passos) if p["id"] == novo["id"])
        self.assertEqual(idx_novo, idx_criar + 1)

        # Salva área para o clique personalizado
        res = cal.salvar(novo["id"], tela, zona)
        self.assertEqual(res["zonas"][novo["id"]], zona)

        # Move o clique personalizado para baixo
        cal.mover_passo(novo["id"], direcao="descer")
        passos_apos_mover = cal.carregar()["passos"]
        idx_movido = next(i for i, p in enumerate(passos_apos_mover) if p["id"] == novo["id"])
        self.assertEqual(idx_movido, idx_novo + 1)

        # Remove o clique personalizado
        dados_removido = cal.remover_passo(novo["id"])
        self.assertNotIn(novo["id"], [p["id"] for p in dados_removido["passos"]])
        self.assertNotIn(novo["id"], dados_removido["zonas"])

    def test_calibracao_remover_passo_padrao_e_restaurar(self):
        cal = usb.calibracao_shopee
        dados = cal.remover_passo("rotulo_ia")
        self.assertNotIn("rotulo_ia", [p["id"] for p in dados["passos"]])
        self.assertIn("rotulo_ia", dados["desativados"])

        # Restaura os passos padrão
        dados_restaurados = cal.restaurar_passos_padrao()
        self.assertIn("rotulo_ia", [p["id"] for p in dados_restaurados["passos"]])
        self.assertEqual(dados_restaurados["desativados"], [])
        self.assertEqual(len(dados_restaurados["passos"]), len(cal.PASSOS_PADRAO))

    def test_macro_shopee_personalizada(self):
        from app_celular.macros_prontas.gerar_macros import macro_shopee_personalizada
        cal = usb.calibracao_shopee
        cal.restaurar_passos_padrao()
        # Remove rotulo_ia e adiciona um clique custom
        cal.remover_passo("rotulo_ia")
        cal.adicionar_passo("Aceitar aviso", depois_de="criar")
        dados_cal = cal.carregar()

        m = macro_shopee_personalizada(dados_cal)
        passos_zonas = [p.get("zonaUsb") for p in m["passos"] if p.get("zonaUsb")]
        self.assertNotIn("rotulo_ia", passos_zonas)
        custom_step = next((p for p in m["passos"] if p.get("desc") == "Aceitar aviso"), None)
        self.assertIsNotNone(custom_step)
        self.assertTrue(custom_step["gesto"])
        self.assertEqual(custom_step["tipo"], "clique")
        cal.restaurar_passos_padrao()

    def test_espelho_ler_mpjpeg_extrai_quadros_completos(self):
        from io import BytesIO
        from fabrica import espelho_android
        dados = (b"--quadro\r\nContent-Type: image/jpeg\r\nContent-Length: 4\r\n\r\nFOTO"
                 b"\r\n--quadro\r\nContent-Type: image/jpeg\r\nContent-Length: 5\r\n\r\nFOTO2\r\n")
        quadros = list(espelho_android.ler_mpjpeg(BytesIO(dados)))
        self.assertEqual(quadros, [b"FOTO", b"FOTO2"])

    def test_proximo_horario_padrao_usa_fuso_da_bahia(self):
        self.aprovar()
        quando = datetime.fromisoformat(usb.agendar(self.rel)["quando"])
        self.assertIn(quando.hour, usb.HORARIOS)
        self.assertEqual(quando.minute, 0)
        self.assertEqual(quando.utcoffset(), timedelta(hours=-3))
        self.assertGreater(quando, datetime.now(usb.TZ))

    def test_publicar_agora_imediato(self):
        self.aprovar()
        with patch.object(usb.threading, "Thread") as mock_thread:
            item = usb.agendar(self.rel, imediato=True)
            self.assertEqual(item["status"], "agendado")
            mock_thread.assert_called_once()
            quando_dt = datetime.fromisoformat(item["quando"])
            self.assertLessEqual(abs((datetime.now(usb.TZ) - quando_dt).total_seconds()), 5)

