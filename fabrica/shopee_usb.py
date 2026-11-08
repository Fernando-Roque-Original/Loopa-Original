"""Fila local de rascunhos da Shopee. A Central é a única executora da agenda."""
from __future__ import annotations

import hashlib
import json
import os
import re
import threading
import time
import uuid
from datetime import datetime, timedelta
from pathlib import Path
from subprocess import TimeoutExpired
from tempfile import TemporaryDirectory
from zoneinfo import ZoneInfo

from fabrica import calibracao_shopee, app_celular_api, celular_adb, jornada, roteiro, publicador
from fabrica.config import RAIZ

ARQ = RAIZ / "saida" / "shopee_usb.json"
LOCK = threading.RLock()
TZ = ZoneInfo("America/Bahia")
JANELA = timedelta(minutes=45)
HORARIOS = (10, 14, 19)
PACOTE = "br.fabricaafiliados.celular"
PASTA_USB = f"/sdcard/Android/media/{PACOTE}"
ATIVOS = {"agendado", "transferindo", "executando"}
BLOQUEANTES = ATIVOS | {"conferir", "rascunho"}


def _ler() -> dict:
    try:
        return json.loads(ARQ.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return {}


def _salvar(itens: dict) -> None:
    ARQ.parent.mkdir(parents=True, exist_ok=True)
    tmp = ARQ.with_suffix(".tmp")
    tmp.write_text(json.dumps(itens, ensure_ascii=False, indent=2), encoding="utf-8")
    tmp.replace(ARQ)


def listar() -> list[dict]:
    with LOCK:
        return sorted(_ler().values(), key=lambda x: x["quando"])


def video_final(rel: str) -> Path:
    video = (RAIZ / rel).resolve()
    if not video.is_relative_to(RAIZ / "saida") or video.name != "video_final.mp4" or not video.is_file():
        raise ValueError("Selecione um vídeo final montado pela Central.")
    return video


def _hash(video: Path, destino: Path | None = None) -> str:
    h = hashlib.sha256()
    with video.open("rb") as entrada:
        if destino is None:
            return hashlib.file_digest(entrada, "sha256").hexdigest()
        with destino.open("wb") as saida:
            while bloco := entrada.read(1024 * 1024):
                h.update(bloco)
                saida.write(bloco)
    return h.hexdigest()


def _metadados(video: Path) -> dict:
    pasta = video.parent
    produto = str(jornada._ler_json(pasta / "produto.json").get("produto") or "")
    if not produto:
        produto = str(jornada._ler_json(pasta / "roteiro.json").get("produto") or "")
    leg = pasta / "legenda.txt"
    legenda = leg.read_text(encoding="utf-8") if leg.is_file() else ""
    return {"produto": produto, "busca": roteiro.nome_curto(produto),
            "legenda_sha256": hashlib.sha256(legenda.encode("utf-8")).hexdigest(),
            "legenda_shopee": app_celular_api.legenda_curta(legenda)}


def assinatura(video: Path, destino: Path | None = None) -> dict:
    return {"sha256": _hash(video, destino), **_metadados(video)}


def _aprovado(video: Path, conteudo: dict) -> bool:
    revisao = jornada._ler_json(video.parent / jornada.REVISAO_ARQ)
    return revisao.get("aprovado") is True and revisao.get("shopee_usb") == conteudo


def _ja_enviado(video: Path) -> bool:
    return bool(publicador.ler_status_postagem_video(video.parent).get("shopee", {}).get("postado")) or (
        app_celular_api._status_app().get(video.parent.name, {}).get("etapa") in {"rascunho", "publicado"}
    )


def agendar(rel: str, quando: str = "", imediato: bool = False) -> dict:
    video = video_final(rel)
    rel = str(video.relative_to(RAIZ))
    with LOCK:
        conteudo = assinatura(video)
        if not _aprovado(video, conteudo):
            raise ValueError("Abra a etapa Revisar e aprove a versão atual do vídeo e da legenda.")
        if not conteudo["produto"].strip() or not conteudo["legenda_shopee"].strip():
            raise ValueError("A postagem precisa do nome exato do produto e de uma legenda aprovada.")
        itens = _ler()
        anterior = itens.get(rel, {})
        if anterior.get("status") in BLOQUEANTES - {"agendado"} or _ja_enviado(video):
            raise ValueError("Já existe uma execução ou postagem para esse vídeo. Confira a fila e o celular.")
        agora = datetime.now(TZ)
        usados = {it["quando"] for it in itens.values() if it["video_rel"] != rel and it["status"] in ATIVOS}

        if imediato or quando == "agora":
            dt = agora
        elif quando:
            dt = datetime.strptime(quando, "%Y-%m-%dT%H:%M").replace(tzinfo=TZ)
            if dt <= agora or dt.isoformat() in usados:
                raise ValueError("Escolha um horário futuro e livre em America/Bahia.")
        else:
            for dia in range(366):
                for hora in HORARIOS:
                    dt = (agora + timedelta(days=dia)).replace(hour=hora, minute=0, second=0, microsecond=0)
                    if dt > agora and dt.isoformat() not in usados:
                        break
                else:
                    continue
                break
            else:
                raise ValueError("Não há horários livres no próximo ano.")
        item = {"id": anterior.get("id") or uuid.uuid4().hex, "video_rel": rel, "quando": dt.isoformat(),
                "status": "agendado", "detalhe": "Disparado para envio imediato." if (imediato or quando == "agora") else "",
                "conteudo": conteudo}
        itens[rel] = item
        _salvar(itens)

    if imediato or quando == "agora":
        threading.Thread(target=processar, daemon=True, name="shopee-usb-imediato").start()

    return item


def decidir(rel: str, acao: str) -> None:
    with LOCK:
        itens = _ler()
        item = itens.get(rel)
        estados = {"cancelar": ({"agendado", "transferindo"}, "cancelado"),
                   "confirmar": ({"conferir"}, "rascunho"), "liberar": ({"conferir"}, "cancelado")}
        if acao not in estados or not item or item["status"] not in estados[acao][0]:
            raise ValueError("Essa ação não está disponível para o estado atual da fila.")
        item.update(status=estados[acao][1], detalhe="Decisão manual na Central.")
        _salvar(itens)


def _mudar(item: dict, status: str, detalhe: str, **campos) -> bool:
    with LOCK:
        itens = _ler()
        atual = itens.get(item["video_rel"], {})
        if atual.get("id") != item["id"] or atual.get("status") != item["status"]:
            return False
        atual.update(status=status, detalhe=detalhe[:400], **campos)
        _salvar(itens)
        item.update(atual)
        return True


def _dispositivo_adb() -> dict:
    escolhido = os.getenv("FABRICA_ADB_SERIAL", "").strip()
    conectados = [d for d in celular_adb.dispositivos() if d["estado"] == "device"]
    candidatos = [d for d in conectados if d["serial"] == escolhido] if escolhido else [d for d in conectados if d["usb"]]
    if len(candidatos) == 1:
        return candidatos[0]
    if escolhido.endswith("." + celular_adb.SERVICO_WIFI):
        ultimo_endereco = os.getenv("FABRICA_ADB_WIFI_ENDERECO", "").strip()
        atual = next((d for d in conectados if not d["usb"] and d["serial"] == ultimo_endereco), None)
        if atual is not None:
            return atual
        endereco = celular_adb.endereco_wifi(escolhido) or ultimo_endereco
    else:
        endereco = ""
    if endereco:
        atual = next((d for d in conectados if not d["usb"] and d["serial"] == endereco), None)
        if atual is not None:
            return atual
        celular_adb._adb(["connect", endereco], timeout=5)
        for d in celular_adb.dispositivos():
            if d["serial"] == endereco and d["estado"] == "device":
                return d
    if escolhido:
        raise RuntimeError("O Android configurado está desconectado. Confira a depuração e o serial em adb devices -l.")
    raise RuntimeError("Conecte um Android por USB ou selecione o Android pareado no Wi-Fi com FABRICA_ADB_SERIAL.")


def _serial() -> str:
    return _dispositivo_adb()["serial"]


def _mensagem(serial: str, acao: str, id_: str, transporte: str = "") -> tuple[int, str]:
    args = ["shell", "am", "broadcast", "--user", "current", "-a", f"{PACOTE}.USB_{acao}",
            "-p", PACOTE, "--es", "id", id_]
    if transporte:
        args += ["--es", "transporte", transporte]
    out = celular_adb._adb(args, serial, timeout=15)
    m = re.search(r"Broadcast completed: result=(\d+)(?:, data=\"(.*)\")?", out)
    if not m or int(m[1]) == 0:
        raise RuntimeError("Abra Fábrica Celular e ative o Serviço de Acessibilidade.")
    return int(m[1]), m[2] or ""


def diagnostico() -> dict:
    try:
        d = _dispositivo_adb()
        transporte = "USB" if d["usb"] else "Wi-Fi"
        codigo, detalhe = _mensagem(d["serial"], "PRONTO", "0" * 32, transporte)
        return {"pronto": codigo == 1, "detalhe": detalhe, "serial": d["serial"],
                "modelo": d["modelo"], "transporte": transporte}
    except (OSError, RuntimeError, TimeoutExpired) as exc:
        return {"pronto": False, "detalhe": str(exc)}


def _acompanhar(item: dict) -> None:
    try:
        codigo, detalhe = _mensagem(item["serial"], "STATUS", item["id"])
    except (OSError, RuntimeError, TimeoutExpired) as exc:
        codigo, detalhe = 0, str(exc)
    if codigo == 4:
        _mudar(item, "rascunho", detalhe)
    elif codigo == 6:
        _mudar(item, "erro", detalhe)
    elif codigo == 5 or time.time() - item["enviado_em"] > 600:
        _mudar(item, "conferir", detalhe or "Confira o estado do rascunho no celular antes de tentar novamente.")


def _enviar(item: dict) -> None:
    try:
        video = video_final(item["video_rel"])
    except ValueError as exc:
        _mudar(item, "cancelado", str(exc))
        return
    if not _aprovado(video, item["conteudo"]) or _ja_enviado(video):
        _mudar(item, "cancelado", "A aprovação mudou, ou o vídeo já foi enviado. Confira a revisão.")
        return
    serial = _serial()
    codigo, detalhe = _mensagem(serial, "PRONTO", item["id"])
    if codigo != 1:
        raise RuntimeError(detalhe)
    with TemporaryDirectory(prefix="fabrica-shopee-") as tmp:
        mp4 = Path(tmp) / "video.mp4"
        conteudo = assinatura(video, mp4)
        if conteudo != item["conteudo"] or not _aprovado(video, conteudo) or _ja_enviado(video):
            _mudar(item, "cancelado", "A aprovação mudou, ou o vídeo já foi enviado. Confira a revisão.")
            return
        cal = calibracao_shopee.carregar()
        from app_celular.macros_prontas.gerar_macros import macro_shopee_personalizada
        m_personalizada = macro_shopee_personalizada(cal)
        pedido = Path(tmp) / "pedido.json"
        pedido.write_text(json.dumps({**conteudo, "id": item["id"], "tamanho": mp4.stat().st_size,
                                      "calibracao": cal, "macro": m_personalizada},
                                     ensure_ascii=False), encoding="utf-8")
        if not _mudar(item, "transferindo", "Enviando o MP4 aprovado ao Android."):
            return
        destino = f"{PASTA_USB}/{item['id']}"
        try:
            celular_adb._adb(["shell", "mkdir", "-p", destino], serial)
            celular_adb._adb(["push", str(mp4), f"{destino}/video.mp4"], serial, timeout=300)
            celular_adb._adb(["push", str(pedido), f"{destino}/pedido.json"], serial, timeout=30)
            with LOCK:
                if not _aprovado(video, conteudo) or assinatura(video) != conteudo or _ja_enviado(video):
                    _mudar(item, "cancelado", "O vídeo ou a aprovação mudou durante a transferência.")
                    return
                if datetime.now(TZ) >= datetime.fromisoformat(item["quando"]) + JANELA:
                    _mudar(item, "atrasado", "O horário expirou durante a transferência. Escolha outro horário.")
                    return
                if not _mudar(item, "executando", "Aguardando retorno da Shopee no Android.",
                              serial=serial, enviado_em=time.time()):
                    return
                codigo, detalhe = _mensagem(serial, "INICIAR", item["id"])
                if codigo == 2:
                    _mudar(item, "agendado", detalhe)
        finally:
            if item["status"] != "executando":
                try:
                    celular_adb._adb(["shell", "rm", "-f", f"{destino}/video.mp4", f"{destino}/pedido.json"], serial)
                    celular_adb._adb(["shell", "rmdir", destino], serial)
                except (OSError, RuntimeError, TimeoutExpired):
                    pass


def processar() -> None:
    itens = listar()
    for item in itens:
        if item["status"] == "transferindo":
            _mudar(item, "agendado", "Transferência anterior interrompida. Aguardando nova tentativa.")
        elif item["status"] == "executando":
            _acompanhar(item)
            return
    if any(item["status"] == "conferir" for item in itens):
        return
    agora = datetime.now(TZ)
    for item in itens:
        if item["status"] != "agendado":
            continue
        quando = datetime.fromisoformat(item["quando"])
        if agora >= quando + JANELA:
            _mudar(item, "atrasado", "A janela de 45 minutos expirou. Escolha outro horário.")
        elif agora >= quando:
            try:
                _enviar(item)
            except (OSError, RuntimeError, TimeoutExpired, ValueError) as exc:
                if item["status"] in {"agendado", "transferindo"}:
                    _mudar(item, "agendado", str(exc))
            return
