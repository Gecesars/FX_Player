# FX Player

Player Android offline-first para bibliotecas musicais grandes. O aplicativo
indexa o áudio disponível no `MediaStore`, organiza a coleção, mantém a
reprodução em segundo plano e oferece efeitos, letras, capas e inteligência
musical com cache local.

O projeto também inclui ferramentas de computador para validar coleções,
sincronizar arquivos do Google Drive e preparar formatos compatíveis com o
Android sem alterar os arquivos de origem.

## Principais recursos

- biblioteca por faixas, artistas e bandas, álbuns, estilos, formatos e pastas;
- busca normalizada por título, artista, álbum, gênero, nome do arquivo e pasta;
- tela inicial densa com reprodução atual, mais tocadas, recentes, playlists e
  acessos rápidos;
- favoritos e playlists persistentes, incluindo dez seleções de rock com 120
  faixas cada;
- filas completas, reprodução aleatória, repetir lista e repetir faixa;
- reprodução por `MediaSessionService`, notificação de mídia, tela apagada,
  Bluetooth, relógios, fones e Android Auto;
- retomada da última faixa e persistência dos modos de reprodução;
- equalizador de cinco bandas, reforço de graves, realce de agudos,
  pré-amplificação e presets persistentes;
- analisador de espectro com 64 bandas e dez efeitos visuais;
- letras simples ou LRC sincronizadas, salvas localmente após a primeira busca;
- capas incorporadas ou obtidas do MusicBrainz/Cover Art Archive, com cache;
- catálogo editorial com curiosidades e imagens licenciadas;
- FX Intelligence: Sonic DNA, SmartGain, AutoEQ, FX Flow, transições,
  busca semântica local, FX Rádio, Time Machine e Library Doctor;
- política de economia que suspende FFT e análises dispensáveis sem reduzir o
  volume ou interromper o áudio.

## Funcionamento offline

A leitura da biblioteca, a busca, as playlists, os favoritos, a reprodução, o
equalizador, o histórico e os dados já armazenados funcionam sem internet.
Capas, curiosidades e letras que ainda não estejam no cache precisam de rede na
primeira consulta; depois ficam disponíveis localmente. A chave opcional do
DeepSeek é usada apenas para normalizar metadados difíceis durante a busca de
letras — o modelo não cria nem devolve letras.

## Documentação

- [Guia do usuário](docs/USER_GUIDE.md)
- [Arquitetura e fluxos de dados](docs/ARCHITECTURE.md)
- [Desenvolvimento, testes e importação](docs/DEVELOPMENT.md)
- [Matriz de funcionalidades e limitações](docs/FEATURE_MATRIX.md)
- [Registro de build e testes](docs/VALIDATION.md)
- [Especificação da plataforma de inteligência](features.md)
- [Arquitetura do FX Intelligence](docs/intelligence/ARCHITECTURE.md)
- [Relatório de implementação e validação física](docs/intelligence/IMPLEMENTATION_STATUS.md)
- [Baseline anterior ao FX Intelligence](docs/intelligence/BASELINE.md)

## Stack e requisitos

- Kotlin 2.2.10 e Java 17;
- Jetpack Compose/Material 3;
- Android Media3/ExoPlayer 1.10.1;
- Room 2.8.4, DataStore 1.2.1 e WorkManager 2.11.2;
- Android mínimo 8.0 (API 26), alvo API 36;
- Android Studio com JDK integrado ou JDK compatível;
- Python 3.12, `ffmpeg`/`ffprobe` e ADB para os fluxos de importação.

## Compilação rápida

No Windows, a partir da raiz do projeto:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

O APK é criado em `app/build/outputs/apk/debug/app-debug.apk`. Para instalar em
um aparelho autorizado por depuração USB:

```powershell
adb devices
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Na primeira abertura, conceda acesso aos arquivos de áudio. A permissão de
notificações mantém os controles visíveis; `RECORD_AUDIO` é solicitada apenas
quando o visualizador de espectro é aberto e serve para capturar a sessão de
áudio do próprio player.

## Sincronização do Google Drive

`gdrive_music_sync.py` executa um fluxo somente leitura no Drive:

1. inventaria recursivamente a pasta configurada;
2. normaliza nomes incompatíveis e resolve colisões;
3. baixa usando arquivos temporários;
4. confere tamanho e MD5;
5. valida o fluxo com `ffprobe`;
6. decodifica 12 segundos e, opcionalmente, a faixa inteira;
7. prepara cópias Android de formatos problemáticos sem alterar o original;
8. gera inventários locais;
9. envia somente faixas aprovadas para o aparelho;
10. verifica a cópia e solicita a indexação ao `MediaScanner`.

Credenciais, token e ID da pasta são fornecidos por argumentos ou pelas
variáveis `FX_MUSIC_CREDENTIALS`, `FX_MUSIC_TOKEN` e
`FX_MUSIC_DRIVE_FOLDER_ID`. Esses valores, os inventários privados e os
arquivos de áudio são ignorados pelo Git.

Exemplo seguro:

```powershell
$env:FX_MUSIC_CREDENTIALS='C:\segredos\fx-player\credentials.json'
$env:FX_MUSIC_TOKEN='C:\segredos\fx-player\token.json'
$env:FX_MUSIC_DRIVE_FOLDER_ID='<ID_DA_PASTA>'
.\.venv\Scripts\python.exe .\gdrive_music_sync.py plan
.\.venv\Scripts\python.exe .\gdrive_music_sync.py download --workers 4
.\.venv\Scripts\python.exe .\gdrive_music_sync.py playback-test --seconds 12 --workers 8
.\.venv\Scripts\python.exe .\gdrive_music_sync.py push
```

## Importação de pastas locais

`tools/import_local_music.py` processa coleções em `NOVOS/` preservando os
originais e a hierarquia. O fluxo suporta caminhos longos do Windows,
inventaria codecs/tags, faz a prova real de 12 segundos, prepara cópias
compatíveis quando necessário e envia para
`/sdcard/Music/FXMusicPlayer/NOVOS`.

```powershell
python .\tools\import_local_music.py inventory --workers 10
python .\tools\import_local_music.py playback-test --seconds 12 --workers 10
python .\tools\import_local_music.py prepare-android
python .\tools\import_local_music.py playlists --tracks 120
python .\tools\import_local_music.py app-inventory
python .\tools\import_local_music.py push --serial <SERIAL>
python .\tools\import_local_music.py scan-media --serial <SERIAL>
```

Os relatórios são gravados em `reports/` e não são versionados porque podem
conter caminhos, hashes e metadados da biblioteca pessoal.

## Segurança e privacidade

- nunca versione `credentials.json`, `token.json`, chaves de API ou arquivos de
  música;
- não coloque tokens OAuth dentro do APK;
- a análise Sonic DNA processa PCM em streaming e não grava o áudio decodificado;
- o histórico e as preferências ficam no aparelho;
- o Library Doctor apenas diagnostica: não apaga, converte ou renomeia músicas;
- o acesso completo ao Drive deve ser usado apenas quando a sincronização total
  realmente exigir esse escopo.

Consulte [Desenvolvimento](docs/DEVELOPMENT.md) para os comandos completos,
estrutura do repositório, arquivos gerados e checklist de entrega.
