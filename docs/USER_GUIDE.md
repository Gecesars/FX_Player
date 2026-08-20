# Guia do usuário do FX Player

## Primeira execução

1. Abra o FX Player pelo ícone ou pelo atalho fixado na tela inicial.
2. Conceda acesso aos arquivos de áudio. Sem essa permissão o Android não
   permite que o aplicativo leia o `MediaStore`.
3. Conceda notificações para manter os controles de mídia visíveis.
4. Aguarde a primeira indexação. Bibliotecas com milhares de faixas podem levar
   alguns instantes para aparecer completamente.

A permissão de microfone/`RECORD_AUDIO` não é usada para gravar o ambiente. Ela
é solicitada somente ao abrir o espectro e permite que o Android exponha a FFT
da sessão de áudio do próprio player. Negá-la afeta apenas o visualizador.

## Tela inicial

A página Início reúne os caminhos mais usados:

- **Tocar tudo** inicia a biblioteca na ordem atual;
- **Aleatório** cria a fila e habilita shuffle;
- o cartão da faixa atual oferece anterior, play/pause, próxima, aleatório,
  repetição, equalizador e tela completa;
- **Mais tocadas** e **Tocadas recentemente** usam apenas o histórico local;
- **Playlists** abre ou reproduz diretamente uma seleção;
- **Artistas em destaque** e sugestões de busca aceleram a navegação;
- **Adicionar atalho** solicita ao launcher um ícone de acesso rápido à busca.

O controle de repetição percorre três estados: sem repetição, repetir lista e
repetir faixa.

## Navegação da biblioteca

O menu lateral contém:

- **Faixas**: lista completa;
- **Artistas e bandas**: agrupamento pelo artista;
- **Álbuns**: agrupamento por álbum;
- **Estilos**: agrupamento pelo gênero informado no arquivo/inventário;
- **Formatos**: extensão ou contêiner;
- **Pastas**: diretório relativo no aparelho;
- **Playlists**: listas pessoais e seleções importadas;
- **Favoritas**: faixas marcadas;
- **Inteligência**: análise, recomendações, histórico e diagnóstico.

Cada agrupamento mostra quantidade e duração. Quando há imagem disponível, a
lista usa capa incorporada ou a miniatura salva localmente.

## Busca

Digite no campo superior. A busca ignora diferenças de maiúsculas, acentos e
parte da pontuação e considera:

- título;
- artista/banda;
- álbum;
- estilo;
- formato;
- nome do arquivo;
- pasta.

Na área Inteligência, consultas como “rock calmo”, “mais energéticas”, “anos
90”, “favoritas”, “não ouvidas” e “parecidas” podem usar metadados, histórico e
Sonic DNA disponíveis no aparelho.

## Reprodução e fila

Toque em uma faixa para criar uma fila a partir da lista visível. Na tela de
reprodução:

- arraste a barra de progresso para avançar ou voltar;
- use anterior, play/pause e próxima;
- habilite **Aleatório**;
- selecione **Repetir lista** ou **Repetir faixa**;
- abra **Equalizador**, **Espectro** ou **Letra**;
- toque no coração para favoritar.

A notificação e a tela bloqueada oferecem os comandos publicados pelo Android.
Fones, relógios, controles Bluetooth e Android Auto podem executar os mesmos
comandos quando forem compatíveis.

### Tela apagada e economia

Desligar ou bloquear a tela não reduz o volume. A reprodução e a MediaSession
continuam; visualizações e análises dispensáveis são suspensas para economizar
CPU e bateria.

Se o sistema encerrar o serviço, um novo comando Play pode reconstruir a última
faixa e uma janela da fila. A posição é persistida periodicamente.

## Favoritos e playlists

O coração adiciona ou remove a faixa de **Favoritas**. Ao lado de cada faixa, o
ícone de playlist abre duas opções:

- escolher uma playlist existente;
- informar um novo nome e salvar a faixa nela.

Nomes vazios não são aceitos e nomes iguais reutilizam a mesma lista. As
playlists ficam no armazenamento privado do aplicativo.

O catálogo distribuído contém dez listas graduais de rock, cada uma com 120
faixas quando todas as correspondências existem no aparelho:

1. Rock pesado para malhar;
2. Metal clássico e riffs;
3. Punk rock em alta rotação;
4. Hard rock e clássicos elétricos;
5. Rock alternativo e grunge;
6. Rock moderno e pós-grunge;
7. Rock nacional energia;
8. Rock melódico e de arena;
9. Baladas do rock;
10. Soft rock músicas tranquilas.

Uma entrada cuja música ainda não esteja no `MediaStore` é simplesmente
ignorada até uma sincronização futura.

## Equalizador e volume

O equalizador controla cinco regiões:

- 60 Hz — subgrave/grave;
- 230 Hz — grave e corpo;
- 910 Hz — médios;
- 3,6 kHz — presença e definição;
- 14 kHz — brilho/agudos.

Presets: Plano, Reforço de graves, Realce de agudos, Voz, Rock e Personalizado.
Também há BassBoost e pré-amplificação de até +12 dB quando o dispositivo oferece
os efeitos Android correspondentes.

As configurações são persistidas. Como o suporte é fornecido pelo fabricante,
alguns aparelhos podem não disponibilizar todas as bandas ou efeitos.

> Atenção: pré-amplificação elevada pode produzir clipping, distorção e níveis
> auditivos perigosos. Comece em valores baixos e ajuste com o volume físico
> reduzido.

## Espectro psicodélico

Abra **Espectro** na tela da faixa e conceda a permissão quando solicitada. Há
64 bandas e dez visualizações:

- Aurora;
- Prisma;
- Neon;
- Galáxia;
- Plasma;
- Túnel;
- Mandala;
- Laser;
- Chamas;
- Oceano.

O visualizador mede apenas a sessão do FX Player, não grava áudio e é desligado
assim que a tela deixa de estar ativa.

## Capas e curiosidades

O aplicativo procura primeiro uma capa incorporada ao arquivo. Quando ela não
existe e há rede, pesquisa MusicBrainz/Cover Art Archive e usa Wikimedia como
fallback editorial controlado. A imagem baixada fica salva no aparelho.

Para Engenheiros do Hawaii, Legião Urbana e Capital Inicial, o catálogo
editorial pode apresentar fatos sobre música, álbum ou artista e uma imagem com
fonte/licença inventariada. Conteúdo ainda ausente pode ser buscado em segundo
plano e armazenado para as próximas reproduções.

## Letras

Abra **Letra** enquanto uma faixa toca. O fluxo é:

1. consultar `lyrics.db` no aparelho;
2. pesquisar título, artista, álbum e duração no LRCLIB;
3. se configurado e a busca falhar, pedir ao DeepSeek somente aliases melhores;
4. validar a correspondência e salvar o resultado localmente.

Quando há LRC, o verso ativo acompanha a reprodução e tocar em um verso muda a
posição da faixa. Uma letra sem tempo permanece rolável enquanto a música toca.

### Chave opcional do DeepSeek

Na tela Letra, escolha **Configurar DeepSeek**. A chave é cifrada com Android
Keystore. Ela não é incluída em inventários nem enviada ao Git. O DeepSeek não
busca nem gera a letra: apenas normaliza metadados quando necessário.

Sem internet, letras já salvas continuam disponíveis. Letras nunca consultadas
não podem ser obtidas offline.

## FX Intelligence

A área Inteligência concentra recursos derivados da biblioteca local.

### Sonic DNA

Analisa PCM localmente para estimar loudness, true peak, bandas de frequência,
BPM, tonalidade, silêncio, energia, dinâmica e brilho. Ative a análise e, por
padrão, deixe o aparelho carregando. O progresso e falhas aparecem por faixa.

### SmartGain

Modos Desligado, Normal, Forte, Máximo seguro e Álbum. O cálculo usa loudness,
true peak e reserva do equalizador para evitar solicitar ganho sem headroom.

### AutoEQ

Modos Desligado, Sugerir e Automático. A correção é moderada, possui controle de
força e é somada ao ajuste manual sem apagar seu preset.

### FX Flow

Gera filas coerentes com modos Relaxar, Dirigir, Energia, Rock contínuo,
Nostalgia, Redescobrir e Surpreenda-me. A qualidade melhora conforme análises e
histórico ficam disponíveis.

### Smart Transition

Gapless mantém a fila contínua. O modo Inteligente pode retirar apenas silêncio
medido. Crossfade aparece como experimental, mas degrada para o comportamento
seguro enquanto a transição simultânea estiver desabilitada.

### FX Rádio

Insere pequenas narrações baseadas somente no catálogo factual. O player aceita
voz `pt-BR` instalada e offline, priorizando uma variante feminina conhecida.
Se não houver voz adequada, a música continua sem narração.

### Time Machine

Organiza a coleção por década/ano e mostra sessões pessoais e redescobertas a
partir do histórico armazenado exclusivamente no aparelho.

### Library Doctor

Diagnostica acesso, codec, tamanho, clipping, loudness, silêncio, sample rate,
bitrate, canais, tags, ano, capas e duplicatas. Ele nunca apaga, converte ou
renomeia arquivos automaticamente.

## Solução de problemas

### Biblioteca vazia

- confirme a permissão de músicas/áudio nas configurações do Android;
- verifique se os arquivos aparecem em `/sdcard/Music` ou em outro diretório
  indexado;
- execute uma nova varredura do `MediaScanner` após copiar arquivos;
- reabra o aplicativo.

### Uma faixa não toca

- confirme se outro player do aparelho decodifica o mesmo arquivo;
- WMA, contêineres incomuns e arquivos corrompidos podem depender do decoder do
  fabricante;
- conteúdo WMA protegido por DRM não pode ser recuperado pelo player;
- use o pipeline do computador para validar e preparar uma cópia compatível.

### Equalizador indisponível

O aparelho ou a rota atual pode não expor `Equalizer`, `BassBoost` ou
`LoudnessEnhancer`. Troque a saída, reinicie a faixa e consulte o estado exibido
na folha do equalizador.

### Espectro sem movimento

- conceda a permissão solicitada;
- mantenha a tela do espectro aberta;
- inicie a reprodução antes de abrir o visualizador;
- alguns firmwares limitam o `Visualizer` em determinadas saídas Bluetooth.

### Letra não encontrada

Revise título e artista, tente **Atualizar** e configure o normalizador opcional.
O aplicativo rejeita resultados de baixa similaridade para evitar associar a
letra errada.
