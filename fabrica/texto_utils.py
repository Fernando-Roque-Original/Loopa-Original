"""Utilitários de texto e sanitização de fontes para a Fábrica de Afiliados.
Garante que nenhum emoji ou símbolo cause o erro de caractere quebrado (tofu □)
em legendas, ganchos ou capas geradas pelo FFmpeg, PIL ou libass.
"""

import re

PADRAO_EMOJIS = re.compile(
    r"[\U00010000-\U0010ffff]|"  # Faixas suplementares de emojis (smileys, comidas, objetos)
    r"[\u2600-\u27bf]|"          # Símbolos diversos e dingbats (✨, ⚡, ☕, ✂, ⛔, etc.)
    r"[\u2300-\u23ff]|"          # Símbolos técnicos e controles diversos
    r"[\u2b50-\u2b55]|"          # Estrelas e formas geométricas
    r"[\ufe00-\ufe0f]|"          # Variation selectors
    r"[\u200d]",                 # Zero-width joiner
    flags=re.UNICODE,
)


def limpar_emojis(texto: str) -> str:
    """Remove emojis e caracteres especiais incompatíveis com fontes TTF padrão como Arial.
    Evita o erro visual do 'quadradinho' (tofu □) no vídeo final."""
    if not texto:
        return ""
    limpo = PADRAO_EMOJIS.sub("", texto)
    return re.sub(r" +", " ", limpo).strip()
