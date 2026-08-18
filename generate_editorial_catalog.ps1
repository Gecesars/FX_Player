param(
    [string]$InventoryPath = (Join-Path $PSScriptRoot 'audio-inventory.json'),
    [string]$OutputPath = (Join-Path $PSScriptRoot 'app\src\main\assets\editorial\music_context_catalog.json')
)

$ErrorActionPreference = 'Stop'

function ConvertTo-NormalizedText([string]$Value) {
    if ([string]::IsNullOrWhiteSpace($Value)) { return '' }
    $decomposed = $Value.Normalize([Text.NormalizationForm]::FormD)
    $withoutMarks = -join ($decomposed.ToCharArray() | Where-Object {
        [Globalization.CharUnicodeInfo]::GetUnicodeCategory($_) -ne
            [Globalization.UnicodeCategory]::NonSpacingMark
    })
    return (($withoutMarks.ToLowerInvariant() -replace '[^a-z0-9]+', ' ').Trim())
}

function Get-FirstValue([object]$Object, [string[]]$Names) {
    foreach ($name in $Names) {
        $value = [string]$Object.$name
        if (-not [string]::IsNullOrWhiteSpace($value)) { return $value.Trim() }
    }
    return ''
}

function Get-StableIndex([string]$Value, [int]$Count) {
    if ($Count -le 1) { return 0 }
    $sum = 0
    foreach ($character in $Value.ToCharArray()) { $sum = ($sum + [int]$character) % 100000 }
    return $sum % $Count
}

$sources = @(
    [ordered]@{
        id = 'engenheiros_memoria_globo'
        label = 'Memória Globo — Engenheiros do Hawaii'
        url = 'https://memoriaglobo.globo.com/entretenimento/musicais-e-shows/engenheiros-do-hawaii/noticia/engenheiros-do-hawaii.ghtml'
    },
    [ordered]@{
        id = 'engenheiros_wikipedia'
        label = 'Wikipédia — Engenheiros do Hawaii'
        url = 'https://pt.wikipedia.org/wiki/Engenheiros_do_Hawaii'
    },
    [ordered]@{
        id = 'legiao_oficial_biografia'
        label = 'Legião Urbana — biografia oficial'
        url = 'https://www.legiaourbana.com.br/bio.html'
    },
    [ordered]@{
        id = 'capital_oficial_biografia'
        label = 'Capital Inicial — página oficial da banda'
        url = 'https://capitalinicial.com.br/banda'
    },
    [ordered]@{
        id = 'capital_oficial_nome'
        label = 'Capital Inicial — Fê Lemos conta a origem do nome'
        url = 'https://www.capitalinicial.com.br/noticias/sobre-das-kapital-por-fe-lemos/'
    },
    [ordered]@{
        id = 'capital_oficial_discografia'
        label = 'Capital Inicial — discografia oficial'
        url = 'https://capitalinicial.com.br/discografia'
    }
)

$images = @(
    [ordered]@{
        id = 'engenheiros_band_1980s'
        asset = 'editorial/images/engenheiros_do_hawaii.jpg'
        description = 'Augusto Licks, Carlos Maltz e Humberto Gessinger na década de 1980.'
        author = 'Autor desconhecido'
        attribution = 'Domínio público — Wikimedia Commons'
        license = 'Public domain'
        licenseUrl = ''
        sourceUrl = 'https://commons.wikimedia.org/wiki/File:Engenheiros_do_Hawaii_forma%C3%A7%C3%A3o_GLM_na_d%C3%A9cada_de_80.jpg'
    },
    [ordered]@{
        id = 'legiao_renato_1987'
        asset = 'editorial/images/legiao_urbana.jpg'
        description = 'Renato Russo, vocalista da Legião Urbana, em 1987.'
        author = 'Arquivo Nacional'
        attribution = 'Domínio público / Acervo Arquivo Nacional'
        license = 'Public domain'
        licenseUrl = ''
        sourceUrl = 'https://commons.wikimedia.org/wiki/File:Renato_Russo%2C_1987_(cropped).jpg'
    },
    [ordered]@{
        id = 'capital_show_2008'
        asset = 'editorial/images/capital_inicial.jpg'
        description = 'Capital Inicial em apresentação em Mogi das Cruzes, em 2008.'
        author = 'Roni1986'
        attribution = 'Roni1986 / Wikimedia Commons — CC BY-SA 4.0'
        license = 'CC BY-SA 4.0'
        licenseUrl = 'https://creativecommons.org/licenses/by-sa/4.0/'
        sourceUrl = 'https://commons.wikimedia.org/wiki/File:Capital_Inicial.jpg'
    }
)

$bandDefinitions = @(
    [ordered]@{
        id = 'engenheiros_do_hawaii'
        name = 'Engenheiros do Hawaii'
        pattern = 'engenheiros|engenheiro'
        imageId = 'engenheiros_band_1980s'
        facts = @(
            [ordered]@{ text = 'A banda nasceu em Porto Alegre e teve Humberto Gessinger como integrante presente em todas as suas formações.'; sourceId = 'engenheiros_wikipedia' },
            [ordered]@{ text = 'O nome do grupo surgiu como uma brincadeira com estudantes de engenharia que frequentavam o bar dos alunos de arquitetura.'; sourceId = 'engenheiros_wikipedia' },
            [ordered]@{ text = 'No começo dos anos 1990, a formação Humberto Gessinger, Augusto Licks e Carlos Maltz ficou conhecida como o trio clássico da banda.'; sourceId = 'engenheiros_memoria_globo' }
        )
        albumFacts = @{
            'varias variaveis' = [ordered]@{ text = 'A turnê de Várias Variáveis foi registrada em São Paulo em 1990 e virou um especial exibido em 1991.'; sourceId = 'engenheiros_memoria_globo'; year = 1991 }
            'o papa e pop' = [ordered]@{ text = 'O Papa É Pop esteve no repertório do especial televisivo gravado com o trio Humberto Gessinger, Augusto Licks e Carlos Maltz.'; sourceId = 'engenheiros_memoria_globo'; year = 1990 }
            'a revolta dos dandis' = [ordered]@{ text = 'A Revolta dos Dândis é o segundo álbum de estúdio dos Engenheiros do Hawaii.'; sourceId = 'engenheiros_wikipedia'; year = 1987 }
            'ouca o que eu digo nao ouca ninguem' = [ordered]@{ text = 'Ouça o Que Eu Digo, Não Ouça Ninguém é o terceiro álbum de estúdio da banda.'; sourceId = 'engenheiros_wikipedia'; year = 1988 }
            'alivio imediato' = [ordered]@{ text = 'Alívio Imediato foi registrado ao vivo no Canecão, no Rio de Janeiro.'; sourceId = 'engenheiros_wikipedia'; year = 1989 }
            'gessinger licks maltz' = [ordered]@{ text = 'O título Gessinger, Licks & Maltz destaca diretamente os três integrantes daquela formação.'; sourceId = 'engenheiros_wikipedia'; year = 1992 }
            'filmes de guerra cancoes de amor semi acustico' = [ordered]@{ text = 'Filmes de Guerra, Canções de Amor é um registro ao vivo da discografia dos Engenheiros.'; sourceId = 'engenheiros_wikipedia'; year = 1993 }
            'simples de coracao' = [ordered]@{ text = 'Simples de Coração encerrou a sequência de discos de estúdio da formação dos anos 1990.'; sourceId = 'engenheiros_wikipedia'; year = 1995 }
            'gessinger trio' = [ordered]@{ text = 'Este repertório pertence à fase do projeto Humberto Gessinger Trio.'; sourceId = 'engenheiros_wikipedia'; year = 1996 }
            'minuano' = [ordered]@{ text = 'Minuano marcou o retorno do nome Engenheiros do Hawaii após a fase do Humberto Gessinger Trio.'; sourceId = 'engenheiros_wikipedia'; year = 1997 }
            'tchau radar' = [ordered]@{ text = 'Tchau Radar! integra a discografia de estúdio dos Engenheiros do Hawaii no fim dos anos 1990.'; sourceId = 'engenheiros_wikipedia'; year = 1999 }
            'surfando karmas e dna' = [ordered]@{ text = 'Surfando Karmas & DNA marcou a discografia de estúdio da banda no início dos anos 2000.'; sourceId = 'engenheiros_wikipedia'; year = 2002 }
            'surfando karmas dna' = [ordered]@{ text = 'Surfando Karmas & DNA marcou a discografia de estúdio da banda no início dos anos 2000.'; sourceId = 'engenheiros_wikipedia'; year = 2002 }
            'dancando em campo minado' = [ordered]@{ text = 'Dançando no Campo Minado foi lançado na fase final da discografia de estúdio da banda.'; sourceId = 'engenheiros_wikipedia'; year = 2003 }
            'dancando no campo minado' = [ordered]@{ text = 'Dançando no Campo Minado foi lançado na fase final da discografia de estúdio da banda.'; sourceId = 'engenheiros_wikipedia'; year = 2003 }
            'acustico mtv' = [ordered]@{ text = 'Acústico MTV é um dos registros ao vivo da banda e revisita seu repertório em arranjos acústicos.'; sourceId = 'engenheiros_wikipedia'; year = 2004 }
            '10 000 destinos' = [ordered]@{ text = '10.000 Destinos é um registro ao vivo dos Engenheiros do Hawaii.'; sourceId = 'engenheiros_wikipedia'; year = 2000 }
            '10 001 destinos' = [ordered]@{ text = '10.001 Destinos amplia o repertório do projeto ao vivo iniciado em 10.000 Destinos.'; sourceId = 'engenheiros_wikipedia'; year = 2001 }
        }
    },
    [ordered]@{
        id = 'legiao_urbana'
        name = 'Legião Urbana'
        pattern = 'legiao urbana'
        imageId = 'legiao_renato_1987'
        facts = @(
            [ordered]@{ text = 'A Legião Urbana surgiu em Brasília em 1982, reunindo Renato Russo e Marcelo Bonfá na formação inicial.'; sourceId = 'legiao_oficial_biografia' },
            [ordered]@{ text = 'Herbert Vianna e Bi Ribeiro, dos Paralamas do Sucesso, indicaram a fita demo da banda para a EMI-Odeon.'; sourceId = 'legiao_oficial_biografia' },
            [ordered]@{ text = 'Dado Villa-Lobos assumiu a guitarra em 1983, antes da gravação do primeiro LP.'; sourceId = 'legiao_oficial_biografia' }
        )
        albumFacts = @{
            'legiao urbana' = [ordered]@{ text = 'O álbum de estreia saiu em 1985 e apresentou “Será”, “Ainda É Cedo” e “Geração Coca-Cola”.'; sourceId = 'legiao_oficial_biografia'; year = 1985 }
            'dois' = [ordered]@{ text = 'Dois consolidou sucessos como “Tempo Perdido”, “Índios”, “Quase sem Querer” e “Eduardo e Mônica”.'; sourceId = 'legiao_oficial_biografia'; year = 1986 }
            'que pais e este' = [ordered]@{ text = 'Que País É Este saiu em 1987 e transformou a longa narrativa de “Faroeste Caboclo” em sucesso de rádio.'; sourceId = 'legiao_oficial_biografia'; year = 1987 }
            'as quatro estacoes' = [ordered]@{ text = 'Nove das onze faixas de As Quatro Estações tocaram no rádio; ele se tornou o disco mais vendido da carreira da banda.'; sourceId = 'legiao_oficial_biografia'; year = 1989 }
            'v' = [ordered]@{ text = 'V trouxe “Metal Contra as Nuvens”, faixa de aproximadamente onze minutos e meio.'; sourceId = 'legiao_oficial_biografia'; year = 1991 }
            'musica para acampamentos' = [ordered]@{ text = 'Música para Acampamentos foi montado por Renato Russo e pela EMI em 1992, reunindo gravações de origens variadas.'; sourceId = 'legiao_oficial_biografia'; year = 1992 }
            'o descobrimento do brasil' = [ordered]@{ text = 'O Descobrimento do Brasil chegou em 1993 com um repertório marcado por esperança e redenção.'; sourceId = 'legiao_oficial_biografia'; year = 1993 }
            'mais do mesmo' = [ordered]@{ text = 'Mais do Mesmo é a coletânea de sucessos lançada em 1998.'; sourceId = 'legiao_oficial_biografia'; year = 1998 }
            'acustico mtv' = [ordered]@{ text = 'O Acústico MTV foi gravado em 1992 durante a divulgação de V e lançado comercialmente em 1999.'; sourceId = 'legiao_oficial_biografia'; year = 1999 }
            'como e que se diz eu te amo' = [ordered]@{ text = 'Como É que Se Diz Eu Te Amo registra ao vivo apresentações realizadas no Metropolitan, no Rio de Janeiro.'; sourceId = 'legiao_oficial_biografia'; year = 2001 }
        }
    },
    [ordered]@{
        id = 'capital_inicial'
        name = 'Capital Inicial'
        pattern = 'capital inicial'
        imageId = 'capital_show_2008'
        facts = @(
            [ordered]@{ text = 'O nome Capital Inicial nasceu da necessidade prática de levantar dinheiro para instrumentos, cartazes e produção dos primeiros shows.'; sourceId = 'capital_oficial_nome' },
            [ordered]@{ text = 'O Capital Inicial está na estrada desde 1982 e tem Brasília como ponto de origem.'; sourceId = 'capital_oficial_biografia' },
            [ordered]@{ text = 'A discografia oficial preserva “Descendo o Rio Nilo” entre os primeiros registros da banda.'; sourceId = 'capital_oficial_discografia' }
        )
        albumFacts = @{
            'capital inicial' = [ordered]@{ text = 'O álbum de estreia, de 1986, reuniu composições dos primeiros três anos de shows e canções herdadas do Aborto Elétrico.'; sourceId = 'capital_oficial_discografia'; year = 1986 }
            'capital inicial multishow ao vivo' = [ordered]@{ text = 'Esta gravação integra o registro Multishow Ao Vivo: Capital Inicial em Brasília.'; sourceId = 'capital_oficial_discografia'; year = 2008 }
        }
    }
)

$inventory = Get-Content -Raw -Encoding UTF8 -LiteralPath $InventoryPath | ConvertFrom-Json
$catalogTracks = [Collections.Generic.List[object]]::new()
$bandSummary = [Collections.Generic.List[object]]::new()

foreach ($band in $bandDefinitions) {
    $bandItems = @($inventory.files | Where-Object {
        $haystack = ConvertTo-NormalizedText (($_.drive_path) + ' ' + ($_.metadata.artist) + ' ' + ($_.metadata.album_artist))
        $haystack -match $band.pattern
    })
    $readyCount = 0
    $blockedCount = 0

    foreach ($item in $bandItems) {
        $ready = [bool]$item.android.ready
        if ($ready) { $readyCount++ } else { $blockedCount++ }

        $title = Get-FirstValue $item.metadata @('title')
        if ([string]::IsNullOrWhiteSpace($title)) { $title = [IO.Path]::GetFileNameWithoutExtension([string]$item.source.original_name) }
        $album = Get-FirstValue $item.metadata @('album')
        if ($album -match '^\(\d{4}\)\s*(.+)$') { $album = $Matches[1] }
        if ($album -match '^Álbum desconhecido') { $album = '' }

        $albumKey = ConvertTo-NormalizedText $album
        $albumFact = $band.albumFacts[$albumKey]
        $year = [int]$item.metadata.year
        if ($null -ne $albumFact -and [int]$albumFact.year -gt 0) {
            $year = [int]$albumFact.year
        } elseif ($year -le 0 -and [string]$item.metadata.album -match '^\((\d{4})\)') {
            $year = [int]$Matches[1]
        }

        if ($null -ne $albumFact) {
            $fact = $albumFact
        } else {
            $factIndex = Get-StableIndex ($title + $album) $band.facts.Count
            $fact = $band.facts[$factIndex]
        }

        if (-not [string]::IsNullOrWhiteSpace($album)) {
            $intro = if ($year -gt 0) {
                "A faixa ${title} integra $album, lançado em $year."
            } else {
                "A faixa ${title} aparece em $album."
            }
        } else {
            $intro = "A faixa ${title} faz parte da sua coleção offline de $($band.name)."
        }

        $embeddedArtwork = $false
        if ($ready) {
            $mediaDirectory = if ([bool]$item.android.prepared) { 'android_audiofiles' } else { 'audiofiles' }
            $mediaPath = Join-Path (Join-Path $PSScriptRoot $mediaDirectory) ([string]$item.android.target_name)
            if (Test-Path -LiteralPath $mediaPath -PathType Leaf) {
                $probe = & ffprobe -v error -select_streams v -show_entries stream=codec_name -of default=noprint_wrappers=1:nokey=1 $mediaPath 2>$null
                $embeddedArtwork = -not [string]::IsNullOrWhiteSpace(($probe -join ''))
            }
        }

        $catalogTracks.Add([ordered]@{
            id = [string]$item.id
            drivePath = [string]$item.drive_path
            sourceName = [string]$item.source.original_name
            targetName = if ($ready) { [string]$item.android.target_name } else { '' }
            title = $title
            artist = $band.name
            album = $album
            year = $year
            track = [int]$item.metadata.track
            disc = [int]$item.metadata.disc
            sourceFormat = ([string]$item.source.extension).ToUpperInvariant()
            targetFormat = ([string]$item.android.target_codec).ToUpperInvariant()
            playable = $ready
            status = if ($ready) { [string]$item.android.strategy } else { [string]$item.validation.failure_kind }
            embeddedArtwork = $embeddedArtwork
            imageId = $band.imageId
            text = ($intro + ' ' + [string]$fact.text)
            sourceId = [string]$fact.sourceId
        })
    }

    $bandSummary.Add([ordered]@{
        id = $band.id
        artist = $band.name
        records = $bandItems.Count
        playable = $readyCount
        blocked = $blockedCount
        uniqueTitles = @($bandItems | ForEach-Object { ConvertTo-NormalizedText ([string]$_.metadata.title) } | Where-Object { $_ } | Sort-Object -Unique).Count
        embeddedArtwork = @($catalogTracks | Where-Object { $_.artist -eq $band.name -and $_.embeddedArtwork }).Count
    })
}

$catalog = [ordered]@{
    schema = 1
    generatedAt = (Get-Date).ToUniversalTime().ToString('o')
    summary = [ordered]@{
        records = $catalogTracks.Count
        playable = @($catalogTracks | Where-Object playable).Count
        blocked = @($catalogTracks | Where-Object { -not $_.playable }).Count
        bands = $bandSummary
    }
    images = $images
    sources = $sources
    tracks = $catalogTracks
}

$outputDirectory = Split-Path -Parent $OutputPath
if (-not (Test-Path -LiteralPath $outputDirectory)) {
    New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
}
$catalogJson = $catalog | ConvertTo-Json -Depth 10
[IO.File]::WriteAllText($OutputPath, $catalogJson, [Text.UTF8Encoding]::new($false))

Write-Host "Catálogo editorial gerado: $OutputPath"
$catalog.summary | ConvertTo-Json -Depth 5
