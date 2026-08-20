# Matriz de funcionalidades

Status da documentação: 20/08/2026.

Legenda:

- **Completa**: fluxo disponível na aplicação e coberto proporcionalmente por
  testes ou validação física registrada;
- **Parcial**: núcleo disponível com limitação explícita;
- **Planejada**: não está presente no código atual.

## Biblioteca e reprodução

| Funcionalidade | Status | Persistência/rede | Observações |
| --- | --- | --- | --- |
| Leitura do MediaStore | Completa | Local | API 26+, permissão conforme Android |
| Faixas, artistas, álbuns, estilos, formatos e pastas | Completa | Local | Agrupamento derivado da biblioteca |
| Busca normalizada | Completa | Local | Título, artista, álbum, gênero, arquivo e pasta |
| Home densa | Completa | Local | Atual, mais tocadas, recentes, playlists e atalhos |
| Favoritos | Completa | DataStore local | Não altera arquivo de áudio |
| Playlists nomeadas | Completa | DataStore local | Criar/reutilizar a partir de cada faixa |
| 10 playlists × 120 faixas | Completa | Asset + DataStore | Entradas são resolvidas contra o MediaStore |
| Shuffle | Completa | Preferência local | Sobre a fila atual |
| Repetir lista | Completa | Preferência local | Media3 repeat all |
| Repetir faixa | Completa | Preferência local | Media3 repeat one |
| Retomar faixa/posição/fila | Completa | Preferência local | Snapshot periódico |
| Tela apagada | Completa | Local | Serviço de mídia continua tocando |
| Controles remotos | Completa | MediaSession | Depende das capacidades do acessório |

## Áudio e visualização

| Funcionalidade | Status | Persistência/rede | Observações |
| --- | --- | --- | --- |
| Equalizador de 5 bandas | Completa | Preferência local | Interpolado nas bandas do hardware |
| Reforço de graves | Completa | Preferência local | Depende de BassBoost do dispositivo |
| Realce de agudos | Completa | Preferência local | Preset + bandas altas |
| Pré-amplificação/supervolume | Completa | Preferência local | Até +12 dB; pode causar clipping |
| SmartGain | Completa | DB derivado | Desligado por padrão |
| AutoEQ | Completa | DB derivado | Correção moderada por faixa/saída |
| Espectro de 64 bandas | Completa | Não grava áudio | Visualizer da sessão do app |
| 10 efeitos psicodélicos | Completa | Local | Aurora, Prisma, Neon, Galáxia, Plasma, Túnel, Mandala, Laser, Chamas e Oceano |
| Economia com volume invariável | Completa | Local | Suspende FFT/análise, não mexe no volume |

## Conteúdo e enriquecimento

| Funcionalidade | Status | Persistência/rede | Observações |
| --- | --- | --- | --- |
| Capas incorporadas | Completa | Local | Primeira opção |
| Capas de álbum online | Completa | Rede inicial + cache | MusicBrainz/Cover Art Archive |
| Imagem de artista fallback | Completa | Rede inicial + cache | Wikimedia e política de licença |
| Curiosidades editoriais | Completa | Asset/Room/cache | Fontes e licenças registradas |
| Letras simples | Completa | LRCLIB + cache Room | Funcionam offline após salvar |
| Letras LRC sincronizadas | Completa | LRCLIB + cache Room | Destaque e seek por verso |
| DeepSeek para aliases | Completa | Opcional, requer rede | Não produz letras |
| Partituras por instrumento | Planejada | — | Nenhum provedor/modelo integrado atualmente |

## FX Intelligence

| Feature | Status | Núcleo implementado | Limitação principal |
| --- | --- | --- | --- |
| 1 — Equalizador | Completa | Efeitos reais na sessão | Varia por fabricante/rota |
| 2 — Sonic DNA | Completa | PCM streaming, FFT e descritores | Processamento total é demorado |
| 3 — SmartGain | Completa | Loudness/peak/headroom | Comparação auditiva depende do hardware |
| 4 — AutoEQ | Completa | Perfil por faixa e saída | Sugestão é o padrão conservador |
| 5 — FX Flow | Completa | Recomendação e fila local | Melhora com histórico/análises |
| 6 — Smart Transition | Parcial | Gapless + silêncio medido | Crossfade simultâneo está desabilitado |
| 7 — Busca semântica | Completa | Parser determinístico local | Sem embeddings no build atual |
| 8 — FX Rádio | Completa | Templates factuais + TTS offline | Requer voz pt-BR instalada |
| 9 — Time Machine | Completa | Linha do tempo e redescoberta | Exportação de histórico não existe |
| 10 — Library Doctor | Completa | Diagnóstico não destrutivo | Ação corretiva é sempre manual |
| 11 — Musical Universe | Planejada | — | Sem UI grafo no código atual |

## Importação e compatibilidade

| Funcionalidade | Status | Observações |
| --- | --- | --- |
| Inventário Google Drive | Completa | Ferramenta de computador, Drive somente leitura |
| Download verificável | Completa | Arquivo temporário, tamanho e MD5 |
| Teste dos primeiros 12 s | Completa | Decodificação real com FFmpeg |
| Teste integral | Completa | Detecta corrupção tardia |
| Importação de `NOVOS/` | Completa | Preserva origem e hierarquia |
| Preparação Android | Completa | Cria cópia compatível quando possível |
| Envio/verificação ADB | Completa | Push, checksum e MediaScanner |
| WMA sem DRM | Parcial | Conversão depende de stream decodificável |
| WMA protegido por DRM | Não suportada | O player não contorna proteção |
| Acesso direto ao Drive pelo APK | Planejada | Atualmente apenas ferramenta desktop |

## Validação registrada

O relatório em
[intelligence/IMPLEMENTATION_STATUS.md](intelligence/IMPLEMENTATION_STATUS.md)
documenta testes JVM, instrumentados e provas físicas realizadas no aparelho,
incluindo tela apagada, modo avião, FFT, voz pt-BR e comandos remotos.

Esta matriz descreve o código atual e deve ser atualizada no mesmo commit que
alterar uma funcionalidade ou limitação pública.
