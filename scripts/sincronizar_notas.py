#!/usr/bin/env python3
"""Copia a documentação para um cofre existente sem apagar notas do usuário."""
import argparse
import hashlib
import json
from pathlib import Path
import sys


def sha(conteudo):
    return hashlib.sha256(conteudo).hexdigest()


def sincronizar(destino, verificar=False):
    origem = Path(__file__).resolve().parent.parent
    if not destino.is_dir():
        raise ValueError("O destino deve ser um cofre já existente.")
    destino = destino.resolve()
    pasta = destino / "Loopa"
    if pasta.is_symlink() or pasta.resolve() == origem or origem in pasta.resolve().parents:
        raise ValueError("Use um destino externo ao repositório, sem link na pasta Loopa.")
    manifesto = pasta / "sincronizacao.json"
    antigo = json.loads(manifesto.read_text()) if manifesto.exists() else {}
    arquivos = [origem / n for n in ("README.md", "STACK.md", "WORKFLOW.md", "ARQUITETURA.md", "PROMPT_CONTINUACAO.md", "LICENSE")]
    arquivos += sorted((origem / "docs").glob("*.md"))
    copias = {"Loopa/" + p.relative_to(origem).as_posix(): p.read_bytes() for p in arquivos}
    indice = "# Loopa — documentação sincronizada\n\nFonte: repositório FabricaAfiliados.\n\n"
    indice += "Código e documentação reutilizáveis sob a licença MIT; preserve os avisos.\n\n"
    indice += "\n".join("- [[" + nome.removesuffix(".md") + "]]" for nome in copias if nome.endswith(".md")) + "\n"
    copias["Loopa.md"] = indice.encode()
    novos = {nome: sha(conteudo) for nome, conteudo in copias.items()}
    pendentes = []
    # Confere todos os conflitos antes de escrever a primeira cópia.
    for nome, conteudo in copias.items():
        alvo = destino / nome
        if alvo.is_symlink() or not alvo.resolve().is_relative_to(destino):
            raise ValueError(f"Destino com link externo: {nome}")
        if alvo.exists():
            atual = sha(alvo.read_bytes())
            if atual == novos[nome]:
                continue
            if antigo.get(nome) != atual:
                raise ValueError(f"Nota local divergente: {alvo}. Preserve/reconcilie a edição antes de sincronizar.")
        pendentes.append((alvo, conteudo))
    if verificar:
        if pendentes or antigo != novos:
            print(f"Notas desatualizadas: {len(pendentes)} arquivo(s); manifesto {'igual' if antigo == novos else 'divergente'}.")
            return 1
        print(f"Sincronização conferida: {len(copias)} arquivos idênticos por SHA-256.")
        return 0
    for alvo, conteudo in pendentes:
        alvo.parent.mkdir(parents=True, exist_ok=True)
        temporario = alvo.with_name(alvo.name + ".sync-tmp")
        with temporario.open("xb") as f:
            f.write(conteudo)
        temporario.replace(alvo)
    pasta.mkdir(parents=True, exist_ok=True)
    temporario = manifesto.with_name("sincronizacao.json.sync-tmp")
    with temporario.open("x") as f:
        json.dump(novos, f, ensure_ascii=False, indent=2)
        f.write("\n")
    temporario.replace(manifesto)
    print(f"Sincronizados {len(pendentes)} de {len(copias)} arquivos em {destino}. Nenhuma nota foi apagada.")
    return 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destino", required=True, type=Path)
    parser.add_argument("--verificar", action="store_true", help="Só verifica hashes, sem escrever.")
    args = parser.parse_args()
    try:
        sys.exit(sincronizar(args.destino, args.verificar))
    except (ValueError, OSError) as erro:
        parser.exit(2, f"Sincronização interrompida: {erro}\n")
