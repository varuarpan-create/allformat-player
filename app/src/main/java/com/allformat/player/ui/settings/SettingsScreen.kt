package com.allformat.player.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allformat.player.domain.repository.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Settings") },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SectionLabel("Playback")

            RowSetting(
                title = "Background play",
                subtitle = "Keep audio playing when you leave the player",
                checked = prefs.backgroundPlay,
                onChange = viewModel::setBackgroundPlay
            )
            RowSetting(
                title = "Resume playback",
                subtitle = "Continue videos from where you stopped",
                checked = prefs.resumePlayback,
                onChange = viewModel::setResume
            )
            RowSetting(
                title = "Auto-rotate",
                subtitle = "Follow device orientation in the player",
                checked = prefs.autoRotate,
                onChange = viewModel::setAutoRotate
            )
            RowSetting(
                title = "Picture-in-Picture",
                subtitle = "Shrink to a floating window on Home press",
                checked = prefs.pipOnHome,
                onChange = viewModel::setPipOnHome
            )

            SectionLabel("Default speed")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(java.util.Locale.US, "%.1fx", prefs.playbackSpeed),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.width(64.dp)
                )
                Slider(
                    value = prefs.playbackSpeed,
                    onValueChange = viewModel::setSpeed,
                    valueRange = 0.5f..2.0f,
                    steps = 6,
                    modifier = Modifier.weight(1f)
                )
            }

            SectionLabel("Appearance")
            RowSetting(
                title = "Night mode (dim video)",
                subtitle = "Dark overlay on the player by default",
                checked = prefs.nightMode,
                onChange = viewModel::setNightMode
            )
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            TextButton(
                onClick = viewModel::clearPositions,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear all resume positions")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)
    )
}

@Composable
private fun RowSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
