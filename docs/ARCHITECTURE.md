# Arquitetura do FX Player

## Visão geral

O FX Player é um aplicativo Android de módulo único (`:app`) com arquitetura
offline-first. O `MediaStore` é a fonte da biblioteca, o Media3 mantém uma única
sessão de reprodução e os bancos locais armazenam somente informações do
aplicativo ou dados derivados.

```text
MediaStore ──> MusicRepository ──> MusicViewModel ──> UI Compose
                       │                  │
                       │                  ├── favoritos/playlists/configurações
                       │                  ├── capas, editorial e letras
                       │                  └── FX Intelligence / WorkManager
                       │
                       └── PlaybackConnection ──> MediaController
                                                  │
                                                  v
                                      MusicService / MediaSession
                                                  │
                                                  v
                                   ExoPlayer + efeitos da sessão
```

## Plataforma

| Item | Configuração |
| --- | --- |
| Aplicação | `com.example.fxmusicplayer` |
| Android mínimo | API 26 (Android 8.0) |
| Android alvo | API 36 |
| Linguagem | Kotlin 2.2.10 / Java 17 |
| UI | Jetpack Compose + Material 3 |
| Reprodução | Media3 ExoPlayer + MediaSessionService |
| Persistência | Room, DataStore e SharedPreferences privadas |
| Trabalho em segundo plano | WorkManager |

## Camada de apresentação

`MainActivity` contém o gate de permissões e cria a conexão de playback. A UI
principal fica em `MusicPlayerApp`, e `MusicViewModel` coordena biblioteca,
preferências, capas, letras e inteligência.

Seções disponíveis:

- Início;
- Faixas;
- Artistas e bandas;
- Álbuns;
- Estilos;
- Formatos;
- Pastas;
- Playlists;
- Favoritas;
- Inteligência.

A tela inicial carrega conteúdo progressivamente para não bloquear a primeira
renderização de bibliotecas grandes. Ela combina atalhos de navegação, faixa
atual, mais tocadas, recentes, artistas frequentes e playlists.

## Biblioteca e identidade das faixas

`MusicRepository` consulta apenas itens de áudio visíveis no `MediaStore` e os
converte em `AudioTrack`. Quando um metadado está vazio, `InventoryCatalog` pode
fornecer um fallback gerado durante a importação.

Uma faixa tem dois identificadores com finalidades distintas:

- o ID do `MediaStore`, usado para abrir o conteúdo local;
- `editorialKey`/`trackKey`, calculado de forma estável para relacionar letra,
  editorial, análise e histórico mesmo entre novas leituras da biblioteca.

`TrackSearch` normaliza acentos, maiúsculas, pontuação e termos para pesquisar
título, artista, álbum, estilo, nome do arquivo e caminho.

## Reprodução

`PlaybackConnection` conecta a UI ao `MusicService` por um `MediaController`.
O serviço contém:

- uma única instância de ExoPlayer;
- uma única `MediaSession` exportada para controles compatíveis;
- fila, índice, posição, shuffle e repeat;
- notificação/foreground service de mídia;
- persistência periódica da faixa e posição;
- observação do estado de energia e da rota de áudio;
- coordenação de SmartGain, AutoEQ, transições e FX Rádio.

O serviço não termina junto com a Activity (`stopWithTask=false`). Enquanto há
reprodução, ele mantém o comportamento de mídia esperado com a tela desligada.
O `MediaButtonReceiver` permite iniciar ou retomar a sessão por um botão remoto.

### Modos persistentes

`PlaybackModeStore` salva reprodução aleatória e repeat. `PlaybackResumeStore`
salva mídia, posição e uma janela reconstruível da fila. O equalizador tem seu
próprio armazenamento privado. Dessa forma, fechar a interface não redefine as
preferências principais.

### Controles externos

A `MediaSession` publica play, pause, faixa anterior, próxima e navegação da
fila. Fones, relógios, Bluetooth, Android Auto e a tela bloqueada podem usar os
comandos suportados pelo dispositivo. O volume continua pertencendo ao Android
e ao dispositivo de saída; a política de energia não o reduz.

## Cadeia de áudio

`DeviceAudioEffectController` anexa efeitos ao `audioSessionId` real do ExoPlayer
e nunca usa a sessão global 0. A cadeia lógica é:

```text
arquivo local
   └── ExoPlayer
        ├── Equalizer (5 controles projetados nas bandas do hardware)
        ├── BassBoost
        ├── LoudnessEnhancer / pré-amplificação
        ├── SmartGain com reserva de headroom
        └── AutoEQ somado ao ajuste manual
```

O suporte aos efeitos varia conforme fabricante e rota. A ausência de um efeito
desativa apenas aquele componente e não impede a reprodução.

O pré-amplificador pode elevar o nível e, portanto, causar clipping ou distorção.
SmartGain e a reserva positiva do equalizador reduzem esse risco, mas não
substituem cuidado auditivo.

## Espectro em tempo real

`RealtimeSpectrumCapture` usa o `Visualizer` associado à sessão do player. A FFT
de 1.024 pontos é convertida em 64 bandas logarítmicas e suavizada para a UI.
Nenhum PCM é salvo.

A captura existe somente quando:

- o diálogo do visualizador está aberto;
- a Activity está iniciada;
- a permissão necessária foi concedida.

Ao sair da tela ou bloquear o aparelho, o capturador é liberado. Os dez
renderizadores ficam em `PsychedelicSpectrumDialog`.

## Persistência local

| Armazenamento | Conteúdo | Pode ser reconstruído? |
| --- | --- | --- |
| `music_library` DataStore | favoritos e playlists | Não automaticamente |
| `audio_effects` | EQ, graves, preamp e preset | Sim, com valores padrão |
| `playback_mode` | shuffle e repeat | Sim |
| `playback_resume` | última faixa, posição e fila | Sim |
| `fx_intelligence_settings` | modos e preferências de inteligência | Sim |
| `editorial.db` | curiosidades, fontes e imagens editoriais | Sim |
| `lyrics.db` | letras simples/sincronizadas e cache de falhas | Sim pela rede |
| `fx_intelligence.db` | análise, histórico, similaridade e diagnósticos | Sim localmente |
| `files/album-art` | capas e índice local | Sim pela mídia/rede |

Favoritos e playlists ficam separados dos bancos derivados. Limpar o FX
Intelligence não remove músicas, favoritos, playlists, letras ou editorial.

## Capas e catálogo editorial

`AlbumArtworkRepository` escolhe uma imagem por artista/álbum na seguinte ordem:

1. capa incorporada ao próprio áudio;
2. MusicBrainz + Cover Art Archive;
3. imagem de artista do Wikimedia quando a evidência e licença forem aceitas.

O índice e a imagem são salvos no armazenamento interno. Resultados ausentes
têm cache negativo temporário para evitar repetição de requisições.

O catálogo editorial segue fluxo semelhante, mas guarda texto, fonte, licença
e imagem. `EditorialFetchWorker` realiza tentativas fora da thread da UI.

## Letras

`LyricsRepository` consulta primeiro o cache Room. Se necessário, pesquisa no
LRCLIB usando título, artista, álbum e duração. Letras LRC são analisadas em
linhas com timestamp; a UI acompanha a posição e permite seek ao tocar no verso.

O DeepSeek é opcional e só participa quando a busca direta falha. Ele recebe
metadados e devolve aliases normalizados; nunca é solicitado a produzir a letra.
A chave é cifrada com uma chave mantida no Android Keystore.

## FX Intelligence

O núcleo usa `trackKey` e o banco isolado `fx_intelligence.db`:

- `AudioPcmDecoder` entrega PCM em streaming via MediaExtractor/MediaCodec;
- `SonicDnaAnalyzer` calcula métricas incrementais sem gravar PCM;
- `AudioAnalysisBatchWorker` analisa pequenos lotes;
- `SimilarityIndexWorker` prepara relações usadas sem cálculo N×N na UI;
- `LibraryDoctorWorker` gera diagnósticos não destrutivos;
- `RecommendationEngine` alimenta FX Flow e redescoberta;
- `LocalSemanticSearch` interpreta filtros musicais localmente;
- `PerformancePolicy` contém processamento conforme playback, energia e thermal.

Detalhes de cada algoritmo estão em
[docs/intelligence/ARCHITECTURE.md](intelligence/ARCHITECTURE.md).

## Fronteira de rede

O player não precisa de rede para tocar. Quando disponível, somente os seguintes
componentes fazem chamadas externas:

| Serviço | Finalidade | Dado enviado |
| --- | --- | --- |
| MusicBrainz | metadados e identificação | título, artista e álbum |
| Cover Art Archive | capa frontal | ID público do release group |
| Wikimedia Commons | imagem editorial/artista | nome do artista |
| LRCLIB | localizar letra | título, artista, álbum e duração |
| DeepSeek (opcional) | normalizar metadados | metadados e nome do arquivo |

Áudio, PCM, histórico, fingerprints, playlists e favoritos não são enviados por
esses componentes.

## Energia e desempenho

- a biblioteca é carregada fora da thread principal;
- a tela inicial apresenta seções em etapas;
- imagens são amostradas antes da renderização;
- análise pesada usa WorkManager, lotes e cancelamento cooperativo;
- playback, tela apagada, bateria baixa e estado térmico podem adiar análises;
- FFT e animações param quando não estão visíveis;
- `baseline-prof.txt` cobre rotas críticas de inicialização e player.

## Ferramentas de computador

Os scripts Python são deliberadamente separados do APK:

- `gdrive_music_sync.py`: Drive → validação → preparação → ADB;
- `tools/import_local_music.py`: pasta local → inventário → playlists → ADB;
- `generate_editorial_catalog.ps1`: catálogo editorial reproduzível.

Arquivos de áudio, tokens, inventários privados e relatórios permanecem fora do
Git. O aplicativo consome apenas catálogos compactos que sejam adequados para
distribuição.
