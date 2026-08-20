# Registro de validação

Última execução local: 20/08/2026.

## Android

Comando:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Resultado:

- 63 testes JVM;
- 0 falhas, 0 erros e 0 ignorados;
- lint: 0 erros, 12 avisos e 1 hint;
- `assembleDebug`: aprovado;
- APK: `app/build/outputs/apk/debug/app-debug.apk`;
- tamanho: 26.895.680 bytes;
- SHA-256: `5E0129B897CEE521BE89E4845F27948246024007653929032BA152565D9016EC`.

Os avisos de lint não bloqueiam o build. Eles devem continuar visíveis e ser
revisados antes de uma distribuição de produção.

## Ferramentas Python

Comando:

```powershell
.\.venv\Scripts\python.exe -m unittest -v
```

Resultado:

- 18 testes;
- 0 falhas e 0 erros;
- cobertura funcional de normalização, identidade de músicas, escala das dez
  playlists, seleção de candidatos do Drive, nomes compatíveis, formatos,
  reparo/conversão e validade dos relatórios de playback.

## Validação física existente

As provas realizadas em aparelho Android 16 estão registradas em
[intelligence/IMPLEMENTATION_STATUS.md](intelligence/IMPLEMENTATION_STATUS.md).
O relatório cobre reprodução com tela apagada, modo avião, MediaSession,
Bluetooth/comandos remotos, FFT real, TTS `pt-BR`, banco Room, Sonic DNA e
Library Doctor.

Essa prova física é anterior à validação local acima. Mudanças futuras em
`MusicService`, permissões, áudio, efeitos ou ciclo de vida devem repetir a
matriz no dispositivo antes de um release.
