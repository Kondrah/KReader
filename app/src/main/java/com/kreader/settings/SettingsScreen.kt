package com.kreader.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kreader.data.settings.AppSettings
import com.kreader.data.settings.OrientationMode
import com.kreader.data.settings.PageAnimation
import com.kreader.data.settings.SettingsRepository
import com.kreader.data.settings.ThemeMode
import com.kreader.ui.components.Hairline
import com.kreader.ui.components.SectionLabel
import com.kreader.ui.components.Segmented
import com.kreader.ui.components.SettingSlider
import com.kreader.ui.components.SwitchRow
import com.kreader.ui.theme.LocalReaderColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    repo: SettingsRepository,
    settings: AppSettings,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val colors = LocalReaderColors.current
    fun set(block: suspend SettingsRepository.() -> Unit) {
        scope.launch { repo.block() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.paper)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }
            Text("Configurações", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp))
        }
        Hairline()
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .widthIn(max = 640.dp),
        ) {
            SectionLabel("Aparência")
            Segmented(
                options = listOf(ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Escuro", ThemeMode.SYSTEM to "Sistema"),
                selected = settings.theme,
                onSelect = { set { setTheme(it) } },
            )
            SwitchRow(
                label = "Contraste alto",
                description = "Escurece o texto e limpa o fundo das páginas",
                checked = settings.highContrast,
                onCheckedChange = { set { setHighContrast(it) } },
            )
            SwitchRow(
                label = "Mostrar número da página",
                checked = settings.showPageNumber,
                onCheckedChange = { set { setShowPageNumber(it) } },
            )

            SectionLabel("Virar páginas")
            Segmented(
                options = listOf(PageAnimation.COVER to "Folha", PageAnimation.SLIDE to "Deslizar", PageAnimation.NONE to "Nenhuma"),
                selected = settings.pageAnimation,
                onSelect = { set { setPageAnimation(it) } },
            )
            if (settings.pageAnimation != PageAnimation.NONE) {
                SettingSlider(
                    label = "Velocidade da animação",
                    value = settings.animationSpeedMs.toFloat(),
                    valueRange = 120f..700f,
                    valueLabel = { "${it.roundToInt()} ms" },
                    startLabel = "Rápida",
                    endLabel = "Lenta",
                    onValueChangeFinished = { v -> set { setAnimationSpeed(v.roundToInt()) } },
                )
            }
            SwitchRow(
                label = "Som ao virar a página",
                description = "Segue o volume do sistema; silencioso no modo silencioso",
                checked = settings.pageSound,
                onCheckedChange = { set { setPageSound(it) } },
            )
            SwitchRow(
                label = "Tocar nas laterais para virar",
                description = "Esquerda volta, direita avança, centro abre o menu",
                checked = settings.tapToTurn,
                onCheckedChange = { set { setTapToTurn(it) } },
            )
            SwitchRow(
                label = "Teclas de volume viram a página",
                checked = settings.volumeKeysTurn,
                onCheckedChange = { set { setVolumeKeysTurn(it) } },
            )

            SectionLabel("Tela")
            SwitchRow(
                label = "Manter a tela ligada durante a leitura",
                checked = settings.keepScreenOn,
                onCheckedChange = { set { setKeepScreenOn(it) } },
            )
            SwitchRow(
                label = "Brilho do sistema",
                checked = settings.brightness < 0f,
                onCheckedChange = { useSystem -> set { setBrightness(if (useSystem) -1f else 0.6f) } },
            )
            if (settings.brightness >= 0f) {
                SettingSlider(
                    label = "Brilho na leitura",
                    value = settings.brightness,
                    valueRange = 0.02f..1f,
                    valueLabel = { "${(it * 100).roundToInt()}%" },
                    onValueChangeFinished = { v -> set { setBrightness(v) } },
                )
            }
            Text("Orientação na leitura", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            Segmented(
                options = listOf(OrientationMode.AUTO to "Automática", OrientationMode.PORTRAIT to "Retrato", OrientationMode.LANDSCAPE to "Paisagem"),
                selected = settings.orientation,
                onSelect = { set { setOrientation(it) } },
            )

            SectionLabel("Padrões para novos livros (EPUB)")
            Segmented(
                options = listOf(true to "Serifada", false to "Sem serifa"),
                selected = settings.defaultSerif,
                onSelect = { set { setDefaultSerif(it) } },
            )
            SettingSlider(
                label = "Tamanho da fonte",
                value = settings.defaultFontScale,
                valueRange = 0.7f..2.2f,
                steps = 14,
                valueLabel = { "${(it * 100).roundToInt()}%" },
                onValueChangeFinished = { v -> set { setDefaultFontScale((v * 10).roundToInt() / 10f) } },
            )
            SettingSlider(
                label = "Espaçamento entre linhas",
                value = settings.defaultLineSpacing,
                valueRange = 1.0f..2.0f,
                steps = 9,
                valueLabel = { "%.1f".format(it) },
                onValueChangeFinished = { v -> set { setDefaultLineSpacing((v * 10).roundToInt() / 10f) } },
            )
            Text("Margens", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            Segmented(
                options = listOf(0 to "Estreitas", 1 to "Médias", 2 to "Largas"),
                selected = settings.defaultMarginLevel,
                onSelect = { set { setDefaultMarginLevel(it) } },
            )
            SectionLabel("Padrões para novos livros (PDF)")
            SwitchRow(
                label = "Recortar margens brancas",
                checked = settings.defaultCropMargins,
                onCheckedChange = { set { setDefaultCropMargins(it) } },
            )

            SectionLabel("Sobre")
            Text("KReader 1.0", style = MaterialTheme.typography.titleMedium)
            Text(
                "Leitor de PDF e EPUB monocromático. Funciona 100% offline: livros, progresso, marcadores e " +
                    "configurações ficam somente neste aparelho. Todo o conteúdo é exibido em escala de cinza; " +
                    "os arquivos originais nunca são modificados.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryInk,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(48.dp))
        }
    }
}
