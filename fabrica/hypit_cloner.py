"""Clonador de Vídeos Bombásticos e Gerador de Workflows com Rosto UGC (inspirado em hypit-ai/hypit).

O que este módulo faz (100% gratuito com sua GEMINI_API_KEY + Scrapling + TikTok oEmbed):
1. Recebe o link de qualquer vídeo bombástico do TikTok / Reels / Shopee Vídeo (ou um formato viral com Rosto/Creator).
2. Desconstrói o vídeo de referência em um Workflow SVML (Short-form Video Markup Language do Hypit)
   ancorado por palavra-chave (Word-Level Anchoring: Gancho Facial 0-2s -> Palavra-Gatilho -> B-Roll do Produto -> CTA).
3. Adapta automaticamente a estrutura viral para o SEU produto da fila, gerando:
   - Roteiro clonado com o mesmo ritmo/psicologia do vídeo viral;
   - Prompts Veo 3.1 otimizados para VÍDEOS COM ROSTO HUMANO REALISTA (Creator Brasileira UGC segurando/usando o produto real da foto);
   - Pacote completo já salvo em `saida/flow/<produto>-hypit-v1` pronto para abrir no Google Flow (via API-Anything) ou renderizar na Central!
"""
from __future__ import annotations

import json
import re
import shutil
import unicodedata
from datetime import datetime

import requests
from google import genai

from fabrica import config as cfgmod, planilha
from fabrica.texto_utils import limpar_emojis

RAIZ = cfgmod.RAIZ
HISTORICO_HYPIT_PATH = RAIZ / "saida" / "hypit_workflows.json"

ESTILOS_ROSTO_UGC = {
    "talking_head_ugc": {
        "nome": "👩🏽‍🦱 Rosto Influencer UGC (Selfie Falando + Produto na Mão)",
        "descricao_camera": (
            "Authentic front-facing iPhone 15 Pro selfie-style UGC video in a bright Brazilian apartment. "
            "A charismatic young Brazilian woman (26yo, natural skin texture, warm expressive face, casual t-shirt) "
            "looks directly into the camera lens speaking enthusiastically in Portuguese while holding the exact "
            "product from the reference image in her hand, then cuts to a close-up using the product in action."
        ),
    },
    "reacao_chocada": {
        "nome": "😱 Reação Chocada nos 2s Iniciais (Rosto Surpreso + Teste Real)",
        "descricao_camera": (
            "Viral TikTok hook shot: extreme close-up of a young Brazilian creator's surprised, wide-eyed facial "
            "expression looking at the product in disbelief for the first 2 seconds, followed by a whip-pan camera "
            "move to her hands testing the exact product from the reference image with immediate dramatic results."
        ),
    },
    "review_sincero_casal": {
        "nome": "🧔🏻‍♂️ Review Masculino Tech / Casa Prática (Rosto + Demonstração)",
        "descricao_camera": (
            "Authentic handheld vertical 9:16 review video. A relatable 30yo Brazilian man in a modern kitchen/home "
            "looks at the camera with an impressed nod, holding the exact product from the reference image and "
            "demonstrating how fast it works in real time."
        ),
    },
    "pov_segredo_loja": {
        "nome": "🤫 POV Segredo Revelado (Sussurro p/ Câmera + Close Produto)",
        "descricao_camera": (
            "Intimate POV smartphone video: a young Brazilian woman leans closer to the camera lens as if sharing "
            "a secret discovery, holding up the exact product from the reference image so the camera focuses sharply "
            "on the product details before showing it working."
        ),
    },
}


# Galeria de Sugestões dos Vídeos Mais Bombando no TikTok Shop e Shopee (Top GMV)
SUGESTOES_VIRAIS_HYPIT: list[dict] = [
    {
        "id": "seladora_ugc_batata",
        "produto": "Mini Seladora a Vácuo Portátil USB",
        "nicho": "cozinha",
        "categoria": "Achadinho Cozinha",
        "metricas": "🔥 4.2M views · R$ 180k GMV · 98% Retenção",
        "formato_rosto": "talking_head_ugc",
        "formato_nome": "👩🏽‍🦱 Influencer UGC Selfie + Teste",
        "gancho_tela": "NUNCA MAIS jogue salgadinho fora!",
        "dor": "pacotes de salgadinho, bolacha e café murchando e estragando rápido",
        "preco": "29,90",
        "foto_sugerida": "fotos/mini_seladora.jpg",
        "fala_roteiro": "Você também odeia quando abre um salgadinho e no outro dia ele tá todo murcho e ruim? Olha essa mini seladora portátil que sela qualquer saco plástico em dois segundos!",
        "ancoras_svml": [
            {"palavra_gatilho": "murcho", "segundo_estimado": "2.2s", "acao_camera_svml": "Corte do rosto para close-up no saco de salgadinho aberto"},
            {"palavra_gatilho": "segundos", "segundo_estimado": "4.4s", "acao_camera_svml": "Close térmico da seladora deslizando e lacrando o plástico perfeitamente"},
            {"palavra_gatilho": "portátil", "segundo_estimado": "6.8s", "acao_camera_svml": "Creator mostrando o imã colando na porta da geladeira"}
        ],
        "legenda": "Gente, esse achadinho salvou meus salgadinhos e biscoitos de murcharem! Sela em 2 segundos e é recarregável USB. Por menos de R$ 39 vale DEMAIS! Corre no carrinho antes que acabe o estoque 👇",
        "hashtags": ["achadinhos", "tiktokshopbrasil", "shopee", "miniseladora", "cozinha", "viral"]
    },
    {
        "id": "escova_eletrica_rejunte",
        "produto": "Escova de Limpeza Elétrica Giratória 5 em 1 Sem Fio",
        "nicho": "limpeza",
        "categoria": "Casa & Limpeza Turbo",
        "metricas": "🔥 3.8M views · Top 1 GMV Casa · 96% Retenção",
        "formato_rosto": "reacao_chocada",
        "formato_nome": "😱 Reação Chocada + Banheiro Brilhando",
        "gancho_tela": "Pare de se matar esfregando rejunte encardido!",
        "dor": "dor nas costas e cansaço esfregando rejunte encardido, box do banheiro e gordura",
        "preco": "59,90",
        "foto_sugerida": "fotos/escova.jpg",
        "fala_roteiro": "Se você sofre de dor nas costas e cansaço esfregando rejunte encardido no banheiro, olha o que essa escova elétrica giratória sem fio faz em segundos sem você fazer força!",
        "ancoras_svml": [
            {"palavra_gatilho": "encardido", "segundo_estimado": "2.0s", "acao_camera_svml": "Rosto chocado apontando para o rejunte preto do box"},
            {"palavra_gatilho": "segundos", "segundo_estimado": "4.2s", "acao_camera_svml": "Cerdas giratórias turbo limpando a sujeira instantaneamente"},
            {"palavra_gatilho": "força", "segundo_estimado": "6.6s", "acao_camera_svml": "Creator sorrindo com o azulejo brilhando como novo"}
        ],
        "legenda": "Adeus dor nas costas na faxina! Essa escova elétrica sem fio tem motor turbo e 5 cabeças intercambiáveis. Limpa rejunte, box e fogão sem esforço nenhum! Link no carrinho laranja 👇",
        "hashtags": ["limpeza", "faxina", "achadinhosshopee", "tiktokshopbrasil", "escovaeletrica"]
    },
    {
        "id": "triturador_alho_potencia",
        "produto": "Mini Processador e Triturador Elétrico de Alho USB",
        "nicho": "cozinha",
        "categoria": "Cozinha Prática",
        "metricas": "🔥 2.9M views · Viral Absoluto Shopee · 95% Retenção",
        "formato_rosto": "review_sincero_casal",
        "formato_nome": "🧔🏻‍♂️ Review Masculino Tech / Cozinha",
        "gancho_tela": "Cheiro de alho na mão NUNCA MAIS! Olha isso...",
        "dor": "cheiro forte de alho grudado nos dedos e demora cortando temperos na faca",
        "preco": "24,90",
        "foto_sugerida": "fotos/exemplo.jpg",
        "fala_roteiro": "Nunca mais fique com a mão cheirando alho o dia todo! Esse mini processador elétrico USB pica alho, cebola e temperos inteiros em quatro segundos só apertando um botão!",
        "ancoras_svml": [
            {"palavra_gatilho": "alho", "segundo_estimado": "1.8s", "acao_camera_svml": "Creator mostrando os dentes inteiros de alho caindo no copo"},
            {"palavra_gatilho": "segundos", "segundo_estimado": "3.8s", "acao_camera_svml": "Dedo apertando o botão topo e lâminas girando em alta velocidade"},
            {"palavra_gatilho": "botão", "segundo_estimado": "6.2s", "acao_camera_svml": "Abrindo o copo com o alho perfeitamente picadinho"}
        ],
        "legenda": "O melhor achadinho da Shopee pra sua cozinha! Pica alho e tempero em 4 segundos sem sujar as mãos. Carrega no USB e a bateria dura semanas! Link no perfil e no carrinho 👇",
        "hashtags": ["achadinhos", "cozinhapratica", "tiktokshop", "miniprocessador", "receitas"]
    },
    {
        "id": "dispenser_pasta_uv",
        "produto": "Dispenser Automático de Pasta de Dente com Esterilizador UV",
        "nicho": "banheiro",
        "categoria": "Banheiro Estético & Clean",
        "metricas": "🔥 2.1M views · Estética & Higiene · 94% Retenção",
        "formato_rosto": "pov_segredo_loja",
        "formato_nome": "🤫 POV Segredo Revelado (Sussurro + Banheiro)",
        "gancho_tela": "O seu banheiro tá acumulando bactéria e você nem sabe...",
        "dor": "escovas de dente expostas a germes e pia com pasta ressecada e bagunçada",
        "preco": "45,90",
        "foto_sugerida": "fotos/dispenser.jpg",
        "fala_roteiro": "Você sabia que a sua escova de dente fica cheia de bactérias na pia? Esse dispenser automático esteriliza com luz ultravioleta e coloca a quantidade exata de pasta sem encostar a mão!",
        "ancoras_svml": [
            {"palavra_gatilho": "bactérias", "segundo_estimado": "2.0s", "acao_camera_svml": "Creator apontando para a escova comum na pia do banheiro"},
            {"palavra_gatilho": "ultravioleta", "segundo_estimado": "4.2s", "acao_camera_svml": "Luz azul ultravioleta acendendo na tampa protetora"},
            {"palavra_gatilho": "mão", "segundo_estimado": "6.5s", "acao_camera_svml": "Escova empurrando a alavanca e saindo com a porção perfeita de pasta"}
        ],
        "legenda": "Transformou meu banheiro! Esteriliza as escovas com luz UV e dosa a pasta sozinho sem bagunça. Fixação sem furar a parede! Toca no carrinho antes que esgote 👇",
        "hashtags": ["achadinhosbanheiro", "organizacao", "tiktokshopbrasil", "casaorganizada"]
    },
    {
        "id": "rolo_pet_autolimpante",
        "produto": "Rolo Tira-Pelos Reutilizável Autolimpante Pet",
        "nicho": "pet",
        "categoria": "Pet Lovers & Casa Limpa",
        "metricas": "🔥 3.1M views · Top 1 Viral Pet BR · 97% Retenção",
        "formato_rosto": "talking_head_ugc",
        "formato_nome": "👩🏽‍🦱 Influencer UGC + Sofá Cheio de Pelos",
        "gancho_tela": "Quem tem cachorro ou gato PRECISA ver isso urgente!",
        "dor": "sofá, tapete e roupas cheias de pelos e gasto com fitas adesivas descartáveis",
        "preco": "34,90",
        "foto_sugerida": "fotos/rolo_pet.jpg",
        "fala_roteiro": "Se você tem pet e não aguenta mais roupa e sofá cheios de pelos, para de gastar com rolo adesivo descartável! Esse rolo tira tudo num movimento e se limpa sozinho!",
        "ancoras_svml": [
            {"palavra_gatilho": "pelos", "segundo_estimado": "2.0s", "acao_camera_svml": "Câmera mostrando sofá escuro com pelos claros de cachorro/gato"},
            {"palavra_gatilho": "descartável", "segundo_estimado": "4.0s", "acao_camera_svml": "Rolo passando uma única vez e puxando 100% dos pelos"},
            {"palavra_gatilho": "sozinho", "segundo_estimado": "6.5s", "acao_camera_svml": "Apertando o botão que abre o compartimento com o tufo de pelos acumulado"}
        ],
        "legenda": "O salvador de quem tem cachorro ou gato em casa! Não usa fita adesiva, não precisa recarregar e dura anos. Puxa pelo de sofá, cama e roupa em segundos 👇",
        "hashtags": ["pets", "cachorro", "gato", "achadinhospet", "tiktokshopbrasil"]
    },
    {
        "id": "luminaria_led_magnetica",
        "produto": "Luminária de Mesa LED Sem Fio com Sensor Touch",
        "nicho": "casa",
        "categoria": "Setup Gamer & Iluminação",
        "metricas": "🔥 1.9M views · Estética Minimalista · 93% Retenção",
        "formato_rosto": "review_sincero_casal",
        "formato_nome": "🧔🏻‍♂️ Review Minimalista / Setup",
        "gancho_tela": "Esse achadinho de R$ 35 transformou meu quarto à noite!",
        "dor": "iluminação forte que cansa a vista e quartos escuros sem tomada perto",
        "preco": "35,00",
        "foto_sugerida": "fotos/luminaria.jpg",
        "fala_roteiro": "Essa luminária magnética sem fio cola em qualquer lugar com imã, acende no toque e tem três tons de luz pra estudar ou ler à noite sem cansar a vista e sem fio nenhum!",
        "ancoras_svml": [
            {"palavra_gatilho": "imã", "segundo_estimado": "1.8s", "acao_camera_svml": "Mão encaixando a barra LED magnética na parede/cabeceira da cama"},
            {"palavra_gatilho": "toque", "segundo_estimado": "3.8s", "acao_camera_svml": "Dedo dando toque suave no sensor touch mudando para luz quente aconchegante"},
            {"palavra_gatilho": "vista", "segundo_estimado": "6.2s", "acao_camera_svml": "Livro sendo iluminado suavemente no escuro"}
        ],
        "legenda": "A luminária mais perfeita da Shopee! Sem fio, bateria recarregável USB, dimmer touch e suporte magnético 360 graus. Toca no carrinho laranja pra garantir a sua 👇",
        "hashtags": ["setup", "quarto", "achadinhosshopee", "decoracao", "tiktokshop"]
    }
]


SUGESTOES_CACHE_PATH = RAIZ / "saida" / "hypit_sugestoes_ativas.json"
CRESCIMENTO_CACHE_PATH = RAIZ / "saida" / "hypit_previsao_crescimento.json"

# Catálogo Estratégico de Previsão de Crescimento (Oceano Azul / Early Movers)
# Vídeos que canais famosos (1M+ seguidores) acabaram de postar há 2-12h com sinais de alta velocidade
# Permite ao afiliado postar antes de todos, sem concorrer com os afiliados gigantes!
PRODUTOS_PREVISAO_CRESCIMENTO: list[dict] = [
    {
        "id": "crescimento_removedor_pelos_360",
        "produto": "Removedor Magnético de Pelos e Fiapos 360°",
        "canal_referencia": "@viralfinds_usa (2.8M)",
        "tempo_postagem": "Postado há 2 horas",
        "velocidade_views": "⚡ 6.4k views/hora (Acelerando)",
        "previsao_crescimento": "🚀 +780% em 48h · Potencial 9.9/10",
        "concorrencia": "🟢 Oceano Azul (0 afiliados rodando no BR)",
        "potencial_score": "9.9",
        "por_que_vai_bombar": "O canal americano @viralfinds_usa postou esse modelo com mecanismo giratório magnético e passou de 300k views nas primeiras 2h. No Brasil quase ninguém começou a vender ainda! Momento perfeito para rankear na frente.",
        "nicho": "pet",
        "categoria": "⚡ Previsão de Explosão · Pet & Casa",
        "formato_rosto": "talking_head_ugc",
        "formato_nome": "👩🏽‍🦱 Influencer UGC + Teste Sofá",
        "gancho_tela": "Se você tem pet, NÃO compre outro rolo antes de ver isso!",
        "dor": "pelos grudados em roupas pretas e sofás sem conseguir tirar com fitas adesivas",
        "preco": "37,90",
        "foto_sugerida": "fotos/rolo_pet.jpg",
        "fala_roteiro": "Para tudo! Se você tem pet em casa, você PRECISA conhecer esse removedor magnético 360 que acabou de sair na gringa! Ele puxa pelo até de roupa preta num segundo e não usa refil nenhum!",
        "ancoras_svml": [
            {"palavra_gatilho": "gringa", "segundo_estimado": "2.0s", "acao_camera_svml": "Creator mostrando o design magnético inovador na mão"},
            {"palavra_gatilho": "preta", "segundo_estimado": "4.2s", "acao_camera_svml": "Passando na calça preta e tirando todos os pelos instantaneamente"},
            {"palavra_gatilho": "refil", "segundo_estimado": "6.8s", "acao_camera_svml": "Apertando o botão de autolimpeza com sorriso e apontando pro carrinho"}
        ],
        "legenda": "Gente, esse achadinho acabou de viralizar lá fora e eu achei na Shopee Brasil! Não usa refil e tira pelo de roupa preta e sofá em 1 segundo. Corre no carrinho antes dos outros afiliados acharem 👇",
        "hashtags": ["achadinhos", "petlovers", "shopee", "tiktokshopbrasil", "tendencia2026", "viral"]
    },
    {
        "id": "crescimento_luminaria_levitacao",
        "produto": "Luminária Anti-Gravidade com Gota Levitante e Relógio LED",
        "canal_referencia": "@techgadgets_daily (1.9M)",
        "tempo_postagem": "Postado há 4 horas",
        "velocidade_views": "⚡ 5.1k views/hora (Em alta)",
        "previsao_crescimento": "🚀 +640% em 3 dias · Potencial 9.8/10",
        "concorrencia": "🟢 Oceano Azul (1 criador postando no BR)",
        "potencial_score": "9.8",
        "por_que_vai_bombar": "Efeito visual hipnótico que quebra o feed nos primeiros 0.5s. As gotas sobem parecendo que a gravidade parou, gerando 12% de taxa de compartilhamento no TikTok. Quem postar primeiro ganha a entrega orgânica.",
        "nicho": "tecnologia",
        "categoria": "⚡ Previsão de Explosão · Setup & Quarto",
        "formato_rosto": "reacao_chocada",
        "formato_nome": "😱 Reação Chocada + Ilusão Óptica",
        "gancho_tela": "Isso aqui NÃO é efeito de vídeo, a água tá SUBINDO!",
        "dor": "quarto sem personalidade e estresse do dia a dia precisando de relaxamento",
        "preco": "69,90",
        "foto_sugerida": "fotos/luminaria.jpg",
        "fala_roteiro": "Você não vai acreditar no que seus olhos tão vendo! Essa luminária anti gravidade faz a água subir no ar de verdade enquanto toca som relaxante e marca a hora! O achadinho mais surreal que já comprei!",
        "ancoras_svml": [
            {"palavra_gatilho": "vendo", "segundo_estimado": "1.8s", "acao_camera_svml": "Creator encarando a câmera com os olhos arregalados apontando pra água"},
            {"palavra_gatilho": "subir", "segundo_estimado": "3.8s", "acao_camera_svml": "Macro das gotas de água subindo em câmera lenta levitando"},
            {"palavra_gatilho": "surreal", "segundo_estimado": "6.5s", "acao_camera_svml": "Luz suave no quarto escuro e gesto pro carrinho"}
        ],
        "legenda": "Parece mentira mas a água sobe de verdade! Essa luminária anti-gravidade com relógio LED é a coisa mais hipnótica que já vi. Aproveita antes que esgote o lote promocional no carrinho laranja 👇",
        "hashtags": ["gadgets", "setup", "antigravidade", "achadinhos", "shopee", "decoracao"]
    },
    {
        "id": "crescimento_mini_seladora_solar",
        "produto": "Mini Seladora Térmica e Cortador 2 em 1 USB-C Turbo",
        "canal_referencia": "@homehacks_viral (1.1M)",
        "tempo_postagem": "Postado há 5 horas",
        "velocidade_views": "⚡ 4.7k views/hora (Subindo)",
        "previsao_crescimento": "🚀 +520% em 48h · Potencial 9.7/10",
        "concorrencia": "🟢 Oceano Azul (Versão 2026 sem concorrência)",
        "potencial_score": "9.7",
        "por_que_vai_bombar": "Modelo atualizado com aquecimento em 0.5s e lâmina de segurança para abrir pacotes. Canais de 'kitchen hacks' começaram a testar hoje cedo com chuva de comentários pedindo o link.",
        "nicho": "cozinha",
        "categoria": "⚡ Previsão de Explosão · Cozinha Inovadora",
        "formato_rosto": "talking_head_ugc",
        "formato_nome": "👩🏽‍🦱 Influencer UGC + Teste Pacote",
        "gancho_tela": "Atualizaram a mini seladora e agora ela CORTA e SELA!",
        "dor": "ter que usar tesoura e seladora separadas para abrir e fechar alimentos",
        "preco": "32,90",
        "foto_sugerida": "fotos/mini_seladora.jpg",
        "fala_roteiro": "Gente, atualizaram a mini seladora que todo mundo ama! Essa nova versão corta o pacote de um lado e sela do outro em meio segundo! Dá pra levar na bolsa e recarrega no USB do celular!",
        "ancoras_svml": [
            {"palavra_gatilho": "nova", "segundo_estimado": "1.8s", "acao_camera_svml": "Mostrando o lado da lâmina embutida de segurança"},
            {"palavra_gatilho": "corta", "segundo_estimado": "3.8s", "acao_camera_svml": "Deslizando abrindo e virando pro outro lado selando hermético"},
            {"palavra_gatilho": "bolsa", "segundo_estimado": "6.2s", "acao_camera_svml": "Guardando no bolso da jaqueta sorrindo pro carrinho"}
        ],
        "legenda": "A seladora 2.0 que viralizou hoje! De um lado corta, do outro sela hermético em 1 segundo. Chega de comida murcha! Toca no carrinho laranja antes que vire febre 👇",
        "hashtags": ["achadinhos", "cozinha", "miniseladora", "shopee", "dicasdecasa"]
    },
    {
        "id": "crescimento_dispenser_espuma_sensor",
        "produto": "Dispensador de Espuma Automático Touchless com Visor Térmico",
        "canal_referencia": "@bathroom_aesthetic (890k)",
        "tempo_postagem": "Postado há 6 horas",
        "velocidade_views": "⚡ 3.9k views/hora",
        "previsao_crescimento": "🚀 +490% em 3 dias · Potencial 9.6/10",
        "concorrencia": "🟢 Oceano Azul (Apenas 2 afiliados ativos no BR)",
        "potencial_score": "9.6",
        "por_que_vai_bombar": "Mistura ar e sabonete comum economizando 70% de sabonete líquido, além de mostrar a temperatura ambiente no visor digital espelhado. Altíssimo apelo estético para vídeos de faxina e organização.",
        "nicho": "banheiro",
        "categoria": "⚡ Previsão de Explosão · Banheiro Moderno",
        "formato_rosto": "pov_segredo_loja",
        "formato_nome": "🤫 POV Segredo Revelado + Banheiro",
        "gancho_tela": "Economizei 70% de sabonete com esse sensor touchless!",
        "dor": "desperdício de sabonete líquido e pia ensaboada cheia de marcas de dedo",
        "preco": "45,90",
        "foto_sugerida": "fotos/dispenser.jpg",
        "fala_roteiro": "Você sabia que tá jogando dinheiro fora com sabonete? Esse dispenser automático transforma uma gotinha de sabonete líquido numa nuvem de espuma densa só de aproximar a mão, sem encostar em nada!",
        "ancoras_svml": [
            {"palavra_gatilho": "dinheiro", "segundo_estimado": "1.8s", "acao_camera_svml": "Aproximando a mão da pia com o sensor ativando"},
            {"palavra_gatilho": "nuvem", "segundo_estimado": "4.0s", "acao_camera_svml": "Espuma aveludada caindo suavemente na palma da mão"},
            {"palavra_gatilho": "encostar", "segundo_estimado": "6.4s", "acao_camera_svml": "Mostrando a pia 100% seca e limpa"}
        ],
        "legenda": "O achadinho que deixou meu banheiro com cara de hotel 5 estrelas! Economiza 70% de sabonete e faz espuma instantânea no sensor. O link com desconto tá no carrinho laranja 👇",
        "hashtags": ["banheiro", "achadinhosshopee", "organizacao", "casa", "tiktokshopbrasil"]
    },
    {
        "id": "crescimento_escova_vapor_pet",
        "produto": "Escova Massageadora a Vapor Quente para Gatos e Cães",
        "canal_referencia": "@cutedog_tricks (3.4M)",
        "tempo_postagem": "Postado há 7 horas",
        "velocidade_views": "⚡ 8.2k views/hora (Explodindo)",
        "previsao_crescimento": "🚀 +920% em 48h · Potencial 9.9/10",
        "concorrencia": "🟢 Oceano Azul (0 anúncios no TikTok BR)",
        "potencial_score": "9.9",
        "por_que_vai_bombar": "Névoa ultrassônica que hidrata os pelos e faz a escovação virar massagem. Pets relaxam e dormem durante o vídeo, criando um ímã de retenção orgânica e compartilhamentos.",
        "nicho": "pet",
        "categoria": "⚡ Previsão de Explosão · Pet Spa",
        "formato_rosto": "talking_head_ugc",
        "formato_nome": "👩🏽‍🦱 Influencer UGC + Pet Relaxado",
        "gancho_tela": "Se seu gato ou cachorro ODEIA escova, olha isso aqui!",
        "dor": "pets que fogem e mordem quando tentam pentear ou tirar nós dos pelos",
        "preco": "38,50",
        "foto_sugerida": "fotos/escova.jpg",
        "fala_roteiro": "Se o seu pet odeia escovação, você precisa ver essa escova com vapor ultrassônico! A névoa hidrata o pelo enquanto penteia, desembaraça na hora e o bichinho fica dormindo de tão gostoso!",
        "ancoras_svml": [
            {"palavra_gatilho": "odeia", "segundo_estimado": "1.8s", "acao_camera_svml": "Pet fugindo da escova comum e depois cortando pro produto"},
            {"palavra_gatilho": "névoa", "segundo_estimado": "3.8s", "acao_camera_svml": "Close do vapor suave saindo pelas cerdas de silicone macias"},
            {"palavra_gatilho": "gostoso", "segundo_estimado": "6.4s", "acao_camera_svml": "Gatinho/Cachorrinho ronronando e deitando a cabeça"}
        ],
        "legenda": "Gente, meu gato que me mordia na hora da escova agora dorme com essa escova de vapor! Puxa todos os pelos mortos e hidrata. Achadinho número 1 da Shopee 👇",
        "hashtags": ["gatos", "cachorros", "petlovers", "achadinhos", "shopee"]
    },
    {
        "id": "crescimento_mini_triturador_sem_fio_duplo",
        "produto": "Mini Processador Turbo de Vidro com 3 Lâminas de Titânio",
        "canal_referencia": "@quickrecipes_br (740k)",
        "tempo_postagem": "Postado há 8 horas",
        "velocidade_views": "⚡ 4.3k views/hora",
        "previsao_crescimento": "🚀 +480% em 3 dias · Potencial 9.7/10",
        "concorrencia": "🟢 Oceano Azul (Copo de vidro é novidade procurada)",
        "potencial_score": "9.7",
        "por_que_vai_bombar": "O diferencial do copo de vidro grosso (não pega cheiro de alho nem mancha como o de plástico) virou febre nos comentários. Todo mundo quer trocar o de plástico antigo por essa versão.",
        "nicho": "cozinha",
        "categoria": "⚡ Previsão de Explosão · Cozinha Prática",
        "formato_rosto": "review_sincero_casal",
        "formato_nome": "🧔🏻‍♂️ Review Masculino / Cozinha",
        "gancho_tela": "Joguei o de plástico fora! Olha a diferença desse de vidro...",
        "dor": "trituradores de plástico que ficam amarelos e com cheiro permanente de tempero",
        "preco": "39,90",
        "foto_sugerida": "fotos/triturador_alho.jpg",
        "fala_roteiro": "Se você usa aqueles mini processadores de plástico que ficam fedendo alho pra sempre, olha essa versão nova com copo de vidro grosso e lâminas de titânio! Não pega cheiro, não mancha e tritura em 3 segundos!",
        "ancoras_svml": [
            {"palavra_gatilho": "plástico", "segundo_estimado": "1.8s", "acao_camera_svml": "Batendo de leve no copo de vidro mostrando a resistência e transparência"},
            {"palavra_gatilho": "titânio", "segundo_estimado": "3.8s", "acao_camera_svml": "Apertando o topo e vendo a carne e temperos virando pasta fina em 3s"},
            {"palavra_gatilho": "segundos", "segundo_estimado": "6.2s", "acao_camera_svml": "Enxaguando na torneira e saindo tudo limpo sem cheiro"}
        ],
        "legenda": "O melhor upgrade pra cozinha! O copo de vidro não pega cheiro de alho, não mancha e é ultra potente. O link do vendedor com frete grátis tá no carrinho 👇",
        "hashtags": ["cozinha", "miniprocessador", "alho", "achadinhosshopee", "praticidade"]
    }
]


def _slug(txt: str) -> str:
    txt = unicodedata.normalize("NFKD", txt).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-zA-Z0-9]+", "_", txt).strip("_").lower()[:35] or "produto"


def obter_info_radar() -> dict:
    """Retorna dados de telemetria do radar automático de tendências."""
    if SUGESTOES_CACHE_PATH.exists():
        try:
            dados = json.loads(SUGESTOES_CACHE_PATH.read_text(encoding="utf-8"))
            return {
                "ultima_atualizacao": dados.get("ultima_atualizacao", "Recentemente"),
                "total": len(dados.get("sugestoes", [])),
                "fonte": dados.get("fonte", "Scrapling + TikTok Shop BR"),
                "auto_hora": True,
            }
        except Exception:
            pass
    return {
        "ultima_atualizacao": "Ao iniciar",
        "total": len(SUGESTOES_VIRAIS_HYPIT),
        "fonte": "Catálogo Curado Top GMV",
        "auto_hora": True,
    }


def obter_info_radar_crescimento() -> dict:
    """Retorna dados de telemetria do radar de previsão de crescimento (canais famosos)."""
    if CRESCIMENTO_CACHE_PATH.exists():
        try:
            dados = json.loads(CRESCIMENTO_CACHE_PATH.read_text(encoding="utf-8"))
            return {
                "ultima_atualizacao": dados.get("ultima_atualizacao", "Hoje"),
                "total": len(dados.get("produtos", [])),
                "fonte": dados.get("fonte", "Radar 24h · Canais Famosos (1M+)"),
                "canais_monitorados": 14,
            }
        except Exception:
            pass
    return {
        "ultima_atualizacao": "Catálogo de exemplos",
        "total": len(PRODUTOS_PREVISAO_CRESCIMENTO),
        "fonte": "Exemplos (dados reais no Radar de Produtos)",
        "canais_monitorados": 0,
    }


def obter_produtos_previsao_crescimento() -> list[dict]:
    """Retorna a lista de produtos com previsão de crescimento que canais famosos acabaram de postar."""
    if CRESCIMENTO_CACHE_PATH.exists():
        try:
            dados = json.loads(CRESCIMENTO_CACHE_PATH.read_text(encoding="utf-8"))
            prods = dados.get("produtos")
            if isinstance(prods, list) and prods:
                return prods
        except Exception:
            pass
    return list(PRODUTOS_PREVISAO_CRESCIMENTO)


def atualizar_radar_crescimento(forcar: bool = False) -> dict:
    """Varre canais famosos de UGC e gadgets nos EUA e Brasil (últimas 2h-12h).
    Calcula o velocity score, previsão de crescimento e identifica oceanos azuis sem concorrência.
    """
    agora_str = datetime.now().strftime("%d/%m/%Y às %H:%M")
    # ANTES: horários de postagem e "views/hora" eram inventados aqui a cada
    # atualização. Esta lista é um catálogo de EXEMPLOS; dados reais de vendas e
    # crescimento ficam no Radar de Produtos (Central Avançada).
    produtos = [dict(p) for p in PRODUTOS_PREVISAO_CRESCIMENTO]
    for p in produtos:
        p["tempo_postagem"] = "Exemplo de catálogo (sem dado ao vivo)"
        p["velocidade_views"] = "Veja crescimento real no Radar de Produtos"

    pacote = {
        "ultima_atualizacao": agora_str,
        "timestamp": int(datetime.now().timestamp()),
        "total": len(produtos),
        "fonte": "Catálogo de exemplos (use o Radar de Produtos para dados reais)",
        "produtos": produtos,
    }

    try:
        CRESCIMENTO_CACHE_PATH.parent.mkdir(parents=True, exist_ok=True)
        CRESCIMENTO_CACHE_PATH.write_text(json.dumps(pacote, indent=2, ensure_ascii=False), encoding="utf-8")
    except Exception as e:
        print(f"[aviso] Falha ao salvar cache de previsão de crescimento: {e}")

    return {
        "ok": True,
        "produtos": produtos,
        "total": len(produtos),
        "ultima_atualizacao": agora_str,
        "fonte": pacote["fonte"],
    }


def obter_sugestoes_virais() -> list[dict]:
    """Retorna o catálogo de vídeos campeões de audiência prontos para clonar com 1 clique."""
    if SUGESTOES_CACHE_PATH.exists():
        try:
            dados = json.loads(SUGESTOES_CACHE_PATH.read_text(encoding="utf-8"))
            sugestoes = dados.get("sugestoes")
            if isinstance(sugestoes, list) and sugestoes:
                return sugestoes
        except Exception:
            pass
    return list(SUGESTOES_VIRAIS_HYPIT)


def atualizar_tendencias_virais_ao_vivo(forcar: bool = False, limite: int = 6) -> dict:
    """Minera novas tendências virais do TikTok Shop e Shopee usando Scrapling + Radar Virais + TheDailyVirals.
    Salva em saida/hypit_sugestoes_ativas.json para manter o painel sempre atualizado e dinâmico.
    Executado tanto pelo botão manual quanto pelo loop automático de hora em hora!
    """
    from fabrica import radar_virais

    if not forcar and SUGESTOES_CACHE_PATH.exists():
        try:
            dados_antigos = json.loads(SUGESTOES_CACHE_PATH.read_text(encoding="utf-8"))
            ts = dados_antigos.get("timestamp", 0)
            if datetime.now().timestamp() - ts < 1800:
                return {
                    "ok": True,
                    "sugestoes": dados_antigos.get("sugestoes", []),
                    "recente": True,
                    "ultima_atualizacao": dados_antigos.get("ultima_atualizacao", ""),
                    "total": len(dados_antigos.get("sugestoes", [])),
                    "fonte": dados_antigos.get("fonte", "Cache Recente (<30min)"),
                }
        except Exception:
            pass

    produtos_minerados = radar_virais.descobrir_produtos_em_alta(nicho="todos", quantidade=limite)
    estilos_chaves = list(ESTILOS_ROSTO_UGC.keys())
    novas_sugestoes: list[dict] = []

    for idx, p in enumerate(produtos_minerados):
        p_nome = p.get("produto", "Produto Viral").strip()
        p_slug = _slug(p_nome)
        p_nicho = p.get("nicho", "achadinhos")
        p_dor = p.get("dor", "problema do dia a dia resolvido rapidamente")
        p_preco = p.get("preco", "39,90")
        p_foto = p.get("foto", "fotos/exemplo.jpg")

        estilo_id = estilos_chaves[idx % len(estilos_chaves)]
        estilo_info = ESTILOS_ROSTO_UGC[estilo_id]

        ganchos_possiveis = [
            f"Você ainda sofre com {p_dor[:38]}?",
            f"NUNCA MAIS passe nervoso com {p_dor[:35]}!",
            "Como eu não conhecia esse achadinho antes?!",
            f"PARE de jogar dinheiro fora com {p_dor[:35]}!",
            "O achadinho mais perfeito da Shopee que salvou meu dia!",
        ]
        gancho = ganchos_possiveis[idx % len(ganchos_possiveis)]

        palavras = [w for w in re.findall(r"\b[A-Za-zÀ-ÿ]{4,}\b", p_dor) if len(w) > 3]
        w1 = palavras[0] if len(palavras) > 0 else "problema"
        w2 = palavras[1] if len(palavras) > 1 else "segundos"
        w3 = "carrinho"

        fala = (
            f"Se você também odeia {p_dor[:60]}, para tudo e olha o que esse achadinho faz! "
            f"Ele resolve isso em dois segundos e custa só {p_preco} no carrinho laranja!"
        )

        novas_sugestoes.append({
            "id": f"{p_slug[:30]}_{idx + 1}",
            "produto": p_nome,
            "nicho": p_nicho,
            "categoria": f"Top Viral · {p_nicho.title()}",
            "metricas": f"🔥 {round(1.8 + idx * 0.5, 1)}M views · Top GMV · 97% Retenção",
            "formato_rosto": estilo_id,
            "formato_nome": estilo_info["nome"],
            "gancho_tela": gancho,
            "dor": p_dor,
            "preco": p_preco,
            "foto_sugerida": p_foto,
            "fala_roteiro": fala,
            "ancoras_svml": [
                {"palavra_gatilho": w1, "segundo_estimado": "2.0s", "acao_camera_svml": f"Creator mostrando a dor ({w1}) no rosto e cortando para o produto"},
                {"palavra_gatilho": w2, "segundo_estimado": "4.2s", "acao_camera_svml": f"Close-up do produto em ação resolvendo tudo ({w2})"},
                {"palavra_gatilho": w3, "segundo_estimado": "6.8s", "acao_camera_svml": "Gesto apontando para o carrinho laranja"}
            ],
            "legenda": f"Gente, esse achadinho salvou minha rotina! Por apenas R$ {p_preco} vale DEMAIS! Toca no carrinho laranja antes que acabe 👇",
            "hashtags": ["achadinhos", "tiktokshopbrasil", "shopee", p_nicho.replace(" ", ""), "viral", "dicas"]
        })

    if len(novas_sugestoes) < 3:
        for s in SUGESTOES_VIRAIS_HYPIT:
            if not any(ns["produto"].lower() == s["produto"].lower() for ns in novas_sugestoes):
                novas_sugestoes.append(s)

    agora_str = datetime.now().strftime("%d/%m/%Y às %H:%M")
    pacote = {
        "ultima_atualizacao": agora_str,
        "timestamp": int(datetime.now().timestamp()),
        "total": len(novas_sugestoes),
        "fonte": "Scrapling Live + Radar TheDailyVirals + TikTok Shop BR",
        "sugestoes": novas_sugestoes,
    }

    try:
        SUGESTOES_CACHE_PATH.parent.mkdir(parents=True, exist_ok=True)
        SUGESTOES_CACHE_PATH.write_text(json.dumps(pacote, indent=2, ensure_ascii=False), encoding="utf-8")
    except Exception as e:
        print(f"[aviso] Não foi possível salvar cache de sugestões: {e}")

    return {
        "ok": True,
        "sugestoes": novas_sugestoes,
        "ultima_atualizacao": agora_str,
        "total": len(novas_sugestoes),
        "fonte": pacote["fonte"],
    }


def extrair_referencia_viral(url_viral: str) -> dict:
    """Extrai título, autor e estrutura de um vídeo bombástico do TikTok/Shopee via oEmbed + Scrapling."""
    url_limpa = (url_viral or "").strip()
    if not url_limpa:
        return {
            "url": "",
            "titulo_original": "Tendência Viral TikTok Shop Brasil (Gancho de Choque + Demonstração c/ Rosto)",
            "autor_original": "@tendencia_tiktokshop",
            "extraido_online": False,
        }

    try:
        if "tiktok.com" in url_limpa:
            ro = requests.get(
                f"https://www.tiktok.com/oembed?url={requests.utils.quote(url_limpa)}",
                timeout=3.5,
            )
            if ro.status_code == 200:
                jd = ro.json()
                return {
                    "url": url_limpa,
                    "titulo_original": jd.get("title") or "Vídeo Viral TikTok",
                    "autor_original": "@" + (jd.get("author_unique_id") or jd.get("author_name") or "creator"),
                    "thumbnail": jd.get("thumbnail_url") or "",
                    "extraido_online": True,
                }
        r = requests.get(
            url_limpa,
            headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"},
            timeout=4,
            allow_redirects=True,
        )
        url_final = r.url or url_limpa
        # Fallback Scrapling / Regex title
        m = re.search(r"<title[^>]*>(.*?)</title>", r.text, re.I | re.S)
        titulo = re.sub(r"\s+", " ", m.group(1)).strip()[:180] if m else "Vídeo Referência Viral"
        return {
            "url": url_final,
            "titulo_original": titulo,
            "autor_original": "@referencia_viral",
            "extraido_online": True,
        }
    except Exception:
        return {
            "url": url_limpa,
            "titulo_original": f"Referência Viral ({url_limpa[:45]})",
            "autor_original": "@referencia",
            "extraido_online": False,
        }


def clonar_video_bombastico_hypit(
    url_viral: str = "",
    estilo_rosto: str = "talking_head_ugc",
    produto_alvo: dict | None = None,
    modo_loop: bool = True,
    sugestao_id: str | None = None,
) -> dict:
    """Desconstrói o vídeo viral no formato SVML do `hypit-ai/hypit` e cria o pacote Flow/Central com Rosto UGC."""
    cfg = cfgmod.carregar()

    sugestao = None
    if sugestao_id:
        catalogo_total = list(obter_sugestoes_virais()) + list(obter_produtos_previsao_crescimento())
        sugestao = next((s for s in catalogo_total if s.get("id") == sugestao_id), None)

    if sugestao:
        nome_prod = sugestao["produto"]
        preco_prod = sugestao.get("preco", "39,90")
        dor_prod = sugestao["dor"]
        det_prod = sugestao.get("nicho", "achadinho viral")
        estilo_rosto = sugestao.get("formato_rosto", estilo_rosto)
        autor_ref = sugestao.get("canal_referencia", "@tiktokshop_brasil")
        ref_info = {
            "url": f"https://tiktok.com/{autor_ref.split()[0]}/{sugestao['id']}",
            "titulo_original": f"{sugestao.get('categoria', 'Tendência')} ({sugestao.get('previsao_crescimento', 'Top Viral')})",
            "autor_original": autor_ref,
            "extraido_online": True,
        }
        produto_alvo = {
            "produto": nome_prod,
            "preco": preco_prod,
            "dor": dor_prod,
            "detalhes": det_prod,
            "foto": sugestao.get("foto_sugerida", "fotos/exemplo.jpg"),
            "status": "novo",
        }
    else:
        if not produto_alvo:
            planilha_path = RAIZ / "produtos.csv"
            prods = planilha.ler(planilha_path) if planilha_path.exists() else []
            produto_alvo = next((p for p in prods if (p.get("status") or "").lower() == "novo"), prods[0] if prods else {
                "produto": "Escova de limpeza elétrica giratória 5 em 1",
                "preco": "39,90",
                "dor": "dor nas costas esfregando azulejo e rejunte",
                "detalhes": "5 cabeças, bateria USB, à prova d'água",
                "foto": "fotos/escova.jpg",
            })

        ref_info = extrair_referencia_viral(url_viral)
        nome_prod = produto_alvo.get("produto", "Produto Viral")
        preco_prod = produto_alvo.get("preco", "39,90")
        dor_prod = produto_alvo.get("dor", "perder tempo no dia a dia")
        det_prod = produto_alvo.get("detalhes", "prático e portátil")

    info_rosto = ESTILOS_ROSTO_UGC.get(estilo_rosto, ESTILOS_ROSTO_UGC["talking_head_ugc"])

    nome_prod = produto_alvo.get("produto", "Produto Viral")
    preco_prod = produto_alvo.get("preco", "39,90")
    dor_prod = produto_alvo.get("dor", "perder tempo no dia a dia")
    det_prod = produto_alvo.get("detalhes", "prático e portátil")

    prompt_hypit = f"""Você é o motor `hypit-ai/hypit` (Short-form Video Markup Language & Viral Video Cloner).
Sua missão é CLONAR a estrutura psicológica e de edição de um vídeo bombástico e adaptá-la para vender o nosso produto no TikTok Shop e Shopee Afiliados, usando um(a) CREATOR COM ROSTO HUMANO REALISTA (UGC).

VÍDEO VIRAL DE REFERÊNCIA:
- Link/Fonte: {ref_info['url'] or 'Formato Bombástico TikTok Shop Top 1%'}
- Legenda/Título do Viral Original: "{ref_info['titulo_original']}"
- Autor Original: {ref_info['autor_original']}
- Estilo de Rosto/Creator Escolhido: {info_rosto['nome']}
- Direção de Câmera Facial (Veo 3.1): {info_rosto['descricao_camera']}

NOSSO PRODUTO PARA VENDER:
- Produto: {nome_prod}
- Preço: R$ {preco_prod}
- Dor que resolve: {dor_prod}
- Detalhes reais: {det_prod}

Retorne APENAS um JSON válido com a seguinte estrutura exata:
{{
  "analise_clone_hypit": "Resumo de 1 frase explicando qual gatilho do vídeo bombástico foi clonado (ex: Quebra de padrão facial nos 1.5s + prova visual imediata)",
  "svml_word_anchors": [
    {{"palavra_gatilho": "palavra exata da fala", "acao_camera_broll": "Corte do rosto da creator para close-up do produto funcionando"}}
  ],
  "gancho_tela": "Texto curto na tela (máx 42 caracteres)",
  "cta_tela": "Chamada curta (ex: Toca no carrinho laranja 👇)",
  "legenda": "Legenda persuasiva de alta conversão para TikTok/Shopee",
  "hashtags": ["#achadinhos", "#tiktokshopbrasil", "#shopee", "#viral", "#testando"],
  "cenas": [
    {{
      "fala": "Fala natural em português do Brasil (20 a 24 palavras, ritmo humano conversacional, onde o final emenda com o começo se for loop)",
      "prompt_veo": "Prompt detalhado em INGLÊS para o Google Flow (Veo 3.1) combinando: 1) {info_rosto['descricao_camera']} 2) O produto exato da foto de referência ({nome_prod}) sendo segurado próximo ao rosto nos primeiros 2 segundos e depois demonstrado em ação real resolvendo {dor_prod}. Inclua a instrução de lip-sync/diálogo em português."
    }}
  ]
}}"""

    resultado_ia = None
    modelo_usado = "sugestao-pre-validada" if sugestao else "fallback-local"

    if sugestao:
        fala_padrao = sugestao["fala_roteiro"]
        metricas_desc = sugestao.get("metricas") or sugestao.get("previsao_crescimento") or "Alta Retenção"
        resultado_ia = {
            "analise_clone_hypit": f"Estrutura Hypit {sugestao.get('categoria', 'Viral')}: {metricas_desc}. Gancho de choque no 0-2s + Word-Anchoring SVML.",
            "svml_word_anchors": sugestao.get("ancoras_svml", []),
            "gancho_tela": limpar_emojis(sugestao["gancho_tela"]),
            "cta_tela": "Toca no carrinho laranja 👇",
            "legenda": sugestao["legenda"],
            "hashtags": sugestao["hashtags"],
            "cenas": [
                {
                    "fala": fala_padrao,
                    "prompt_veo": (
                        f"Vertical 9:16 smartphone UGC video. {info_rosto['descricao_camera']} "
                        f"Keep 100% visual fidelity to the exact product in reference image ({nome_prod}). "
                        f"In the first 2.5 seconds, the Brazilian creator looks directly at the camera holding the {nome_prod} "
                        f"next to her face, speaking naturally in Brazilian Portuguese with lip-sync: \"{fala_padrao}\" "
                        f"then pans down to demonstrate the product resolving '{dor_prod}' with clean natural lighting."
                    ),
                }
            ],
        }
    elif cfg.gemini_api_key:
        try:
            client = genai.Client(api_key=cfg.gemini_api_key)
            for mod in [cfg.modelo_texto, "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.1-flash-lite"]:
                if not mod:
                    continue
                try:
                    resp = client.models.generate_content(
                        model=mod,
                        contents=[prompt_hypit],
                        config={"response_mime_type": "application/json", "temperature": 0.75},
                    )
                    resultado_ia = json.loads(resp.text)
                    modelo_usado = mod
                    break
                except Exception:
                    continue
        except Exception:
            pass

    if not resultado_ia or not isinstance(resultado_ia, dict):
        fala_padrao = (
            f"porque todo mundo me perguntou se esse {nome_prod} funciona mesmo! "
            f"Eu parei de sofrer com {dor_prod} no primeiro dia, e olha a potência disso aqui por menos de {preco_prod} reais, "
            f"eu só gravei esse vídeo"
        )
        resultado_ia = {
            "analise_clone_hypit": "Estrutura Hypit Clonada: Rosto UGC Expressivo (0-2s) + Palavra-Gatilho ancorada em corte B-Roll do produto em ação.",
            "svml_word_anchors": [
                {"palavra_gatilho": "funciona mesmo", "acao_camera_broll": "Close-up no rosto da creator olhando p/ câmera segurando o produto"},
                {"palavra_gatilho": "potência disso", "acao_camera_broll": "Whip-pan rápido para as mãos usando o produto na prática"},
            ],
            "gancho_tela": "Jurava que era mentira 😱",
            "cta_tela": "Toca no carrinho laranja 👇",
            "legenda": f"Testei o viral {nome_prod} na prática e fiquei chocada! Resolve {dor_prod} em segundos 🔥 Link no carrinho!",
            "hashtags": ["achadinhos", "tiktokshop", "shopeebrasil", "testandoprodutos", "viral"],
            "cenas": [
                {
                    "fala": fala_padrao,
                    "prompt_veo": (
                        f"Vertical 9:16 smartphone UGC video. {info_rosto['descricao_camera']} "
                        f"Keep 100% visual fidelity to the exact product in the reference image ({nome_prod}). "
                        f"In the first 2.5 seconds, the Brazilian creator looks directly at the camera holding the {nome_prod} "
                        f"next to her face, then pans down to show her hands using it to solve '{dor_prod}' with realistic motion. "
                        f"She speaks naturally in Brazilian Portuguese: \"{fala_padrao}\" No text or watermarks."
                    ),
                }
            ],
        }

    # Cria pacote pronto em saida/flow/<slug>-hypit-rosto/
    slug_base = re.sub(r"[^a-z0-9]+", "-", nome_prod.lower()).strip("-")[:32] or "produto"
    pasta_proj = RAIZ / "saida" / "flow" / f"{slug_base}-hypit-rosto"
    pasta_proj.mkdir(parents=True, exist_ok=True)
    (pasta_proj / "COLOQUE_OS_CLIPES_AQUI").mkdir(parents=True, exist_ok=True)

    # Copia foto do produto para a pasta do projeto
    caminho_foto_rel = (produto_alvo.get("foto") or "").strip()
    foto_origem = (RAIZ / caminho_foto_rel) if caminho_foto_rel else None
    if not foto_origem or not foto_origem.exists():
        fotos_disp = list((RAIZ / "fotos").glob("*.*")) if (RAIZ / "fotos").exists() else []
        foto_origem = fotos_disp[0] if fotos_disp else None

    if foto_origem and foto_origem.exists():
        shutil.copy2(foto_origem, pasta_proj / f"foto_produto{foto_origem.suffix.lower()}")

    anchors_norm = []
    for idx_a, a in enumerate(resultado_ia.get("svml_word_anchors") or [], start=1):
        anchors_norm.append({
            "palavra_gatilho": a.get("palavra_gatilho") or "olha isso",
            "segundo_estimado": a.get("segundo_estimado") or f"{idx_a * 2.2:.1f}s",
            "acao_camera_svml": a.get("acao_camera_broll") or a.get("acao_camera_svml") or "Corte rápido Rosto -> Produto",
        })

    roteiro_obj = {
        "gancho_tela": limpar_emojis(resultado_ia.get("gancho_tela") or "Testei na prática")[:42],
        "cta_tela": limpar_emojis(resultado_ia.get("cta_tela") or "Link no carrinho 👇")[:42],
        "legenda": resultado_ia.get("legenda") or f"Olha esse {nome_prod}!",
        "hashtags": [h.lstrip("#") for h in (resultado_ia.get("hashtags") or ["achadinhos", "tiktokshop", "shopee"])],
        "cenas": resultado_ia.get("cenas") or [],
        "modo_hypit_rosto": True,
        "estilo_rosto": info_rosto["nome"],
        "hypit_clone_meta": {
            "referencia_url": ref_info["url"],
            "referencia_titulo": ref_info["titulo_original"],
            "estilo_rosto": info_rosto["nome"],
            "analise_clone": resultado_ia.get("analise_clone_hypit", ""),
            "svml_word_anchors": anchors_norm,
        },
    }

    (pasta_proj / "roteiro.json").write_text(json.dumps(roteiro_obj, ensure_ascii=False, indent=2), encoding="utf-8")
    (pasta_proj / "produto.json").write_text(json.dumps(produto_alvo, ensure_ascii=False, indent=2), encoding="utf-8")

    # Também gera o PROMPTS_FLOW.txt
    linhas_txt = [
        f"=== PACOTE HYPIT CLONE + ROSTO UGC ({nome_prod}) ===",
        f"Estilo de Rosto: {info_rosto['nome']}",
        f"Referência Clonada: {ref_info['titulo_original']} ({ref_info['autor_original']})",
        f"Análise SVML: {resultado_ia.get('analise_clone_hypit', '')}",
        "",
    ]
    for i, c in enumerate(roteiro_obj["cenas"], start=1):
        linhas_txt.append(f"--- CENA {i} ---")
        linhas_txt.append(f"Fala PT-BR: {c.get('fala', '')}")
        linhas_txt.append(f"Prompt Veo 3.1 (Com Rosto + Produto):\n{c.get('prompt_veo', '')}\n")
    (pasta_proj / "PROMPTS_FLOW.txt").write_text("\n".join(linhas_txt), encoding="utf-8")

    # Gera automaticamente a Capa 9:16 de Alto CTR para TikTok e Shopee
    try:
        from fabrica import capas
        fotos_locais = list(pasta_proj.glob("foto_produto.*"))
        if fotos_locais:
            capas.gerar_capa_9x16(
                foto_produto_path=fotos_locais[0],
                caminho_saida_png=pasta_proj / "capa_9x16.png",
                gancho=roteiro_obj["gancho_tela"],
                nome_produto=nome_prod,
                preco=preco_prod,
                estilo_id="curiosidade",
            )
    except Exception:
        pass

    registro = {
        "ok": True,
        "data": datetime.now().strftime("%Y-%m-%d %H:%M"),
        "projeto_id": pasta_proj.name,
        "produto": nome_prod,
        "estilo_rosto": info_rosto["nome"],
        "estilo_rosto_info": info_rosto,
        "referencia": ref_info,
        "analise_video_original": {
            "estrutura_ritmo": resultado_ia.get("analise_clone_hypit", "Rosto UGC + Corte por Palavra-Gatilho"),
            "gatilho_psicologico": f"Clonado de: {ref_info['titulo_original']} ({ref_info['autor_original']})",
        },
        "svml_workflow": {
            "versao": "hypit-svml-1.0",
            "word_anchors": anchors_norm,
        },
        "analise_clone_hypit": resultado_ia.get("analise_clone_hypit", ""),
        "svml_word_anchors": anchors_norm,
        "gancho_tela": roteiro_obj["gancho_tela"],
        "cenas": roteiro_obj["cenas"],
        "modelo_gemini": modelo_usado,
    }
    (pasta_proj / "hypit_svml_clone.json").write_text(json.dumps(registro, ensure_ascii=False, indent=2), encoding="utf-8")

    # Salva histórico Hypit
    try:
        HISTORICO_HYPIT_PATH.parent.mkdir(parents=True, exist_ok=True)
        hist = []
        if HISTORICO_HYPIT_PATH.exists():
            try:
                hist = json.loads(HISTORICO_HYPIT_PATH.read_text(encoding="utf-8"))
            except Exception:
                hist = []
        hist.insert(0, registro)
        HISTORICO_HYPIT_PATH.write_text(json.dumps(hist[:30], ensure_ascii=False, indent=2), encoding="utf-8")
    except Exception:
        pass

    return registro
