# Desenvolvimento do FX Player

## Preparação do ambiente

### Android

- Android Studio com SDK/API 36;
- JDK 17 ou o runtime integrado do Android Studio;
- Android SDK Platform Tools/ADB;
- aparelho API 26+ ou emulador.

No Windows:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug
```

O projeto usa Gradle Wrapper. Não é necessário instalar Gradle globalmente.

### Ferramentas de áudio

- Python 3.12;
- FFmpeg/ffprobe acessível pelo `PATH`;
- dependências de `requirements.txt`.

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r .\requirements.txt
ffmpeg -version
ffprobe -version
adb version
```

## Estrutura do repositório

```text
app/
  schemas/                    schemas Room exportados pelo KSP
  src/main/
    assets/                   imagens e catálogos distribuíveis
    java/.../
      audio/                  decoder PCM e DSP
      data/                   MediaStore, stores, Room e provedores
      intelligence/           algoritmos de análise/recomendação
      playback/               MediaSession, ExoPlayer e efeitos
      ui/                     Compose
      worker/                 WorkManager
    res/                      manifesto visual e recursos Android
docs/                         documentação funcional e técnica
tools/import_local_music.py   importador de pastas locais
gdrive_music_sync.py          sincronização somente leitura do Drive
generate_editorial_catalog.ps1
features.md                   especificação detalhada de inteligência
```

Diretórios como `NOVOS/`, `audiofiles/`, `android_audiofiles/`, `reports/` e
`rejected/` são dados locais e não pertencem ao repositório.

## Build e validação

### Verificação local completa

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\.venv\Scripts\python.exe -m unittest -v
```

Saídas importantes:

- APK: `app/build/outputs/apk/debug/app-debug.apk`;
- relatório de testes: `app/build/reports/tests/testDebugUnitTest/`;
- relatório lint: `app/build/reports/lint-results-debug.html`;
- schemas Room: `app/schemas/`.

Não altere ou remova um schema Room já publicado. Uma mudança de entidade deve
incrementar a versão do banco, fornecer a estratégia de migração e gerar o novo
schema.

### Testes instrumentados

Com um aparelho autorizado:

```powershell
adb devices
.\gradlew.bat :app:connectedDebugAndroidTest
```

Os testes instrumentados cobrem Room, letras, playlists curadas, voz TTS e
reprodução física de arquivos selecionados. Testes de efeito/volume continuam
dependentes do hardware e devem ser acompanhados por inspeção de áudio e estado
da MediaSession.

### Instalação manual

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.example.fxmusicplayer/.MainActivity
```

Para preservar dados, use `-r`. Uma desinstalação remove bancos, favoritos,
playlists, capas, letras e preferências privadas.

## Fluxo Android

### Biblioteca

1. `MainActivity` obtém a permissão adequada à versão do Android.
2. `MusicRepository` consulta `MediaStore.Audio.Media` fora da thread principal.
3. `InventoryCatalog` completa metadados conhecidos quando necessário.
4. `MusicViewModel` publica `LibraryUiState`.
5. `MusicPlayerApp` agrupa e pesquisa em memória.

Ao modificar a consulta do MediaStore, teste:

- Android 12 ou anterior (`READ_EXTERNAL_STORAGE`);
- Android 13+ (`READ_MEDIA_AUDIO`);
- nomes Unicode e caminhos longos;
- IDs removidos após nova varredura;
- biblioteca sem inventário embarcado.

### Playback

Preserve estas invariantes:

- uma única instância de ExoPlayer;
- uma única MediaSession;
- efeitos anexados somente ao `audioSessionId` atual;
- ausência de alteração de volume pela política de tela/energia;
- comandos remotos válidos com Activity fechada;
- liberação de efeitos, Visualizer e WakeLock no ciclo correto.

Mudanças no `MusicService` exigem pelo menos teste unitário relacionado, build,
reprodução local, tela apagada e play/pause/próxima via ADB ou dispositivo
Bluetooth.

### Efeitos

`AudioEffectSettings` define cinco controles lógicos. `AudioCurve` interpola os
valores nas frequências realmente oferecidas pelo equalizador do dispositivo.
Sempre normalize limites antes de persistir ou enviar um `Bundle`.

Não trate a disponibilidade de `Equalizer`, `BassBoost`, `LoudnessEnhancer` ou
`Visualizer` como obrigatória: implementações OEM podem lançar exceções ou
oferecer quantidades diferentes de bandas.

## FX Intelligence

As tabelas derivadas ficam em um banco separado. Toda tarefa deve:

- ser idempotente por `trackKey` e versão de algoritmo;
- processar PCM em streaming;
- observar cancelamento;
- persistir progresso em intervalos limitados;
- respeitar playback, bateria e estado térmico;
- registrar `UNSUPPORTED`/`ERROR` por faixa sem interromper o lote;
- não tocar em favoritos, playlists, editorial ou arquivos de áudio.

Para detalhes e critérios físicos, consulte:

- [Arquitetura do FX Intelligence](intelligence/ARCHITECTURE.md);
- [Status de implementação](intelligence/IMPLEMENTATION_STATUS.md);
- [Especificação completa](../features.md).

## Letras e serviços externos

O fluxo de letras deve manter esta separação:

- LRCLIB é o provedor do texto/LRC;
- DeepSeek é apenas um normalizador opcional de metadados;
- correspondências abaixo do score mínimo não são salvas como letra válida;
- falhas transitórias usam retry curto;
- “não encontrado” usa cache negativo mais longo;
- uma entrada pronta continua funcionando sem rede.

Nunca grave uma chave real em código, recurso XML, teste, log ou fixture. O
aplicativo usa `DeepSeekApiKeyStore` e Android Keystore.

## Google Drive

O APK atual não contém credenciais nem acessa diretamente o Drive. A integração
é uma ferramenta de desenvolvimento executada no computador.

### Configuração

Crie ou aponte para um cliente OAuth instalado e mantenha os arquivos fora do
repositório:

```powershell
$env:FX_MUSIC_CREDENTIALS='C:\segredos\fx-player\credentials.json'
$env:FX_MUSIC_TOKEN='C:\segredos\fx-player\token.json'
$env:FX_MUSIC_DRIVE_FOLDER_ID='<ID_DA_PASTA>'
```

Não copie token de usuário para o APK. Um futuro acesso direto no Android deve
usar um cliente OAuth Android próprio, vinculado ao application ID e ao
certificado de assinatura.

### Comandos

```powershell
$python='.\.venv\Scripts\python.exe'
& $python .\gdrive_music_sync.py plan
& $python .\gdrive_music_sync.py download --limit 1
& $python .\gdrive_music_sync.py validate --limit 1
& $python .\gdrive_music_sync.py playback-test --seconds 12 --workers 8
& $python .\gdrive_music_sync.py full-playback-test --workers 8
& $python .\gdrive_music_sync.py prepare-android --workers 4
& $python .\gdrive_music_sync.py inventory --workers 8
& $python .\gdrive_music_sync.py push
& $python .\gdrive_music_sync.py scan-media
```

Comece com `--limit 1`. O script não move, renomeia ou exclui o original no
Drive. Downloads usam `.part`; tamanho e MD5 são conferidos antes da promoção.

Arquivos com tamanho correto, mas sem áudio decodificável, são preservados em
`rejected/`. Conteúdo protegido por DRM pode ser diagnosticado, mas não deve ser
contornado.

## Importação local

O importador espera, por padrão, `NOVOS/` e escreve relatórios em
`reports/local-import/`.

```powershell
$python='.\.venv\Scripts\python.exe'
& $python .\tools\import_local_music.py inventory --workers 10
& $python .\tools\import_local_music.py playback-test --seconds 12 --workers 10
& $python .\tools\import_local_music.py prepare-android
& $python .\tools\import_local_music.py playlists --tracks 120
& $python .\tools\import_local_music.py app-inventory
& $python .\tools\import_local_music.py push --serial <SERIAL>
& $python .\tools\import_local_music.py scan-media --serial <SERIAL>
```

Princípios do importador:

- origem imutável;
- caminho longo do Windows tratado explicitamente;
- teste real por decodificação, não apenas extensão;
- cópia reparada/convertida separada;
- hierarquia preservada no Android;
- envio bloqueado quando a validação obrigatória não passou.

`playlists` gera o asset versionável `curated_playlists.json`. Antes de atualizar
esse catálogo, confira se ele não contém caminhos, IDs, hashes ou outros dados
privados; o asset deve conter somente os descritores necessários à resolução no
aparelho.

## Catálogo editorial

Depois de atualizar músicas dos artistas cobertos:

```powershell
.\generate_editorial_catalog.ps1
```

O catálogo completo gerado localmente não é versionado porque relaciona nomes,
caminhos e IDs da biblioteca. Imagens distribuídas devem manter fonte, autor e
licença no catálogo/gerador.

## Dados sensíveis e arquivos gerados

Nunca adicionar ao Git:

- `credentials.json`, `token.json`, `client_secret*.json`;
- `.env` com valores reais;
- biblioteca de áudio ou cópias preparadas;
- inventários com IDs do Drive, hashes ou caminhos pessoais;
- relatórios de validação locais;
- keystores de assinatura;
- `local.properties`.

Antes de um commit:

```powershell
git status --short
git diff --check
git diff --cached --name-only
git grep -n -I -E 'AIza|sk-[A-Za-z0-9]|refresh_token|client_secret' -- ':!*.md'
```

Revise manualmente qualquer resultado; nomes de campos em código e exemplos
documentais são esperados, valores reais não.

## Checklist de entrega

1. `git status` sem arquivos privados ou binários inesperados.
2. Testes JVM aprovados.
3. Lint aprovado.
4. APK debug compilado.
5. Schemas Room atualizados quando aplicável.
6. Reprodução, anterior/próxima, shuffle e repeat testados.
7. Tela apagada e comando remoto testados após mudanças de playback.
8. Modo avião testado para funcionalidades declaradas offline.
9. Documentação e matriz de funcionalidades atualizadas.
10. Para release: trocar o application ID provisório, configurar assinatura,
    habilitar minificação/testá-la e revisar política de privacidade/permissões.
