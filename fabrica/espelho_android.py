"""Transmissão ao vivo da tela do Android pela ADB.

O scrcpy-server roda no celular e entrega H.264 bruto por um túnel `adb forward`.
O ffmpeg converte o vídeo em quadros JPEG, que a Central serve como MJPEG
(`multipart/x-mixed-replace`) para qualquer aba aberta neste PC. A sessão é
compartilhada entre as abas e se encerra sozinha quando ninguém está assistindo.
"""
from __future__ import annotations

import os
import random
import re
import shutil
import socket
import subprocess
import threading
import time
from collections import deque
from collections.abc import Iterator

from fabrica import celular_adb

JAR_NO_CELULAR = "/data/local/tmp/fabrica-scrcpy.jar"
LOCAIS_SERVIDOR = ("/usr/local/share/scrcpy/scrcpy-server", "/usr/share/scrcpy/scrcpy-server",
                   "/opt/scrcpy/scrcpy-server", "/snap/scrcpy/current/usr/share/scrcpy/scrcpy-server")
TAMANHO_MAX = 1280   # lado maior do vídeo, em pixels
FPS_MAX = 30
OCIOSO_S = 10        # encerra a transmissão sem espectadores
FRONTEIRA = "quadro"


def _servidor_scrcpy() -> tuple[str, str]:
    """(caminho do scrcpy-server no PC, versão exigida pelo servidor)."""
    caminho = os.getenv("SCRCPY_SERVER_PATH") or next((p for p in LOCAIS_SERVIDOR if os.path.isfile(p)), "")
    if not caminho or not os.path.isfile(caminho):
        raise RuntimeError("Instale o scrcpy (com o scrcpy-server) para ver a tela do Android ao vivo.")
    versao = os.getenv("SCRCPY_SERVER_VERSION", "").strip()
    if not versao:
        scrcpy = shutil.which("scrcpy")
        if not scrcpy:
            raise RuntimeError("Defina SCRCPY_SERVER_VERSION ou instale o comando scrcpy.")
        saida = subprocess.run([scrcpy, "--version"], capture_output=True, text=True, timeout=10).stdout
        m = re.match(r"scrcpy (\S+)", saida)
        if not m:
            raise RuntimeError("Não consegui ler a versão do scrcpy.")
        versao = m[1]
    return caminho, versao


def ler_mpjpeg(fluxo) -> Iterator[bytes]:
    """Quadros JPEG da saída `-f mpjpeg` do ffmpeg."""
    while True:
        linha = fluxo.readline()
        if not linha:
            return
        if not linha.lower().startswith(b"content-length:"):
            continue
        tamanho = int(linha.split(b":", 1)[1])
        while (linha := fluxo.readline()) not in (b"\r\n", b"\n"):
            if not linha:
                return
        dados = fluxo.read(tamanho)
        if len(dados) < tamanho:
            return
        yield dados


class Espelho:
    def __init__(self) -> None:
        self._lock = threading.Lock()          # início/parada da sessão
        self._cond = threading.Condition()     # quadros e estado
        self._quadro = b""
        self._seq = 0
        self._ativo = False
        self._erro = ""
        self._geracao = 0
        self._serial = ""
        self._uso = 0.0
        self._recursos: dict = {}

    # ---------------------------------------------------------------- sessão
    def _garantir(self, serial: str) -> None:
        with self._lock:
            with self._cond:
                if self._ativo and self._serial == serial:
                    self._uso = time.monotonic()
                    return
            self._parar()
            self._iniciar(serial)

    def _iniciar(self, serial: str) -> None:
        adb = celular_adb.achar_adb()
        ffmpeg = shutil.which("ffmpeg")
        if not adb or not ffmpeg:
            raise RuntimeError("Instale adb e ffmpeg para ver a tela do Android ao vivo.")
        caminho, versao = _servidor_scrcpy()
        # O scrcpy-server apaga o próprio .jar ao iniciar; reenviar a cada sessão.
        celular_adb._adb(["push", caminho, JAR_NO_CELULAR], serial, timeout=30)
        scid = f"{random.randrange(1, 0x7FFFFFFF):08x}"
        porta = int(celular_adb._adb(["forward", "tcp:0", f"localabstract:scrcpy_{scid}"], serial, timeout=10).strip())
        rec: dict = {"serial": serial, "porta": porta, "log": deque(maxlen=6)}
        try:
            rec["servidor"] = subprocess.Popen(
                [adb, "-s", serial, "shell", f"CLASSPATH={JAR_NO_CELULAR}", "app_process", "/",
                 "com.genymobile.scrcpy.Server", versao, f"scid={scid}", "tunnel_forward=true",
                 "audio=false", "control=false", "raw_stream=true", "video_codec=h264",
                 f"max_size={TAMANHO_MAX}", f"max_fps={FPS_MAX}", "video_bit_rate=6000000",
                 "log_level=warn"],
                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
            threading.Thread(target=self._drenar_log, args=(rec,), daemon=True).start()
            sock, primeiro = self._conectar(rec)
            rec["sock"] = sock
            rec["ffmpeg"] = subprocess.Popen(
                # Sem "-fflags nobuffer": com H.264 bruto ele faz o ffmpeg descartar os quadros.
                [ffmpeg, "-hide_banner", "-loglevel", "error", "-flags", "low_delay", "-threads", "1",
                 "-probesize", "32", "-analyzeduration", "0", "-f", "h264", "-i", "pipe:0",
                 "-an", "-fps_mode", "passthrough", "-q:v", "4", "-f", "mpjpeg", "-boundary_tag", FRONTEIRA, "pipe:1"],
                stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        except BaseException:
            self._liberar(rec)
            raise
        with self._cond:
            self._geracao += 1
            geracao = self._geracao
            self._recursos, self._serial = rec, serial
            self._ativo, self._erro, self._quadro = True, "", b""
            self._uso = time.monotonic()
        for alvo, args in ((self._alimentar, (geracao, rec, primeiro)), (self._decodificar, (geracao, rec)),
                           (self._vigiar, (geracao,))):
            threading.Thread(target=alvo, args=args, daemon=True).start()

    def _conectar(self, rec: dict) -> tuple[socket.socket, bytes]:
        # O túnel do adb aceita a conexão antes do servidor escutar e a fecha
        # em seguida; só vale quando o primeiro pedaço do vídeo chega.
        limite = time.monotonic() + 12
        while time.monotonic() < limite:
            if rec["servidor"].poll() is not None:
                break
            try:
                sock = socket.create_connection(("127.0.0.1", rec["porta"]), timeout=3)
                sock.settimeout(4)
                primeiro = sock.recv(65536)
            except OSError:
                primeiro, sock = b"", None
            if primeiro:
                sock.settimeout(8)
                return sock, primeiro
            if sock:
                sock.close()
            time.sleep(0.25)
        detalhe = " ".join(rec["log"]).strip()
        raise RuntimeError("O Android não iniciou a transmissão da tela." + (f" ({detalhe[:200]})" if detalhe else ""))

    @staticmethod
    def _drenar_log(rec: dict) -> None:
        for linha in rec["servidor"].stderr:
            rec["log"].append(linha.decode("utf-8", "replace").strip())

    def _alimentar(self, geracao: int, rec: dict, primeiro: bytes) -> None:
        erro = "O Android encerrou a transmissão da tela."
        try:
            entrada = rec["ffmpeg"].stdin
            entrada.write(primeiro)
            while dados := rec["sock"].recv(262144):
                entrada.write(dados)
                entrada.flush()
        except socket.timeout:
            erro = "A tela do Android parou de chegar pela ADB."
        except OSError:
            pass
        self._encerrar(geracao, erro)

    def _decodificar(self, geracao: int, rec: dict) -> None:
        for quadro in ler_mpjpeg(rec["ffmpeg"].stdout):
            with self._cond:
                if geracao != self._geracao:
                    return
                self._quadro = quadro
                self._seq += 1
                self._cond.notify_all()
        self._encerrar(geracao, "O conversor de vídeo (ffmpeg) parou.")

    def _vigiar(self, geracao: int) -> None:
        while True:
            time.sleep(2)
            with self._cond:
                if geracao != self._geracao or not self._ativo:
                    return
                ocioso = time.monotonic() - self._uso > OCIOSO_S
            if ocioso:
                self._encerrar(geracao, "")
                return

    def _encerrar(self, geracao: int, erro: str) -> None:
        with self._cond:
            if geracao != self._geracao or not self._ativo:
                return
            self._ativo, self._erro = False, erro
            rec, self._recursos = self._recursos, {}
            self._cond.notify_all()
        self._liberar(rec)

    def _parar(self) -> None:
        with self._cond:
            self._geracao += 1
            self._ativo = False
            rec, self._recursos = self._recursos, {}
            self._cond.notify_all()
        self._liberar(rec)

    @staticmethod
    def _liberar(rec: dict) -> None:
        if rec.get("sock"):
            try:
                rec["sock"].shutdown(socket.SHUT_RDWR)
            except OSError:
                pass
            rec["sock"].close()
        for nome in ("ffmpeg", "servidor"):
            proc = rec.get(nome)
            if proc and proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=3)
                except subprocess.TimeoutExpired:
                    proc.kill()
        if rec.get("porta"):
            try:
                celular_adb._adb(["forward", "--remove", f"tcp:{rec['porta']}"], rec["serial"], timeout=5)
            except (OSError, RuntimeError, subprocess.TimeoutExpired):
                pass

    # -------------------------------------------------------------- consumo
    def quadros(self, serial: str) -> Iterator[bytes]:
        """Gera os quadros JPEG mais recentes; pula quadros se o cliente atrasar."""
        self._garantir(serial)
        with self._cond:
            geracao, visto = self._geracao, 0
        while True:
            with self._cond:
                self._uso = time.monotonic()
                if self._seq == visto and self._ativo and geracao == self._geracao:
                    self._cond.wait(2)
                if geracao != self._geracao or not self._ativo:
                    raise RuntimeError(self._erro or "A transmissão foi encerrada.")
                if self._seq == visto or not self._quadro:
                    continue
                visto, quadro = self._seq, self._quadro
            yield quadro

    def parar(self) -> None:
        with self._lock:
            self._parar()


ESPELHO = Espelho()
