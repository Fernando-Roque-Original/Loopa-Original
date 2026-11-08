"""Controle do "Navegador da Fábrica" (Chrome com perfil próprio, aberto por NAVEGADOR_FABRICA.bat).

Mesma ideia do OpenBrowser (Playwright), sem precisar de chave de IA: conecta no Chrome pela
porta 9222 (só localhost) e expõe comandos simples para a Central e para testes.

Uso:  .venv\\Scripts\\python.exe -m fabrica.navegador abas
      .venv\\Scripts\\python.exe -m fabrica.navegador foto <trecho_da_url> saida.png
      .venv\\Scripts\\python.exe -m fabrica.navegador js <trecho_da_url> "document.title"
      .venv\\Scripts\\python.exe -m fabrica.navegador abrir <url>
      .venv\\Scripts\\python.exe -m fabrica.navegador clicar <trecho_da_url> "texto do botão"
"""
from __future__ import annotations

import json
import sys
import urllib.request

CDP = "http://127.0.0.1:9222"


def disponivel() -> bool:
    try:
        with urllib.request.urlopen(CDP + "/json/version", timeout=2) as r:
            return r.status == 200
    except Exception:  # noqa: BLE001
        return False


def _conectar():
    from playwright.sync_api import sync_playwright

    pw = sync_playwright().start()
    nav = pw.chromium.connect_over_cdp(CDP)
    return pw, nav


def _paginas(nav):
    return [p for ctx in nav.contexts for p in ctx.pages]


def _pagina(nav, trecho: str):
    for p in _paginas(nav):
        if trecho in p.url:
            return p
    raise SystemExit(f"Nenhuma aba com '{trecho}'. Abas: {[p.url[:80] for p in _paginas(nav)]}")


def main(argv: list[str]) -> None:
    if not argv:
        print(__doc__)
        return
    if not disponivel():
        raise SystemExit("Navegador da Fábrica fechado: abra o NAVEGADOR_FABRICA.bat.")
    pw, nav = _conectar()
    try:
        cmd = argv[0]
        if cmd == "abas":
            for p in _paginas(nav):
                print(p.url[:150], "|", (p.title() or "")[:60])
        elif cmd == "abrir":
            ctx = nav.contexts[0]
            p = ctx.new_page()
            p.goto(argv[1], wait_until="domcontentloaded")
            print(p.url)
        elif cmd == "foto":
            p = _pagina(nav, argv[1])
            p.bring_to_front()
            p.screenshot(path=argv[2])
            print(argv[2])
        elif cmd == "js":
            p = _pagina(nav, argv[1])
            print(json.dumps(p.evaluate(argv[2]), ensure_ascii=False, default=str)[:20000])
        elif cmd == "clicar":
            p = _pagina(nav, argv[1])
            p.bring_to_front()
            p.get_by_text(argv[2], exact=False).first.click(timeout=15000)
            print("ok")
        elif cmd == "ir":
            p = _pagina(nav, argv[1])
            p.goto(argv[2], wait_until="domcontentloaded")
            print(p.url)
        else:
            print(__doc__)
    finally:
        pw.stop()  # desconecta sem fechar o Chrome


if __name__ == "__main__":
    main(sys.argv[1:])
