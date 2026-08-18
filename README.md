# FX Music Player + Google Drive -> musica local -> Android

Este repositorio contem dois componentes integrados:

- `app/`: player Android offline-first em Kotlin, Jetpack Compose e Media3.
- `gdrive_music_sync.py`: sincronizacao verificavel do Google Drive para o
  catalogo de audio do Android.

## Player Android

O aplicativo le o `MediaStore` local e nao depende de rede. A biblioteca pode
ser pesquisada e organizada por faixa, artista/banda, album, estilo, formato,
pasta e favoritos. A reproducao fica em um `MediaSessionService`, com fila,
aleatorio, repeticao, notificacao, Bluetooth e continuidade com a tela apagada.

Para compilar fora do Android Studio:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

O APK de desenvolvimento e gerado em
`app/build/outputs/apk/debug/app-debug.apk`.

## Catálogo editorial offline

O player associa curiosidades e imagens às faixas dos Engenheiros do Hawaii,
Legião Urbana e Capital Inicial. O inventário completo fica em
`app/src/main/assets/editorial/music_context_catalog.json`; ele registra cada
arquivo original, o alvo Android, álbum, formato, estado de reprodução/DRM,
texto, fonte, imagem e licença. Os arquivos reproduzíveis são indexados pelo
nome exato usado no `MediaStore`.

Esse catálogo é gerado localmente e não é versionado, pois contém IDs do Drive,
caminhos e nomes da biblioteca pessoal. As imagens editoriais licenciadas e o
script reprodutível permanecem no repositório.

Para atualizar o catálogo depois de uma nova sincronização:

```powershell
.\generate_editorial_catalog.ps1
```

O gerador examina também as capas embutidas com `ffprobe`. Quando há uma capa
no próprio áudio, o player a prioriza; caso contrário, usa uma imagem offline
inventariada em `app/src/main/assets/editorial/images/`. As fotos externas são
do Wikimedia Commons e seus créditos, páginas de origem e licenças ficam no
próprio JSON. Os pequenos textos usam fontes editoriais ou páginas oficiais,
também registradas por item.

## Sincronizacao das musicas

Fluxo somente leitura no Google Drive:

1. Percorre recursivamente a pasta `Musica` do Drive e seleciona extensoes de
   audio conhecidas. O filtro nao confia no MIME porque este Drive contem
   binarios `.hgt` e `.reg` incorretamente marcados como audio.
2. Normaliza nomes incompativeis com Windows/Android e resolve colisoes.
3. Baixa em `audiofiles/` usando arquivo temporario `.part`.
4. Confere tamanho e MD5 informado pelo Drive.
5. Usa `ffprobe` para confirmar que existe um fluxo de audio com duracao valida.
6. Decodifica primeiro 12 segundos e depois a faixa inteira, detectando DRM e
   corrupcao que apareca apenas no meio/fim do arquivo.
7. Converte codecs sem suporte garantido (como WMA) e repara MP3 parcialmente
   danificado para AAC/M4A dentro de `android_audiofiles/`, sem alterar nem
   excluir o original. Toda saida e novamente decodificada ate o fim.
8. Gera `audio-inventory.json` e o catalogo compacto embarcado no aplicativo.
9. Envia por ADB para `/sdcard/Music/GoogleDrive`.
10. Confere tamanho e MD5 no Android e solicita a indexacao ao MediaScanner.

Credenciais, token e ID da pasta do Drive são fornecidos por argumentos ou
pelas variáveis `FX_MUSIC_CREDENTIALS`, `FX_MUSIC_TOKEN` e
`FX_MUSIC_DRIVE_FOLDER_ID`. Esses dados são ignorados pelo Git. O programa não
move, renomeia ou exclui nada no Google Drive.

## Ambiente

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r .\requirements.txt
```

## Uso

```powershell
cd <diretorio-do-projeto>
$env:FX_MUSIC_CREDENTIALS = "C:\caminho\credentials.json"
$env:FX_MUSIC_TOKEN = "C:\caminho\token.json"
$env:FX_MUSIC_DRIVE_FOLDER_ID = "ID_DA_PASTA"
.\.venv\Scripts\python.exe -m unittest -v
.\.venv\Scripts\python.exe .\gdrive_music_sync.py plan
.\.venv\Scripts\python.exe .\gdrive_music_sync.py download --limit 1
.\.venv\Scripts\python.exe .\gdrive_music_sync.py validate --limit 1
.\.venv\Scripts\python.exe .\gdrive_music_sync.py download --workers 4
.\.venv\Scripts\python.exe .\gdrive_music_sync.py validate
.\.venv\Scripts\python.exe .\gdrive_music_sync.py playback-test --seconds 12 --workers 8
.\.venv\Scripts\python.exe .\gdrive_music_sync.py full-playback-test --workers 8
.\.venv\Scripts\python.exe .\gdrive_music_sync.py prepare-android --workers 4
.\.venv\Scripts\python.exe .\gdrive_music_sync.py inventory --workers 8
.\.venv\Scripts\python.exe .\gdrive_music_sync.py quarantine
.\.venv\Scripts\python.exe .\gdrive_music_sync.py push
.\.venv\Scripts\python.exe .\gdrive_music_sync.py scan-media
```

O arquivo `manifest.json` registra o ID no Drive, nome original, nome local,
checksums, duracao, codec, conversao Android e estado da copia remota. Operacoes
interrompidas podem ser executadas novamente; arquivos ja validados ou
convertidos sao reaproveitados.

`playback-test` decodifica os primeiros 12 segundos de cada arquivo, registra o
resultado associado ao MD5 e gera `playback-test-report.json`. O envio por ADB
recusa arquivos ainda nao testados e preserva, sem enviar, os que falharam na
reproducao.

`full-playback-test` percorre cada faixa ate o fim e gera
`full-playback-test-report.json`. `inventory` identifica extensao, conteiner,
codec, taxa de amostragem, canais, bitrate, tags, duplicatas, resultado dos
testes e estrategia Android. O inventario completo fica em
`audio-inventory.json`; a versao compacta em
`app/src/main/assets/library_inventory.json` e usada pelo player como fallback
de metadados do MediaStore. Ambos são gerados localmente e ignorados pelo Git
por conterem hashes, IDs e caminhos da biblioteca pessoal.

Arquivos que correspondem ao tamanho/MD5 do Drive, mas nao contem audio
decodificavel, sao preservados em `rejected/` e nao sao enviados ao telefone.
