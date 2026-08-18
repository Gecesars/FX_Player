# FEATURES — FX Music Intelligence Platform

## Instrução principal para o agente Codex

Este documento é uma especificação de engenharia e implementação. O objetivo não é criar demonstrações visuais, mocks ou funções isoladas. O agente deve estudar a aplicação existente, preservar integralmente o que já funciona e implementar uma camada de inteligência musical local, progressiva, testável e predominantemente offline.

A aplicação atual já é um player funcional. As novas funcionalidades devem transformar o projeto em uma plataforma pessoal inteligente de música, sem sacrificar estabilidade, reprodução em segundo plano, autonomia offline, biblioteca, playlists, banco editorial ou compatibilidade com Android.

---

# 1. MISSÃO

Implementar e integrar as seguintes funcionalidades:

1. Equalizador multibanda real — já implementado; auditar e preservar.
2. FX Sonic DNA — análise e assinatura sonora local de cada faixa.
3. SmartGain — normalização e ganho inteligente com proteção contra clipping.
4. FX AutoEQ — correção espectral automática por faixa e dispositivo de saída.
5. FX Flow — DJ inteligente e geração automática de sessões musicais.
6. Smart Transition — transições adaptativas, gapless, corte inteligente de silêncio e crossfade.
7. Busca Semântica Local — consulta natural da própria biblioteca.
8. FX Radio — rádio pessoal com locução e contexto editorial offline.
9. FX Time Machine — linha do tempo da biblioteca e redescoberta musical.
10. Library Doctor — diagnóstico técnico, metadados e duplicatas.
11. Musical Universe — mapa interativo de similaridade da coleção.

As features 2 a 11 devem compartilhar uma única infraestrutura de inteligência. Não criar dez sistemas independentes.

---

# 2. ESTADO ATUAL QUE DEVE SER PRESERVADO

Antes de alterar qualquer código, fazer uma auditoria real do repositório.

A implementação existente contém, entre outros componentes:

- Kotlin;
- Jetpack Compose;
- Media3 / ExoPlayer;
- `MediaSessionService`;
- reprodução em foreground e segundo plano;
- biblioteca local e/ou sincronizada;
- identidade estável de faixa;
- `trackKey` baseado prioritariamente em Drive ID, MD5 e fallback normalizado;
- Room;
- WorkManager;
- Kotlin Coroutines;
- Flow;
- DataStore existente para partes da aplicação;
- banco editorial;
- conteúdo editorial offline;
- MusicBrainz como enriquecimento opcional;
- Wikimedia Commons para imagens licenciadas;
- cache negativo;
- armazenamento privado de imagens;
- atualização reativa da interface;
- equalizador ligado à sessão real de áudio;
- `Equalizer`;
- `BassBoost`;
- `LoudnessEnhancer`;
- presets;
- reforço de graves;
- realce de agudos;
- pré-amplificação;
- funcionamento dos efeitos mesmo com a tela apagada.

O agente NÃO deve assumir que nomes de arquivos, classes, versões ou caminhos deste documento são idênticos aos atuais. Deve localizar a implementação real antes de modificar qualquer coisa.

---

# 3. REGRA ZERO — NÃO QUEBRAR O PLAYER

Toda implementação deve seguir estas prioridades, nesta ordem:

1. reprodução correta;
2. reprodução com tela apagada;
3. MediaSession e controles externos;
4. biblioteca;
5. playlists;
6. funcionamento offline;
7. banco editorial;
8. equalizador existente;
9. novas funções.

Nenhuma feature nova justifica regressão nos itens acima.

Se surgir conflito entre uma nova função e a reprodução estável, preservar a reprodução e colocar a nova função atrás de feature flag até ser corrigida.

---

# 4. PRINCÍPIOS OBRIGATÓRIOS

## 4.1 Offline-first real

As features essenciais devem funcionar sem Internet.

Internet pode ser utilizada somente como enriquecimento opcional, nunca como requisito para:

- reproduzir;
- pesquisar biblioteca;
- analisar áudio;
- consultar Sonic DNA já calculado;
- SmartGain;
- AutoEQ;
- FX Flow;
- Time Machine;
- Library Doctor;
- Musical Universe;
- histórico;
- recomendações locais.

A ausência de rede nunca deve bloquear a interface.

## 4.2 Privacidade

Dados de escuta e análise permanecem no dispositivo.

Não enviar para servidor externo:

- histórico;
- músicas;
- PCM;
- fingerprints;
- biblioteca;
- hábitos;
- consultas semânticas;
- embeddings;
- preferências.

Não adicionar analytics ou telemetria sem solicitação explícita.

## 4.3 Sem dados falsos

Se uma classificação for inferida, armazenar:

- método;
- confiança;
- versão do algoritmo.

Não apresentar como fato algo estimado.

Exemplo:

- `genre_source = metadata` pode ser tratado como metadata.
- `mood_source = dsp_heuristic` deve aparecer como estimativa.
- `bpm_confidence = 0.42` não pode ser exibido como BPM absolutamente certo.

## 4.4 Idempotência

A análise de uma faixa já processada não deve ser repetida sem necessidade.

Cada resultado deve carregar:

- `trackKey`;
- versão do analisador;
- data de análise;
- hash/fingerprint de origem quando disponível;
- estado;
- erro;
- versão do modelo, se houver.

## 4.5 Cancelamento

Toda análise longa precisa ser cancelável.

## 4.6 Degradação elegante

Se um dispositivo não oferecer determinado AudioEffect, modelo ML ou voz TTS, a aplicação deve continuar funcionando.

Nunca crashar por ausência de:

- Equalizer;
- BassBoost;
- LoudnessEnhancer;
- DynamicsProcessing;
- NPU;
- GPU delegate;
- TTS offline;
- modelo ML opcional.

---

# 5. ARQUITETURA ALVO

Criar uma camada lógica central denominada conceitualmente:

`FxIntelligenceEngine`

O nome final pode ser adaptado ao padrão real do projeto.

Estrutura recomendada:

```text
data/
  intelligence/
    db/
    repository/
    model/
    history/
    similarity/

audio/
  analysis/
    decoder/
    dsp/
    loudness/
    rhythm/
    tonal/
    fingerprint/
  effects/
  transition/

intelligence/
  flow/
  recommendation/
  semantic/
  radio/
  timemachine/
  doctor/
  universe/

worker/
  analysis/
  indexing/

ui/
  intelligence/
```

Não mover indiscriminadamente classes existentes apenas para obedecer esta estrutura.

Adicionar novos componentes ao redor da arquitetura atual.

---

# 6. BANCO DE DADOS NOVO E ISOLADO

Criar preferencialmente um banco separado:

`FxIntelligenceDatabase`

Não adicionar inicialmente dezenas de tabelas ao banco editorial já operacional.

Objetivos:

- reduzir risco de migrations;
- permitir apagar/reconstruir somente inteligência derivada;
- preservar editorial;
- facilitar versionamento;
- facilitar testes;
- permitir reprocessamento do Sonic DNA sem tocar em playlists ou biblioteca.

O elo entre os bancos será o `trackKey`.

## 6.1 Entidade principal sugerida

```kotlin
AudioAnalysisEntity(
    trackKey: String,
    analysisVersion: Int,
    analyzedAt: Long,
    sourceFingerprint: String,

    durationMs: Long,
    sampleRate: Int,
    channels: Int,

    integratedLufs: Float?,
    loudnessRangeLu: Float?,
    truePeakDbtp: Float?,
    rmsDbfs: Float?,
    crestFactorDb: Float?,

    bpm: Float?,
    bpmConfidence: Float?,

    musicalKey: String?,
    keyConfidence: Float?,

    lowEnergy: Float?,
    lowMidEnergy: Float?,
    midEnergy: Float?,
    highMidEnergy: Float?,
    highEnergy: Float?,

    spectralCentroid: Float?,
    spectralRolloff: Float?,
    spectralFlatness: Float?,
    zeroCrossingRate: Float?,

    introSilenceMs: Long?,
    outroSilenceMs: Long?,

    energyScore: Float?,
    brightnessScore: Float?,
    dynamicScore: Float?,

    status: String,
    progress: Float,
    lastError: String
)
```

O schema final pode ser refinado pelo agente.

Nunca usar `Float.NaN` como persistência sem tratamento. Preferir `null`.

---

# 7. OUTRAS ENTIDADES RECOMENDADAS

## ListeningEventEntity

Registrar eventos importantes sem gerar escrita absurda por segundo.

Campos:

- id;
- trackKey;
- startedAt;
- endedAt;
- listenedMs;
- completedRatio;
- source;
- context;
- manuallySkipped;
- favoriteStateAtPlay;
- outputDeviceKey.

Um play deve ser considerado válido somente depois de um limiar, por exemplo:

- 30 segundos; ou
- 25% da música;

usar a condição que ocorrer primeiro, com tratamento para faixas muito curtas.

## TrackPreferenceEntity

- trackKey;
- playCount;
- skipCount;
- completionRate;
- lastPlayedAt;
- firstPlayedAt;
- favoriteScore;
- learnedAffinity;
- updatedAt.

## TrackSimilarityEntity

- sourceTrackKey;
- targetTrackKey;
- score;
- method;
- version.

Armazenar somente vizinhos relevantes, não matriz N x N completa.

Sugestão:

- top 12 a 30 vizinhos por faixa.

## AutoEqProfileEntity

- trackKey;
- outputDeviceKey;
- correction bands;
- strength;
- confidence;
- analyzerVersion;
- enabled.

## SmartGainEntity

Pode ser derivada de AudioAnalysisEntity, mas manter cache se necessário:

- trackKey;
- targetLufs;
- calculatedGainDb;
- truePeakHeadroomDb;
- eqHeadroomDb;
- finalSafeGainDb;
- mode;
- calculationVersion.

## LibraryIssueEntity

- issueId;
- trackKey;
- relatedTrackKey;
- type;
- severity;
- confidence;
- message;
- recommendation;
- detectedAt;
- resolvedAt.

## SemanticIndexEntity

Se usar embeddings:

- trackKey;
- embeddingVersion;
- vector;
- normalizedTextHash.

Para poucos milhares de faixas, um BLOB de `Float32` é aceitável, desde que medido.

Alternativa preferível para desempenho:

- arquivo binário/memory mapped para vetores;
- Room guarda offsets e metadados.

Não introduzir banco vetorial pesado para uma biblioteca de aproximadamente alguns milhares de faixas sem benchmark que justifique.

---

# 8. TECNOLOGIAS PADRÃO

## Aplicação

Usar o que o projeto já possui:

- Kotlin;
- Kotlin Coroutines;
- Flow / StateFlow;
- Jetpack Compose;
- Material 3;
- ViewModel;
- Media3;
- ExoPlayer;
- MediaSession;
- MediaSessionService;
- Room;
- WorkManager;
- DataStore.

## Reprodução

Manter Media3 / ExoPlayer como núcleo de playback.

Não substituir por engine própria apenas para implementar inteligência.

## Decodificação para análise

Usar APIs Android:

- `MediaExtractor`;
- `MediaCodec`;
- `MediaFormat`.

Objetivo:

decodificar arquivos para PCM em processamento streaming, sem carregar músicas completas na RAM.

Criar algo conceitualmente como:

```text
AudioPcmDecoder
    -> PcmFrame
    -> AnalysisPipeline
```

Processar buffers.

Não salvar PCM integral no armazenamento.

## DSP

A primeira implementação deve usar DSP determinístico.

Onde Kotlin for suficiente, usar Kotlin.

Onde FFT e processamento de milhares de arquivos exigirem desempenho, criar módulo NDK C++ pequeno e isolado.

FFT recomendada:

- KISS FFT, BSD-3-Clause;

ou implementação equivalente permissiva após auditoria de licença.

Não incorporar dependência GPL/AGPL que contamine o projeto sem autorização explícita.

Não usar FFTW em produto fechado sem antes avaliar licença/comercialização.

## Machine Learning local

Quando ML realmente trouxer benefício:

- LiteRT;
- preferir API moderna disponível na versão estável usada no momento da implementação;
- inferência local;
- CPU como baseline;
- GPU/NPU apenas como aceleração opcional;
- fallback garantido.

Não fazer nenhuma feature essencial depender de Gemini Nano, AICore ou hardware específico.

Modelos devem:

- possuir licença compatível;
- ter licença registrada no projeto;
- ter tamanho justificado;
- funcionar offline depois de instalados;
- ter versão;
- possuir fallback determinístico.

## TTS

Usar inicialmente:

`android.speech.tts.TextToSpeech`

Requisitos:

- detectar voz offline instalada;
- priorizar voz que não exija rede;
- nunca ligar rede silenciosamente;
- se não houver voz offline, informar e manter música normal.

Para FX Radio, preferir `synthesizeToFile()` para preparar locução com antecedência e evitar latência no instante da transição.

---

# 9. FEATURE 1 — EQUALIZADOR MULTIBANDA

## Estado

A feature já existe.

O agente deve primeiro AUDITAR, não reescrever.

Esperado atualmente:

- efeitos ligados ao `audioSessionId`;
- Equalizer;
- BassBoost;
- LoudnessEnhancer;
- cinco bandas lógicas;
- bandas interpoladas para as bandas reais do hardware;
- presets;
- grave;
- agudo;
- pré-amplificação;
- persistência;
- funcionamento com tela apagada.

## Ações permitidas

- corrigir bugs;
- melhorar testes;
- adicionar diagnóstico;
- expor capacidade do hardware;
- preparar integração com SmartGain e AutoEQ.

## Ações proibidas

- trocar toda a engine de áudio;
- usar sessão global 0;
- aplicar efeito ao áudio de outros aplicativos;
- remover presets atuais;
- alterar comportamento sem teste A/B;
- eliminar compatibilidade atual.

## Integração futura

Criar uma camada de composição:

```text
User EQ
+ AutoEQ correction
+ SmartGain headroom
= FinalAudioEffectSettings
```

A UI deve continuar exibindo ao usuário o que é:

- ajuste manual;
- ajuste automático;
- ganho automático.

---

# 10. FEATURE 2 — FX SONIC DNA

Esta é a fundação das demais features.

## Objetivo

Analisar cada faixa localmente e gerar uma assinatura sonora reutilizável.

## Não analisar durante playback crítico

A análise não pode causar:

- cortes;
- underruns;
- aquecimento excessivo durante reprodução;
- travamentos da UI.

Prioridade de CPU do playback deve ser superior à análise.

Quando necessário, pausar/reduzir worker de análise durante playback.

## Pipeline recomendado

```text
MediaExtractor
    ↓
MediaCodec
    ↓
PCM streaming
    ↓
resampler/normalizer de análise
    ↓
DSP pipeline
    ├── loudness
    ├── true peak
    ├── rhythm
    ├── tonal
    ├── spectrum
    ├── silence
    └── fingerprint/features
    ↓
Room
```

## Duas trilhas de análise

### A. Medição fiel

Para loudness e true peak, respeitar:

- canais;
- sample rate;
- PCM real.

Usar como referência:

- ITU-R BS.1770-5;
- EBU R128 para conceitos de loudness.

Não inventar LUFS aproximado a partir de RMS e chamá-lo LUFS.

### B. Análise musical eficiente

Para BPM, tonalidade e espectro:

- converter para mono para análise;
- resample controlado, por exemplo 22.05 kHz ou 24 kHz quando apropriado;
- janelas FFT;
- overlap;
- Hann window;
- processamento incremental.

## Métricas obrigatórias

### Loudness

- Integrated LUFS;
- true peak dBTP;
- RMS dBFS;
- crest factor;
- loudness range quando corretamente implementada.

### Espectro

Calcular pelo menos:

- low;
- low-mid;
- mid;
- high-mid;
- high.

Também:

- spectral centroid;
- spectral rolloff;
- spectral flatness.

### Ritmo

Implementar BPM com:

1. envelope de onset;
2. spectral flux;
3. autocorrelação/tempogram;
4. seleção de período;
5. normalização de oitava de tempo;
6. confidence.

Faixa inicial típica de busca musical:

aproximadamente 55 a 220 BPM.

Tratar ambiguidades 70/140 BPM.

Guardar confiança.

### Tonalidade

Implementar:

- chroma de 12 classes;
- agregação temporal;
- correlação com perfis maior/menor;
- tonalidade;
- modo maior/menor;
- confidence.

Não considerar tonalidade confiável se confidence estiver abaixo do limiar definido em teste.

### Silêncio

Detectar:

- silêncio inicial;
- silêncio final;
- trechos muito silenciosos.

Usar threshold relativo ao ruído/nível da própria faixa, não somente um dBFS fixo universal.

### Descritores de alto nível

Criar scores normalizados 0..1:

- energy;
- brightness;
- dynamic.

Estes podem ser determinísticos.

Classificações como:

- happy;
- sad;
- acoustic;
- aggressive;
- vocal;
- instrumental;

somente devem existir se houver método confiável, modelo validado e confidence.

## Fingerprint

Não confundir:

- hash criptográfico;
- fingerprint de identidade;
- fingerprint perceptual.

O `trackKey` existente continua sendo identidade primária.

Pode ser criado `perceptualFingerprint` somente para:

- duplicatas;
- versões semelhantes;
- Library Doctor.

Implementação preferida:

- picos espectrais robustos;
- pares de picos;
- hashes temporais;
- comparação com tolerância.

Não substituir Drive ID/MD5 pelo fingerprint perceptual.

---

# 11. AGENDAMENTO DO SONIC DNA

Não criar um Worker monolítico que tente analisar milhares de faixas por horas.

Usar lotes pequenos e checkpoint persistente.

Exemplo:

```text
AudioAnalysisScheduler
    -> AudioAnalysisBatchWorker
        -> 5 ou 10 faixas
        -> commit
        -> agenda próximo lote
```

Restrições configuráveis:

- bateria não baixa;
- armazenamento não baixo;
- carregar somente se usuário escolher;
- opção “analisar apenas carregando”;
- opção “analisar agora”.

Durante análise:

- mostrar progresso global;
- permitir cancelar;
- não manter wakelock desnecessário;
- não bloquear startup.

Criar unique work.

Uma faixa não deve entrar em duas análises simultâneas.

---

# 12. VERSIONAMENTO DA ANÁLISE

Definir:

```kotlin
const val AUDIO_ANALYSIS_VERSION = 1
```

Quando algoritmo mudar de forma material:

- incrementar versão;
- marcar dados antigos como stale;
- reprocessar progressivamente;
- não apagar tudo abruptamente.

---

# 13. FEATURE 3 — SMARTGAIN

## Objetivo

Eliminar diferenças absurdas de volume entre músicas, mantendo dinâmica e evitando clipping.

## Base

Usar:

- Integrated LUFS;
- true peak;
- headroom;
- correção do EQ;
- perfil do usuário.

## Modos

### Off

Nenhuma compensação automática.

### Normal

Normalização confortável e conservadora.

### Forte

Mais consistência entre faixas.

### Máximo Seguro

Maior ganho permitido pelo headroom calculado, respeitando limites.

### Álbum

Preserva relações intencionais de loudness entre músicas de um mesmo álbum.

## Fórmula conceitual

```text
desiredGain =
    targetLufs - measuredIntegratedLufs

peakLimitedGain =
    truePeakLimit - measuredTruePeak

eqReserve =
    maior boost positivo efetivo do EQ com margem

safeGain =
    min(desiredGain, peakLimitedGain - eqReserve)
```

Adicionar margem técnica configurável, por exemplo:

- 0.5 a 1.0 dB.

Não usar valores finais deste documento cegamente; validar por testes.

## Combinação com preamp manual

Separar:

- userPreamp;
- smartGain;
- autoEqReserve.

Nunca simplesmente somar +12 dB manual com +10 dB automático.

Criar:

`GainSafetyCalculator`

## Aplicação

A implementação atual usa `LoudnessEnhancer`.

O agente deve avaliar:

1. manter `LoudnessEnhancer` para ganho positivo;
2. usar `DynamicsProcessing` em Android compatível para limiter se comprovadamente estável;
3. manter fallback.

Não substituir o atual fluxo antes de testes físicos.

## UI

Mostrar:

```text
SmartGain: +3.2 dB
Headroom restante: 0.8 dB
LUFS: -15.4
True Peak: -4.1 dBTP
```

Modo simples por padrão.

Detalhes em painel técnico expansível.

---

# 14. FEATURE 4 — FX AUTOEQ

## Objetivo

Gerar correção espectral leve e inteligente por faixa.

Não tentar “remasterizar” músicas.

## Estratégia

Usar Sonic DNA.

Calcular distribuição de energia espectral em bandas.

Comparar com uma curva alvo moderada.

Gerar apenas pequenas correções.

## Limites

Sugestão inicial:

- correções automáticas normalmente entre -4 e +4 dB;
- nunca exceder limites físicos do equalizador;
- strength global 0..100%.

## Composição

```text
FinalBand =
    UserBand
    + AutoEqCorrection * strength
```

Depois recalcular headroom do SmartGain.

## Não apagar preferência manual

O usuário pode selecionar:

- AutoEQ off;
- AutoEQ sugerir;
- AutoEQ automático.

Modo inicial recomendado:

`Sugerir`.

## Perfil por saída

Criar `outputDeviceKey`.

Tentar distinguir:

- speaker interno;
- wired headset;
- Bluetooth A;
- Bluetooth B;
- Android Auto / USB quando detectável.

Usar APIs Android apropriadas para rotas de áudio.

Não exigir MAC address se Android não disponibilizar por privacidade.

Gerar chave estável a partir dos atributos permitidos.

## Futuro

Pode haver calibração por modelo de fone, mas NÃO implementar banco de respostas de fones inventado.

---

# 15. FEATURE 5 — FX FLOW

## Objetivo

Substituir shuffle aleatório por sessões musicais coerentes.

## Motor

Criar:

`FxFlowEngine`

Entrada:

- faixa atual;
- contexto;
- histórico;
- Sonic DNA;
- similaridade;
- artista;
- álbum;
- ano;
- gênero conhecido;
- afinidade;
- skips recentes.

Saída:

- fila ordenada;
- score por candidato;
- explicação interna.

## Modos

Implementar inicialmente:

- Relaxar;
- Dirigir;
- Energia;
- Rock contínuo;
- Nostalgia;
- Redescobrir;
- Surpreenda-me.

## Score conceitual

```text
score =
    sonicSimilarity      * W1
  + metadataSimilarity   * W2
  + userAffinity         * W3
  + novelty              * W4
  + transitionQuality    * W5
  - repetitionPenalty
  - recentSkipPenalty
  - artistOverusePenalty
```

Pesos devem ser centralizados em configuração/testes.

Não espalhar números mágicos.

## Regras essenciais

- não repetir a mesma faixa;
- evitar o mesmo artista em sequência, salvo modo específico;
- não repetir álbum excessivamente;
- respeitar dislikes/skips;
- misturar familiaridade e descoberta;
- permitir “mais parecido”;
- permitir “mais variado”.

## Aprendizado

Não chamar de IA se for apenas contador.

O motor pode aprender localmente usando sinais:

- play completo;
- replay;
- skip rápido;
- favorite;
- adicionar à playlist;
- busca manual;
- retorno frequente.

Começar com modelo de ranking heurístico transparente.

Somente depois avaliar ML.

---

# 16. SIMILARIDADE MUSICAL

Criar vetor normalizado com componentes como:

- BPM;
- tonalidade;
- energy;
- brightness;
- dynamic;
- loudness;
- cinco bandas espectrais;
- época;
- gênero quando conhecido.

Padronizar cada dimensão.

Para tonalidade, distância deve respeitar círculo tonal, não tratar C e B como categorias arbitrárias.

Para BPM, considerar equivalência aproximada de metade/dobro quando confidence permitir.

Pré-calcular top vizinhos.

Não calcular todas as comparações na UI.

---

# 17. FEATURE 6 — SMART TRANSITION

## Objetivo

Criar reprodução contínua sem parecer shuffle mecânico.

## Níveis

### Nível 1 — Gapless correto

Garantir que álbuns gapless continuem sem gaps artificiais.

### Nível 2 — Silence intelligence

Usar Sonic DNA para conhecer:

- início útil;
- final útil;
- silêncio.

Não cortar automaticamente silêncio artístico sem opção.

### Nível 3 — Crossfade adaptativo

Duração baseada em:

- energia;
- BPM;
- estilo;
- silêncio;
- live/studio;
- álbum.

### Nível 4 — Beat-aware transition

Somente depois da estabilidade dos níveis anteriores.

Não implementar time-stretch pesado na primeira etapa.

Inicialmente escolher transições cuja relação de BPM já seja compatível.

## Arquitetura

Media3 continua como engine principal.

Para crossfade com áudio simultâneo, criar protótipo isolado.

Possíveis abordagens:

- dois ExoPlayers coordenados;
- volume ramps;
- preloading;
- controle único de MediaSession.

Apenas integrar à produção se:

- não houver dupla notificação;
- não houver disputa de audio focus;
- não houver glitch Bluetooth;
- MediaSession continuar coerente;
- pause/seek/next funcionarem.

Caso contrário, manter Smart Transition em nível 1/2 até resolver.

## Ramp

Não usar fade linear ingênuo sem escuta.

Testar equal-power crossfade.

Conceitualmente:

```text
out = cos(theta)
in  = sin(theta)
```

para `theta` de 0 a π/2.

---

# 18. FEATURE 7 — BUSCA SEMÂNTICA LOCAL

## Objetivo

Permitir consultas como:

- “rock dos anos 80 tranquilo”;
- “músicas parecidas com One Vision mas menos agitadas”;
- “música brasileira para dirigir”;
- “o que eu gostava e não ouço há meses?”;
- “faixas mais dinâmicas do Queen”;
- “algo parecido com esta música”.

## Arquitetura híbrida

Criar duas camadas.

### Camada A — parser determinístico

Sempre disponível offline.

Entender:

- artista;
- álbum;
- década;
- BPM;
- energia;
- idioma quando conhecido;
- recentemente tocada;
- esquecida;
- semelhante;
- mais calma;
- mais energética;
- favorita;
- não ouvida.

### Camada B — embeddings locais

Opcional, mas recomendada.

Tecnologia:

- LiteRT;
- modelo de embeddings textual pequeno e licenciado;
- modelo embarcado no app ou pacote offline instalado junto;
- vetor local.

Não depender de API web.

## Corpus por música

Criar texto canônico:

```text
title
artist
album
year
genre
editorial facts
Sonic DNA labels
user tags
```

Não incluir conteúdo não confiável como fato.

## Busca

Para aproximadamente poucos milhares de faixas, busca cosine brute-force em vetor normalizado pode ser suficiente.

Benchmark antes de introduzir HNSW ou banco vetorial.

Meta inicial:

- resultado em <100 ms após índice em memória em aparelho alvo, quando razoável.

## Fallback

Se ML estiver indisponível:

- parser determinístico continua;
- pesquisa tradicional continua;
- nenhuma mensagem de erro bloqueante.

---

# 19. FEATURE 8 — FX RADIO

## Objetivo

Transformar a biblioteca em estação pessoal.

## Modos

- Só música;
- Curiosidades;
- Discografia;
- História;
- Rádio completa.

## Fonte factual

Prioridade:

1. banco editorial local;
2. metadata da própria faixa;
3. fatos remotos já validados e cacheados;
4. não inventar.

## Narrativa

Primeira versão deve ser baseada em templates determinísticos.

Exemplo lógico:

```text
Agora você ouviu {title}, de {artist}.
{fact}.
A seguir, {nextTitle}.
```

Não usar LLM para fabricar história.

## TTS

Usar Android TextToSpeech.

Preferir sintetizar a locução futura enquanto a música atual toca.

Cachear arquivo temporário.

Excluir cache antigo por política LRU.

## Integração

A locução deve aparecer como item interno especial:

`RadioNarrationMediaItem`

Ela não deve:

- contar como música;
- contaminar histórico;
- aparecer como favorita;
- entrar em playlists;
- ser indexada como faixa.

## Volume

Aplicar ducking/fade com suavidade.

Não cortar a música abruptamente.

## Falha

Se TTS não ficar pronto:

- tocar próxima música;
- não atrasar a reprodução.

---

# 20. FEATURE 9 — FX TIME MACHINE

## Objetivo

Criar vínculo com a coleção e histórico.

## Linha do tempo musical

Organizar por:

- ano;
- década;
- artista;
- álbum.

Permitir navegar visualmente.

## Linha do tempo pessoal

Usar `ListeningEventEntity`.

Exemplos:

- “Você não ouve esta faixa há 418 dias.”
- “Este artista foi um dos mais ouvidos em março.”
- “Você voltou a esta música 12 vezes.”
- “Redescubra 20 músicas esquecidas.”

## Algoritmo de redescoberta

Favorecer:

- alta afinidade histórica;
- muito tempo sem tocar;
- baixa frequência recente;
- não repetida no período;
- sem muitos skips.

Score:

```text
rediscovery =
    historicalAffinity
  * timeSinceLastPlay
  * rarityRecent
  * qualityConfidence
```

Normalizar fatores.

## Privacidade

Histórico somente local.

Adicionar:

- limpar histórico;
- pausar aprendizado;
- exportar estatísticas no futuro.

---

# 21. FEATURE 10 — LIBRARY DOCTOR

## Objetivo

Diagnosticar a biblioteca sem destruir nada.

## Categorias

### Arquivo

- arquivo inacessível;
- duração zero;
- erro de decode;
- tamanho suspeito;
- corrupção aparente.

### Qualidade

- bitrate muito baixo quando conhecido;
- clipping;
- loudness extremo;
- silêncio excessivo;
- sample rate suspeito;
- canal inválido.

Não chamar MP3 de “ruim” apenas por ser MP3.

### Metadata

- título vazio;
- artista desconhecido;
- álbum desconhecido;
- faixa com nome de arquivo no lugar do título;
- ano inconsistente;
- capa ausente.

### Duplicatas

Níveis:

1. hash idêntico;
2. mesmo Drive ID/MD5;
3. fingerprint perceptual muito próximo;
4. metadata + duração + Sonic DNA próximos.

Mostrar confidence.

## Nunca apagar automaticamente

Toda ação destrutiva exige usuário.

Quando o Android exigir confirmação por MediaStore/SAF, usar o fluxo oficial.

## Escolha de melhor cópia

Pode sugerir com base em:

- lossless vs lossy;
- bitrate;
- sample rate;
- clipping;
- metadata;
- artwork;
- fonte.

Mostrar a razão.

Exemplo:

```text
Possível duplicata — 98%

A:
MP3 128 kbps
-10.4 LUFS

B:
FLAC 16-bit / 44.1 kHz
-14.2 LUFS

Sugestão: manter B.
Nenhum arquivo será removido automaticamente.
```

---

# 22. FEATURE 11 — MUSICAL UNIVERSE

## Objetivo

Criar a assinatura visual do aplicativo.

## Conceito

A coleção vira um grafo navegável.

Nós podem representar:

- artista;
- álbum;
- faixa.

Arestas representam similaridade.

## Dados

Usar top vizinhos pré-calculados.

Não calcular grafo inteiro a cada frame.

## UI

Usar Jetpack Compose Canvas.

Evitar biblioteca gráfica pesada inicialmente.

Criar:

- zoom;
- pan;
- seleção;
- foco;
- clusters;
- labels adaptativas;
- animações suaves;
- mini player persistente.

## Layout

Pré-calcular posições fora da UI.

Opções:

- force-directed offline;
- radial por artista;
- UMAP/t-SNE somente se realmente necessário e viável;
- projeção determinística por PCA simplificada para primeira versão.

Não executar algoritmo O(N²) a cada abertura.

Persistir layout versionado.

## Interação

Ao tocar um artista:

- destacar vizinhos;
- mostrar albums;
- sugerir “iniciar FX Flow daqui”.

Ao tocar uma música:

- play;
- semelhantes;
- Sonic DNA;
- adicionar à fila.

## Desempenho

Aplicar:

- level of detail;
- culling;
- labels somente quando necessários;
- limite de nós visíveis;
- animações GPU friendly.

---

# 23. CAMADA DE RECOMENDAÇÃO ÚNICA

Não duplicar lógica entre:

- FX Flow;
- Time Machine;
- Musical Universe;
- semantic search.

Criar:

`RecommendationRepository`

e/ou:

`RecommendationEngine`

APIs conceituais:

```kotlin
similarTo(trackKey)
forMood(mode)
rediscover()
continueFrom(trackKey)
semanticCandidates(query)
neighbors(trackKey)
```

---

# 24. CONFIGURAÇÕES

Criar área:

`Inteligência`

Com:

## Sonic DNA

- ativar análise;
- analisar somente carregando;
- analisar agora;
- pausar;
- reanalisar;
- progresso.

## SmartGain

- off;
- normal;
- forte;
- máximo seguro;
- álbum.

## AutoEQ

- off;
- sugerir;
- automático;
- intensidade.

## FX Flow

- variedade;
- repetição de artista;
- descoberta.

## Smart Transition

- off;
- gapless;
- inteligente;
- crossfade.

## FX Radio

- off;
- curiosidades;
- frequência da locução;
- voz.

## Privacidade

- histórico local;
- pausar aprendizado;
- limpar histórico;
- apagar dados de inteligência.

---

# 25. DATASTORE

Para novas configurações estruturadas, preferir Proto DataStore se a dependência e migração forem justificadas.

Caso o projeto já possua uma infraestrutura consistente de Preferences DataStore, pode reutilizá-la.

Não migrar o equalizador existente de SharedPreferences/DataStore apenas por estética arquitetural.

Primeiro preservar.

Depois migrar em etapa dedicada com teste.

---

# 26. FEATURE FLAGS

Toda feature grande deve possuir flag.

Exemplo:

```kotlin
FeatureFlags.SONIC_DNA
FeatureFlags.SMART_GAIN
FeatureFlags.AUTO_EQ
FeatureFlags.FX_FLOW
FeatureFlags.SMART_TRANSITION
FeatureFlags.SEMANTIC_SEARCH
FeatureFlags.FX_RADIO
FeatureFlags.TIME_MACHINE
FeatureFlags.LIBRARY_DOCTOR
FeatureFlags.MUSICAL_UNIVERSE
```

Durante desenvolvimento:

- defaults conservadores;
- features experimentais desligadas;
- ativação pelo painel dev se necessário.

Ao estabilizar:

- promover individualmente.

---

# 27. PROCESSAMENTO DE BACKGROUND

Usar WorkManager para trabalho persistente e retomável.

Não usar WorkManager para tarefas de áudio realtime.

Workers sugeridos:

```text
AudioAnalysisBatchWorker
SimilarityIndexWorker
SemanticIndexWorker
LibraryDoctorWorker
UniverseLayoutWorker
EditorialRefreshWorker (existente ou equivalente)
```

Cada Worker deve:

- ser idempotente;
- ter unique name quando apropriado;
- possuir retry controlado;
- persistir progresso;
- respeitar bateria;
- respeitar armazenamento;
- sair rapidamente quando não há trabalho;
- nunca criar loop infinito.

---

# 28. PRIORIDADE E CONTENÇÃO DE RECURSOS

Criar `PerformancePolicy`.

Estados:

```text
IDLE
PLAYING
PLAYING_SCREEN_OFF
CHARGING_IDLE
THERMAL_LIMITED
LOW_BATTERY
```

Regras:

### Durante PLAYING

- reduzir análise;
- não iniciar tarefas pesadas;
- evitar ML grande;
- preservar ExoPlayer.

### Durante CHARGING_IDLE

- permitir processamento em lote.

### Thermal

Usar `PowerManager`/APIs disponíveis para observar thermal status quando apropriado.

Se thermal alto:

- suspender análise;
- manter playback.

---

# 29. MODELO DE ESTADO DA ANÁLISE

Estados:

```text
NOT_ANALYZED
QUEUED
DECODING
ANALYZING
INDEXING
READY
STALE
UNSUPPORTED
ERROR
```

Guardar progresso.

Erro em uma faixa não pode parar a biblioteca.

---

# 30. STORAGE

Nunca salvar PCM completo.

Pode armazenar:

- resultados numéricos;
- fingerprints compactos;
- embeddings;
- pequenos caches;
- TTS temporário.

Criar política de cache.

Exemplo:

```text
files/intelligence/
cache/radio_tts/
files/models/
```

Usar armazenamento privado do app.

---

# 31. MODELOS ML E LICENÇAS

Antes de adicionar qualquer modelo/dependência:

registrar em:

`THIRD_PARTY_NOTICES.md`

Campos:

- nome;
- versão;
- origem;
- licença;
- uso;
- tamanho;
- hash.

Não adicionar código GPL/AGPL sem autorização explícita.

Preferir:

- Apache-2.0;
- BSD;
- MIT;
- permissivas equivalentes.

A licença do MODELO também deve ser auditada, não apenas a biblioteca LiteRT.

---

# 32. TESTES DO DSP

Criar testes com sinais sintéticos conhecidos.

## FFT

- seno 60 Hz;
- seno 1 kHz;
- seno 10 kHz;
- multitone.

Verificar bandas.

## RMS

Gerar seno com amplitude conhecida.

## True Peak

Usar vetores de teste de referência quando disponíveis.

## BPM

Gerar click tracks:

- 60;
- 90;
- 120;
- 140;
- 180 BPM.

## Tonalidade

Gerar escalas/acordes:

- C major;
- A minor;
- G major;
- E minor.

## Silêncio

Arquivos:

- 2 s silêncio + tom;
- tom + 3 s silêncio.

Resultados devem ser determinísticos dentro de tolerância.

---

# 33. TESTES DO SMARTGAIN

Casos:

1. faixa baixa com headroom;
2. faixa já próxima de 0 dBTP;
3. EQ com +6 dB;
4. preamp manual;
5. SmartGain + AutoEQ;
6. modo álbum.

Provar que `finalSafeGainDb` nunca ultrapassa limite calculado.

---

# 34. TESTES DE FX FLOW

Criar catálogo sintético.

Validar:

- não repete;
- penaliza skip;
- respeita energia;
- modo relaxar não escolhe extremos;
- nostalgia favorece faixa antiga;
- rediscovery favorece esquecidas;
- resultado determinístico quando seed fixo.

---

# 35. TESTES DE TRANSIÇÃO

Validar:

- next;
- previous;
- seek;
- pause durante fade;
- Bluetooth disconnect;
- fone conectado/desconectado;
- screen off;
- lockscreen;
- Android Auto se disponível;
- chamada telefônica/audio focus;
- headset button.

Nenhuma dessas situações pode deixar dois players tocando.

---

# 36. TESTES DO TTS

Validar:

- voz offline presente;
- voz offline ausente;
- falha no synthesizeToFile;
- TTS lento;
- mudança de idioma;
- app indo para background;
- screen off.

FX Radio nunca pode impedir a próxima música.

---

# 37. TESTES DO BANCO

Room:

- migration tests;
- insert;
- update;
- stale version;
- cascade somente onde adequado;
- banco apagável/reconstruível;
- editorial intacto.

O banco de inteligência deve poder ser reconstruído a partir da biblioteca.

---

# 38. TESTE FÍSICO OBRIGATÓRIO

Se houver dispositivo ADB conectado, testar no aparelho real.

No mínimo:

- instalar APK preservando dados;
- abrir;
- reproduzir;
- bloquear tela;
- esperar transição de faixa;
- EQ ativo;
- SmartGain;
- worker de análise;
- desconectar/reconectar Bluetooth se disponível;
- modo avião;
- reboot quando necessário.

Validar logcat.

Não considerar feature concluída somente porque compilou.

---

# 39. MÉTRICAS DE DESEMPENHO

Registrar benchmark.

Para cada feature medir quando possível:

- tempo de análise por minuto de áudio;
- uso de CPU;
- memória máxima;
- tamanho do banco;
- tamanho do índice;
- consumo aproximado de bateria;
- tempo de busca;
- tempo de startup;
- frames perdidos na UI.

Meta:

novas features não devem degradar perceptivelmente:

- startup;
- scroll;
- play/pause;
- troca de faixa.

---

# 40. ORDEM DE IMPLEMENTAÇÃO

Implementar em fases.

---

## FASE 0 — BASELINE

Antes de qualquer feature:

1. `git status`;
2. identificar branch;
3. não apagar mudanças do usuário;
4. compilar;
5. rodar testes;
6. rodar lint;
7. gerar APK;
8. instalar no dispositivo se disponível;
9. registrar baseline;
10. inspecionar versões reais em `libs.versions.toml`.

Criar documento interno:

`docs/intelligence/BASELINE.md`

---

## FASE 1 — INFRAESTRUTURA

Implementar:

- FxIntelligenceDatabase;
- DAOs;
- repositories;
- settings;
- feature flags;
- scheduler;
- estado de análise;
- performance policy;
- métricas.

Ainda sem UI complexa.

Build/test.

---

## FASE 2 — SONIC DNA V1

Implementar:

- decoder streaming;
- RMS;
- LUFS;
- true peak;
- bandas espectrais;
- silence;
- energy;
- brightness;
- dynamic.

Não começar BPM antes de provar o pipeline.

Build/test/device.

---

## FASE 3 — SONIC DNA V2

Adicionar:

- BPM;
- confidence;
- chroma;
- key;
- fingerprint;
- similaridade.

Build/test/device.

---

## FASE 4 — SMARTGAIN

Integrar medição ao pipeline de efeito atual.

Adicionar UI simples.

Build/test/device.

---

## FASE 5 — AUTOEQ

Primeiro modo sugerido.

Depois automático.

Não ativar por default antes de A/B.

Build/test/device.

---

## FASE 6 — HISTÓRICO + FX FLOW

Implementar:

- ListeningEvent;
- preference aggregation;
- similarity;
- ranking;
- modos de sessão.

Build/test/device.

---

## FASE 7 — SMART TRANSITION

Começar:

1. gapless;
2. silêncio;
3. crossfade;
4. beat-aware.

Não inverter esta ordem.

---

## FASE 8 — TIME MACHINE + LIBRARY DOCTOR

Ambos aproveitam dados existentes.

Construir primeiro dados e queries.

Depois UI.

---

## FASE 9 — BUSCA SEMÂNTICA

Implementar parser determinístico.

Depois embeddings LiteRT.

Não bloquear release pela camada ML.

---

## FASE 10 — FX RADIO

Implementar templates e TTS offline.

LLM não é requisito.

---

## FASE 11 — MUSICAL UNIVERSE

Somente quando similaridade e índices estiverem maduros.

Não criar universo visual baseado em dados artificiais.

---

# 41. REGRAS PARA O CODEX DURANTE A EXECUÇÃO

O agente deve trabalhar autonomamente, mas de forma conservadora.

## Sempre

- ler antes de editar;
- pesquisar chamadas existentes;
- reutilizar abstrações reais;
- executar build frequentemente;
- corrigir erros imediatamente;
- criar testes;
- validar migrations;
- preservar dados;
- registrar decisões;
- manter código legível;
- usar nomes explícitos;
- usar coroutines corretamente;
- cancelar scopes;
- liberar recursos nativos.

## Nunca

- remover código funcional por conveniência;
- desativar lint para passar;
- adicionar `@Suppress` sem entender a causa;
- engolir Exception silenciosamente;
- criar fallback falso;
- gerar metadata fictícia;
- apagar banco para resolver migration;
- executar rede no main thread;
- analisar áudio no main thread;
- guardar Context de Activity em singleton;
- manter decoder aberto;
- vazar MediaCodec;
- vazar AudioEffect;
- tocar dois players acidentalmente;
- gravar PCM desnecessário;
- depender de Internet para core;
- inventar teste aprovado.

---

# 42. TRATAMENTO DE ERROS

Toda camada deve produzir erros tipados quando viável.

Exemplo:

```text
UnsupportedCodec
PermissionDenied
FileUnavailable
DecodeFailure
AnalysisCancelled
ThermalPaused
ModelUnavailable
ModelInferenceFailure
TtsOfflineUnavailable
DatabaseFailure
```

A UI deve traduzir isso em mensagens úteis.

---

# 43. OBSERVABILIDADE LOCAL

Criar diagnóstico interno opcional.

Exibir:

- analysis queue;
- quantidade pronta;
- erros;
- versão;
- tamanho do DB;
- tamanho embeddings;
- workers;
- device route;
- AudioEffect support;
- current audioSessionId;
- SmartGain;
- AutoEQ.

Não enviar nada para nuvem.

---

# 44. COMPATIBILIDADE COM A SESSÃO DE ÁUDIO

Efeitos devem continuar ligados à sessão da reprodução do app.

Não usar sessão global 0.

Quando `audioSessionId` mudar:

- liberar efeitos antigos;
- criar efeitos novos;
- reaplicar settings;
- reaplicar SmartGain;
- reaplicar AutoEQ.

Não depender de ID fixo.

---

# 45. DYNAMICS PROCESSING

Avaliar `android.media.audiofx.DynamicsProcessing` em dispositivos compatíveis.

Pode ser útil para:

- limiter;
- dinâmica;
- processamento multibanda.

Mas:

- não substituir automaticamente Equalizer atual;
- verificar suporte real;
- feature detect;
- criar fallback;
- provar no dispositivo.

Se introduzido:

`DynamicsProcessingController`

deve ficar isolado.

---

# 46. UX

A inteligência deve parecer útil, não um painel de engenharia.

Tela principal:

- simples;
- rápida;
- musical.

Detalhes técnicos devem ficar acessíveis mas não dominar.

Exemplo no Now Playing:

```text
SmartGain +2.8 dB
AutoEQ 35%
BPM 124
C major
```

Tocar abre detalhes.

Se usuário não quiser inteligência:

player continua sendo excelente player.

---

# 47. SONIC DNA VISUAL

Criar um card opcional:

```text
SONIC DNA

Energia        ███████░░░ 72%
Dinâmica       ██████░░░░ 61%
Brilho         ████████░░ 83%

BPM            124
Tom            C major
LUFS            -14.8
True Peak        -1.7 dBTP
```

Não mostrar confidence baixa como certeza.

---

# 48. SMARTGAIN + EQ — SEGURANÇA

A aplicação já permite pré-amplificação.

Adicionar proteção:

- aviso quando ganho alto;
- cálculo de headroom;
- opção de limiter quando suportado;
- redução automática do SmartGain diante de EQ positivo.

Não aumentar limite manual máximo sem justificativa.

---

# 49. HISTÓRICO E APRENDIZADO

Não registrar centenas de eventos de posição.

Registrar eventos semânticos:

- started;
- qualifiedPlay;
- completed;
- skipped;
- replayed;
- favoriteChanged;
- playlistAdded.

Pode manter um evento consolidado por sessão de escuta.

---

# 50. SAÍDA BLUETOOTH

Ao mudar output device:

- identificar rota;
- recalcular AutoEQ profile;
- não interromper playback;
- não aplicar perfil de speaker ao fone.

Escutar callbacks oficiais de device routing.

Não tentar acessar identificadores protegidos.

---

# 51. ACESSIBILIDADE

Todas as novas telas:

- contentDescription;
- TalkBack;
- touch targets;
- fontes escaláveis;
- contraste;
- não depender somente de cor;
- animação respeitando reduced motion quando possível.

---

# 52. CONSUMO

Adicionar no settings:

`Inteligência → Uso de bateria`

Perfis:

### Econômico

- análise somente carregando;
- ML limitado.

### Balanceado

- lotes pequenos.

### Agressivo

- usuário solicitou análise rápida.

Não ativar agressivo por default.

---

# 53. REPROCESSAMENTO

Botão:

`Reanalisar biblioteca`

deve oferecer:

- somente erros;
- somente stale;
- faixa atual;
- artista;
- tudo.

Não começar sem confirmação quando for operação longa.

---

# 54. IMPORTAÇÃO DE NOVAS MÚSICAS

Ao detectar nova faixa:

1. biblioteca aparece imediatamente;
2. playback disponível imediatamente;
3. editorial tenta local/remoto conforme regras existentes;
4. Sonic DNA entra em fila;
5. funcionalidades usam metadata até análise terminar;
6. quando READY, Flow/Doctor/Universe atualizam por Flow.

Nunca bloquear importação esperando análise.

---

# 55. REMOÇÃO DE MÚSICAS

Quando uma faixa some:

- não quebrar foreign keys;
- marcar orphan;
- garbage collect dados derivados depois;
- preservar histórico por período, se desejado.

Não apagar imediatamente sem estratégia.

---

# 56. TESTE OFFLINE FINAL

Executar bateria de testes em modo avião.

Obrigatório validar:

- abrir;
- biblioteca;
- busca;
- play;
- pause;
- next;
- previous;
- lockscreen;
- EQ;
- Sonic DNA existente;
- SmartGain;
- AutoEQ;
- Flow;
- Time Machine;
- Doctor;
- Universe;
- busca semântica determinística;
- FX Radio se voz offline instalada.

Nenhuma chamada de rede deve ser requisito.

---

# 57. CRITÉRIO DE ACEITAÇÃO POR FEATURE

Uma feature somente é concluída quando:

- código implementado;
- feature flag;
- banco/migration;
- testes;
- lint;
- build;
- APK;
- teste físico quando possível;
- teste offline;
- documentação;
- sem regressão.

---

# 58. RELATÓRIO DE IMPLEMENTAÇÃO

Ao fim de cada fase, atualizar:

`docs/intelligence/IMPLEMENTATION_STATUS.md`

Formato:

```text
Feature:
Status:
Arquivos criados:
Arquivos alterados:
DB changes:
Tests:
ADB validation:
Offline validation:
Performance:
Known limitations:
Next step:
```

Nunca escrever “validado” sem ter executado.

---

# 59. CHECKPOINTS DE GIT

Não apagar alterações do usuário.

Antes de trabalhar:

```text
git status
git diff
```

Se o working tree possuir alterações alheias:

- preservar;
- editar somente o necessário.

Fazer commits pequenos somente se isso fizer parte do fluxo atual do projeto.

Sugestão de separação:

```text
feat(intelligence): add analysis database
feat(sonic-dna): add streaming pcm analyzer
feat(smartgain): add loudness-based gain
feat(autoeq): add per-track spectral correction
...
```

Não executar reset destrutivo.

---

# 60. DEPENDÊNCIAS

Antes de incluir qualquer biblioteca:

1. verificar se Android SDK já resolve;
2. verificar manutenção;
3. verificar licença;
4. verificar tamanho;
5. verificar suporte Android;
6. verificar necessidade real.

Preferir APIs oficiais.

Dependências nativas devem ficar isoladas.

---

# 61. TECNOLOGIAS — RESUMO DECISÓRIO

| Área | Tecnologia principal | Observação |
|---|---|---|
| Playback | Media3 ExoPlayer | manter |
| Background playback | MediaSessionService | manter |
| UI | Jetpack Compose / Material 3 | manter |
| Estado | StateFlow / Flow | manter |
| Persistência derivada | Room | novo DB inteligência |
| Settings | DataStore | preferir para novos settings |
| Jobs | WorkManager | lotes curtos/idempotentes |
| Decode análise | MediaExtractor + MediaCodec | PCM streaming |
| DSP | Kotlin + NDK C++ quando necessário | benchmark |
| FFT | KISS FFT BSD-3-Clause ou equivalente permissivo | auditar licença |
| Loudness | ITU-R BS.1770-5 | implementar corretamente |
| Normalização | EBU R128 como referência conceitual | não copiar target broadcast cegamente |
| ML | LiteRT | somente on-device |
| TTS | Android TextToSpeech | priorizar voz offline |
| Visual graph | Compose Canvas | evitar engine pesada |
| Efeitos | AudioEffect APIs existentes | sessão do player |
| Limiter opcional | DynamicsProcessing | feature detection |
| Testes | JUnit + instrumented Android tests | sinais sintéticos |
| Device validation | ADB + logcat | quando disponível |

---

# 62. O QUE NÃO USAR COMO PRIMEIRA ESCOLHA

Não introduzir sem justificativa:

- servidor backend;
- Firebase obrigatório;
- cloud recommendation;
- cloud embeddings;
- Spotify API;
- captura do áudio global do Android;
- Python embarcado;
- WebView para Musical Universe;
- banco vetorial pesado;
- FFmpeg completo somente para obter PCM, se MediaCodec resolver;
- dependência GPL/AGPL;
- LLM para fatos editoriais;
- LLM para lógica determinística.

---

# 63. LITERATURA/REFERÊNCIAS TÉCNICAS OBRIGATÓRIAS

Antes de implementar blocos críticos, consultar documentação oficial atual correspondente a:

- Android Jetpack Media3;
- Android `MediaCodec`;
- Android `MediaExtractor`;
- Android `AudioEffect`;
- Android `Equalizer`;
- Android `BassBoost`;
- Android `LoudnessEnhancer`;
- Android `DynamicsProcessing`;
- Android WorkManager;
- Android Room;
- Android DataStore;
- Android TextToSpeech;
- Google AI Edge LiteRT;
- ITU-R BS.1770-5;
- EBU R128.

Não copiar implementação de blogs aleatórios quando houver especificação oficial.

---

# 64. PONTO IMPORTANTE SOBRE LUFS

EBU R128 usa -23 LUFS em contexto broadcast.

Isso NÃO significa que o player deve normalizar música pessoal obrigatoriamente para -23 LUFS.

Criar targets específicos do aplicativo após testes auditivos.

Exemplos conceituais, não valores finais:

- confortável;
- forte;
- álbum;
- máximo seguro.

O cálculo deve continuar tecnicamente baseado em loudness/true peak correto.

---

# 65. PONTO IMPORTANTE SOBRE AUTOEQ

AutoEQ não é “deixar tudo plano”.

Música masterizada possui intenção artística.

Portanto:

- correções pequenas;
- usuário controla força;
- off simples;
- nunca aplicar silenciosamente após atualização.

---

# 66. PONTO IMPORTANTE SOBRE IA

O diferencial do app não será colocar “IA” em todos os botões.

O diferencial será:

```text
biblioteca local
+ análise técnica
+ contexto editorial
+ histórico
+ recomendação
+ processamento de áudio
+ experiência offline
```

Usar ML somente quando melhora resultado.

---

# 67. UX DE PRIMEIRA EXECUÇÃO

Após atualização com Intelligence Engine:

não iniciar análise pesada imediatamente.

Mostrar:

```text
Tornar minha biblioteca inteligente

O FX pode analisar suas músicas localmente para:
• equilibrar volumes;
• encontrar músicas semelhantes;
• criar sessões inteligentes;
• detectar duplicatas;
• construir seu universo musical.

A análise acontece no aparelho.
Nenhum áudio é enviado para a Internet.

[Analisar quando carregando]
[Agora não]
```

O player continua funcional se usuário escolher “Agora não”.

---

# 68. PROGRESSO

Tela:

```text
Sonic DNA

2.138 / 3.664 analisadas
58%

Prontas          2.138
Na fila          1.511
Erros               15

[pausar]
```

Tocar em erros mostra razão.

---

# 69. PRIORIDADE DE DESENVOLVIMENTO

Se o agente tiver que escolher entre escopo e qualidade:

priorizar:

1. Sonic DNA robusto;
2. SmartGain excelente;
3. Flow excelente;
4. histórico;
5. AutoEQ;
6. demais.

Um Sonic DNA ruim contamina todas as outras features.

---

# 70. RESULTADO FINAL ESPERADO

Ao concluir todas as fases, o aplicativo deve se comportar como uma plataforma musical local inteligente.

Fluxo esperado:

1. usuário adiciona música;
2. faixa aparece e toca imediatamente;
3. identidade estável é mantida;
4. editorial é associado;
5. Sonic DNA é calculado em background;
6. SmartGain passa a conhecer a faixa;
7. AutoEQ pode sugerir correção;
8. FX Flow entende sua relação com as demais;
9. histórico aprende preferências;
10. semantic search passa a encontrá-la por intenção;
11. Library Doctor avalia qualidade;
12. Time Machine registra relação histórica;
13. Musical Universe reposiciona o grafo;
14. FX Radio pode contextualizá-la;
15. tudo essencial continua disponível offline.

---

# 71. PRIMEIRA EXECUÇÃO DESTE DOCUMENTO PELO AGENTE

O agente não deve começar alterando dezenas de arquivos.

Executar exatamente este macrofluxo:

## Passo A — auditoria

- localizar arquitetura;
- localizar Player/ExoPlayer;
- localizar MediaSessionService;
- localizar AudioEffect controller;
- localizar Room databases;
- localizar track identity;
- localizar DataStore;
- localizar WorkManager;
- localizar telas Compose;
- localizar testes.

## Passo B — baseline

- build;
- unit tests;
- lint;
- APK;
- ADB se disponível.

## Passo C — produzir plano real

Criar:

`docs/intelligence/ARCHITECTURE.md`

com classes reais e arquivos reais.

## Passo D — implementar somente infraestrutura

Criar:

- intelligence DB;
- entities;
- DAOs;
- repository;
- scheduler;
- flags.

## Passo E — build novamente

Somente então iniciar Sonic DNA.

---

# 72. CONDIÇÃO DE PARADA

Se durante uma fase aparecer regressão em playback:

- parar a expansão daquela feature;
- reproduzir bug;
- criar teste;
- corrigir;
- somente depois continuar.

Não acumular dívida de regressão.

---

# 73. DEFINIÇÃO DE “ÚNICO E ATRAENTE”

O aplicativo será considerado realmente diferenciado quando o usuário perceber simultaneamente:

### Qualidade sonora

- EQ;
- SmartGain;
- AutoEQ;
- transições.

### Inteligência

- Sonic DNA;
- Flow;
- semantic search.

### Conhecimento

- editorial;
- FX Radio.

### Memória

- Time Machine.

### Organização

- Library Doctor.

### Descoberta visual

- Musical Universe.

Essas áreas devem compartilhar dados e experiência.

---

# 74. ENTREGA FINAL DO AGENTE

Ao final, fornecer:

1. resumo executivo;
2. features concluídas;
3. features parcialmente concluídas;
4. classes novas;
5. migrations;
6. dependências adicionadas;
7. licenças;
8. testes executados;
9. resultado do lint;
10. resultado do build;
11. APK gerado;
12. resultado ADB;
13. resultado em modo avião;
14. benchmarks;
15. limitações reais;
16. próximos passos.

Nunca afirmar que algo foi testado se não foi.

---

# 75. ORDEM FINAL DE PRIORIDADE

```text
P0  — preservar playback
P1  — infraestrutura Intelligence
P2  — Sonic DNA
P3  — SmartGain
P4  — AutoEQ
P5  — histórico
P6  — FX Flow
P7  — Smart Transition
P8  — Library Doctor
P9  — Time Machine
P10 — semantic search
P11 — FX Radio
P12 — Musical Universe
```

---

# 76. INSTRUÇÃO FINAL AO CODEX

Faça a implementação como engenheiro responsável pelo produto, não como gerador de código.

Estude primeiro.

Preserve o que funciona.

Não remova para simplificar.

Não fabrique dados.

Não introduza dependência de nuvem.

Não transforme processamento offline em serviço remoto.

Não misture inteligência derivada ao banco editorial sem necessidade.

Use `trackKey` como elo estável.

Faça DSP tecnicamente verificável.

Use ML local somente onde agregar valor.

Faça as features compartilharem uma única camada de inteligência.

Compile e teste depois de cada fase.

Valide em aparelho físico sempre que estiver disponível.

O objetivo final não é possuir uma lista de features. O objetivo é que todas elas funcionem juntas como partes coerentes de um único sistema musical inteligente.
