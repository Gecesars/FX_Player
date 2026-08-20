# FX Intelligence — baseline

Data: 2026-08-18

## Código e ambiente

- Commit inicial: `90cbe98b6c5d5e3dc35e76f2995a85033d220c71`
- Branch: `main`
- Android Gradle Plugin: 9.1.1
- Kotlin: 2.2.10
- Media3: 1.10.1
- Room: 2.8.4
- WorkManager: 2.11.2
- DataStore: 1.2.1
- Java usado no baseline: runtime 21 do Android Studio

## Validação antes da Intelligence Engine

- `testDebugUnitTest`: 17 testes, 0 falhas.
- `lintDebug`: sucesso.
- `assembleDebug`: sucesso.
- APK: `app/build/outputs/apk/debug/app-debug.apk`.
- Tamanho: 24.925.690 bytes.
- SHA-256: `0CCB5D6906258473228FE4D4A8565A5D4B59EB7CF0F9CC576A74BA2A10EF203A`.

## Aparelho físico

- Modelo reportado: `25080RABDG`.
- Android: 16 / API 36.
- Instalação com preservação de dados: sucesso.
- Inicialização fria da `MainActivity`: sucesso, 2.863 ms reportados pelo ActivityManager.
- Processo iniciado: sucesso.
- Exceção fatal associada ao pacote após a abertura: nenhuma observada.

Esse registro é anterior às features 2–10 e serve para detectar regressões.
