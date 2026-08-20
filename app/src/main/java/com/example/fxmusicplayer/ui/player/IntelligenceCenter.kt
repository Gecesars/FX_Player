package com.example.fxmusicplayer.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.LibraryIssueEntity
import com.example.fxmusicplayer.data.intelligence.db.ListeningEventEntity
import com.example.fxmusicplayer.intelligence.audio.AutoEqEngine
import com.example.fxmusicplayer.intelligence.audio.GainSafetyCalculator
import com.example.fxmusicplayer.intelligence.model.AnalysisProgress
import com.example.fxmusicplayer.intelligence.model.AutoEqMode
import com.example.fxmusicplayer.intelligence.model.FxFlowMode
import com.example.fxmusicplayer.intelligence.model.FxRadioMode
import com.example.fxmusicplayer.intelligence.model.IntelligenceBatteryProfile
import com.example.fxmusicplayer.intelligence.model.IntelligenceSettings
import com.example.fxmusicplayer.intelligence.model.SmartGainMode
import com.example.fxmusicplayer.intelligence.model.SmartTransitionMode
import com.example.fxmusicplayer.model.AudioTrack
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun IntelligenceCenter(
    currentTrack: AudioTrack?,
    currentAnalysis: AudioAnalysisEntity?,
    libraryTracks: List<AudioTrack>,
    settings: IntelligenceSettings,
    progress: AnalysisProgress,
    analysisErrors: List<AudioAnalysisEntity>,
    issues: List<LibraryIssueEntity>,
    recentEvents: List<ListeningEventEntity>,
    rediscovery: List<AudioTrack>,
    onSettingsChange: (IntelligenceSettings) -> Unit,
    onAnalyzeNow: () -> Unit,
    onPauseAnalysis: () -> Unit,
    onRunDoctor: () -> Unit,
    onClearHistory: () -> Unit,
    onClearIntelligence: () -> Unit,
    onStartFlow: (FxFlowMode) -> Unit,
    onPlayTrack: (AudioTrack) -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    val decadeGroups = remember(libraryTracks) {
        libraryTracks
            .filter { it.year in 1900..2200 }
            .groupBy { (it.year / 10) * 10 }
            .toSortedMap(compareByDescending(Int::toInt))
            .toList()
    }
    var selectedDecade by remember(libraryTracks) {
        mutableStateOf(decadeGroups.firstOrNull()?.first)
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Inteligência FX", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Análise local, privada e disponível offline. Nenhum áudio ou hábito sai do aparelho.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            IntelligenceCard("FX Sonic DNA") {
                val status = when {
                    progress.total == 0 -> "Biblioteca ainda não indexada"
                    progress.active > 0 -> "Analisando ${progress.active} faixa(s)"
                    progress.queued > 0 -> "${progress.queued} na fila"
                    else -> "Análise em dia"
                }
                Text(status)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${progress.ready} / ${progress.total} prontas • ${progress.errors} erros",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAnalyzeNow) { Text("Analisar agora") }
                    OutlinedButton(onClick = onPauseAnalysis) { Text("Pausar") }
                }
                analysisErrors.take(5).forEach { error ->
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text(error.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        "${error.status}: ${error.lastError.ifBlank { "motivo não informado" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                SettingSwitch(
                    label = "Somente carregando",
                    checked = settings.analyzeOnlyCharging,
                    onCheckedChange = { onSettingsChange(settings.copy(analyzeOnlyCharging = it)) },
                )
                EnumChips(
                    title = "Uso de bateria",
                    values = IntelligenceBatteryProfile.entries,
                    selected = settings.batteryProfile,
                    label = IntelligenceBatteryProfile::label,
                    onSelect = { onSettingsChange(settings.copy(batteryProfile = it)) },
                )
            }
        }
        item {
            IntelligenceCard("Faixa em execução") {
                Text(currentTrack?.title ?: "Nenhuma faixa em execução", fontWeight = FontWeight.SemiBold)
                SonicDnaCompactCard(currentAnalysis, settings)
            }
        }
        item {
            IntelligenceCard("SmartGain") {
                EnumChips(
                    title = "Modo",
                    values = SmartGainMode.entries,
                    selected = settings.smartGainMode,
                    label = SmartGainMode::label,
                    onSelect = { onSettingsChange(settings.copy(smartGainMode = it)) },
                )
                Text(
                    "O ganho automático respeita true peak, preamp e a reserva positiva do EQ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            IntelligenceCard("FX AutoEQ") {
                EnumChips(
                    title = "Aplicação",
                    values = AutoEqMode.entries,
                    selected = settings.autoEqMode,
                    label = AutoEqMode::label,
                    onSelect = { onSettingsChange(settings.copy(autoEqMode = it)) },
                )
                Text("Intensidade ${settings.autoEqStrength}%")
                Slider(
                    value = settings.autoEqStrength.toFloat(),
                    onValueChange = { onSettingsChange(settings.copy(autoEqStrength = it.roundToInt())) },
                    valueRange = 0f..100f,
                )
                currentAnalysis?.let { analysis ->
                    val decision = AutoEqEngine.suggest(
                        listOf(
                            analysis.lowEnergy,
                            analysis.lowMidEnergy,
                            analysis.midEnergy,
                            analysis.highMidEnergy,
                            analysis.highEnergy,
                        ).map { it ?: 0.0 },
                    )
                    Text(
                        "Sugestão: ${decision.bandCorrectionsDb.joinToString(" / ") { "%.1f".format(Locale.ROOT, it) }} dB",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Estimativa DSP • confiança ${(decision.confidence * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            IntelligenceCard("FX Flow") {
                Text("Crie uma sessão coerente a partir da faixa atual.")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FxFlowMode.entries) { mode ->
                        AssistChip(onClick = { onStartFlow(mode) }, label = { Text(mode.label) })
                    }
                }
                PercentageSlider("Variedade", settings.flowVariety) {
                    onSettingsChange(settings.copy(flowVariety = it))
                }
                PercentageSlider("Descoberta", settings.flowDiscovery) {
                    onSettingsChange(settings.copy(flowDiscovery = it))
                }
                SettingSwitch(
                    label = "Permitir artista em sequência",
                    checked = settings.allowArtistRepeat,
                    onCheckedChange = { onSettingsChange(settings.copy(allowArtistRepeat = it)) },
                )
            }
        }
        item {
            IntelligenceCard("Smart Transition") {
                EnumChips(
                    title = "Modo",
                    values = SmartTransitionMode.entries,
                    selected = settings.transitionMode,
                    label = SmartTransitionMode::label,
                    onSelect = { onSettingsChange(settings.copy(transitionMode = it)) },
                )
                Text(
                    "Gapless usa a fila única do Media3. O modo inteligente remove apenas silêncio medido. " +
                        "Crossfade simultâneo permanece protegido até validação física completa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            IntelligenceCard("Busca semântica local") {
                Text(
                    "A busca principal entende consultas como “rock dos anos 80 tranquilo”, " +
                        "“favoritas” e “o que não ouço há meses?”.",
                )
                Text(
                    "O parser determinístico funciona offline; nenhuma consulta é enviada para a Internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            IntelligenceCard("FX Rádio") {
                EnumChips(
                    title = "Modo",
                    values = FxRadioMode.entries,
                    selected = settings.radioMode,
                    label = FxRadioMode::label,
                    onSelect = { onSettingsChange(settings.copy(radioMode = it)) },
                )
                Text("Locução a cada ${settings.radioFrequency} faixa(s)")
                Slider(
                    value = settings.radioFrequency.toFloat(),
                    onValueChange = { onSettingsChange(settings.copy(radioFrequency = it.roundToInt())) },
                    valueRange = 1f..10f,
                    steps = 8,
                )
                Text(
                    "Usa somente fatos editoriais/metadata e voz feminina pt-BR instalada para uso offline. " +
                        "Não usa voz de rede nem pt-PT; se o TTS falhar, a música segue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            IntelligenceCard("FX Time Machine") {
                Text("Linha do tempo musical", fontWeight = FontWeight.SemiBold)
                if (decadeGroups.isEmpty()) {
                    Text(
                        "Os metadados da biblioteca ainda não possuem anos confiáveis.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(decadeGroups, key = { it.first }) { (decade, tracks) ->
                            FilterChip(
                                selected = selectedDecade == decade,
                                onClick = { selectedDecade = decade },
                                label = { Text("Anos $decade • ${tracks.size}") },
                            )
                        }
                    }
                    decadeGroups.firstOrNull { it.first == selectedDecade }?.second
                        ?.sortedWith(compareBy<AudioTrack>(AudioTrack::year).thenBy(AudioTrack::title))
                        ?.take(6)
                        ?.forEach { track ->
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${track.year} • ${track.title}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${track.artist} • ${track.album}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = { onPlayTrack(track) }) { Text("Ouvir") }
                            }
                        }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("Linha do tempo pessoal", fontWeight = FontWeight.SemiBold)
                val tracksByKey = libraryTracks.associateBy(AudioTrack::editorialKey)
                recentEvents.take(4).forEach { event ->
                    val track = tracksByKey[event.trackKey]
                    val days = (
                        (System.currentTimeMillis() - event.endedAt).coerceAtLeast(0L) / 86_400_000L
                        )
                    Text(
                        "${track?.title ?: "Faixa removida"} • há $days dia(s) • " +
                            "${formatTimeMachineDuration(event.listenedMs)} ouvidos",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("${recentEvents.size} sessões recentes disponíveis localmente")
                if (rediscovery.isEmpty()) {
                    Text(
                        "As redescobertas aparecem após o histórico atingir o limiar de escuta.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    rediscovery.take(8).forEach { track ->
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { onPlayTrack(track) }) { Text("Ouvir") }
                        }
                    }
                }
                SettingSwitch(
                    label = "Histórico local",
                    checked = settings.localHistoryEnabled,
                    onCheckedChange = { onSettingsChange(settings.copy(localHistoryEnabled = it)) },
                )
                SettingSwitch(
                    label = "Pausar aprendizado",
                    checked = settings.learningPaused,
                    onCheckedChange = { onSettingsChange(settings.copy(learningPaused = it)) },
                )
                OutlinedButton(onClick = onClearHistory) { Text("Limpar histórico") }
            }
        }
        item {
            IntelligenceCard("Library Doctor") {
                Text("${issues.size} diagnóstico(s) ativos • nenhuma exclusão automática")
                Button(onClick = onRunDoctor) { Text("Examinar biblioteca") }
                issues.take(10).forEach { issue ->
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(issue.message, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${issue.severity} • confiança ${(issue.confidence * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(issue.recommendation, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Reconstruir dados de inteligência")
            }
            Text(
                "Remove somente dados derivados; músicas, playlists, favoritos e editorial são preservados.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Reconstruir inteligência?") },
            text = { Text("Sonic DNA, índices e diagnósticos serão apagados e poderão ser calculados novamente.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearIntelligence()
                }) { Text("Reconstruir") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun SonicDnaCompactCard(
    analysis: AudioAnalysisEntity?,
    settings: IntelligenceSettings,
) {
    Spacer(Modifier.height(8.dp))
    if (analysis == null || analysis.status != "READY") {
        Text(
            when (analysis?.status) {
                "DECODING", "ANALYZING", "INDEXING" -> "Sonic DNA em processamento"
                "ERROR", "UNSUPPORTED" -> "Sonic DNA indisponível: ${analysis.lastError}"
                else -> "Sonic DNA ainda não analisado"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val gain = GainSafetyCalculator.calculate(
        settings.smartGainMode,
        analysis.integratedLufs,
        analysis.truePeakDbtp,
        maximumEqBoostDb = 0.0,
        userPreampDb = 0.0,
    )
    val facts = buildList {
        analysis.energyScore?.let { add("Energia ${(it * 100).roundToInt()}%") }
        analysis.dynamicScore?.let { add("Dinâmica ${(it * 100).roundToInt()}%") }
        analysis.brightnessScore?.let { add("Brilho ${(it * 100).roundToInt()}%") }
        if (analysis.bpm != null && (analysis.bpmConfidence ?: 0.0) >= 0.08) add("${analysis.bpm.roundToInt()} BPM")
        if (analysis.musicalKey != null && (analysis.keyConfidence ?: 0.0) >= 0.08) add(analysis.musicalKey)
        analysis.integratedLufs?.let { add("%.1f LUFS".format(Locale.ROOT, it)) }
        analysis.truePeakDbtp?.let { add("%.1f dBTP".format(Locale.ROOT, it)) }
    }
    Text(facts.joinToString(" • "), style = MaterialTheme.typography.bodySmall)
    if (settings.smartGainMode != SmartGainMode.OFF) {
        Text(
            "SmartGain estimado ${"%+.1f".format(Locale.ROOT, gain.finalSafeGainDb)} dB • " +
                "headroom ${"%.1f".format(Locale.ROOT, gain.remainingHeadroomDb)} dB",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun IntelligenceCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PercentageSlider(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Text("$label $value%")
    Slider(
        value = value.toFloat(),
        onValueChange = { onValueChange(it.roundToInt()) },
        valueRange = 0f..100f,
    )
}

@Composable
private fun <T> EnumChips(
    title: String,
    values: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(values) { value ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label(value)) },
            )
        }
    }
}

private fun formatTimeMachineDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}
