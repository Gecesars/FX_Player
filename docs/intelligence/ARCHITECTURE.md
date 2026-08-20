# FX Intelligence — arquitetura

## Base preservada

O player permanece baseado em `MusicService`, `MediaSessionService`, Media3/ExoPlayer e
uma única sessão de reprodução. `PlaybackConnection` continua sendo a ponte da UI.
`DeviceAudioEffectController` continua anexado ao `audioSessionId` real. O banco
`EditorialDatabase` não será alterado.

## Núcleo compartilhado

As features 2–10 compartilham o elo estável `AudioTrack.editorialKey` (`trackKey`) e
um banco derivado isolado, `fx_intelligence.db`:

```text
MediaStore / AudioTrack
        |
        v
FxIntelligenceRepository ---- IntelligenceSettingsStore
        |
        +-- FxIntelligenceDatabase
        |     +-- análises Sonic DNA
        |     +-- histórico e preferências
        |     +-- similaridade
        |     +-- SmartGain / AutoEQ
        |     +-- diagnósticos do Library Doctor
        |
        +-- AudioAnalysisScheduler / WorkManager
        |     +-- AudioAnalysisBatchWorker
        |     +-- SimilarityIndexWorker
        |     +-- LibraryDoctorWorker
        |
        +-- RecommendationEngine
              +-- FX Flow
              +-- busca semântica determinística
              +-- Time Machine
```

## Playback e efeitos

`MusicService` observa a faixa e as configurações locais. Para cada transição, obtém
Sonic DNA e compõe três valores distintos:

```text
equalização final = ajuste manual + correção AutoEQ
ganho seguro       = preamp manual + SmartGain - reserva positiva do EQ
volume/player      = atenuação quando o ganho final for negativo
```

O controlador libera e recria os efeitos quando o `audioSessionId` muda. Nenhum
efeito usa a sessão global 0. Falta de suporte a um efeito gera degradação local, não
falha do player.

## Análise

`AudioPcmDecoder` usa `MediaExtractor` e `MediaCodec`, entrega buffers PCM e sempre
libera recursos em `finally`. `SonicDnaAnalyzer` processa incrementalmente: não grava
PCM e não carrega a faixa inteira. A análise é versionada, cancelável, feita em lotes
curtos e suspensa quando a política de desempenho detectar reprodução crítica.

## Escopo desta implementação

- Feature 2: Sonic DNA determinístico, persistido e versionado.
- Feature 3: SmartGain com cálculo de headroom e aplicação na sessão do app.
- Feature 4: AutoEQ moderado, por faixa e rota de saída.
- Feature 5: FX Flow e ranking compartilhado.
- Feature 6: gapless e inteligência de silêncio; transição simultânea fica protegida
  por capacidade/flag até validação física sem dois players.
- Feature 7: parser semântico local; embeddings permanecem opcionais.
- Feature 8: narrativa factual por templates e TTS offline quando disponível.
- Feature 9: histórico local e redescoberta.
- Feature 10: diagnósticos não destrutivos e duplicatas com confiança.

## Privacidade e reconstrução

Áudio, PCM, histórico, consultas e fingerprints não saem do aparelho. O banco de
inteligência contém somente dados derivados e pode ser reconstruído sem tocar no
banco editorial, nas playlists ou nos arquivos de música.
