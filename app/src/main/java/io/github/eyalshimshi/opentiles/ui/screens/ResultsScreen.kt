package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.ui.Screen
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GroupCard
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.components.Stars
import io.github.eyalshimshi.opentiles.ui.theme.songColorScheme
import io.github.eyalshimshi.opentiles.ui.theme.songSeed
import java.io.File
import kotlin.math.roundToInt

@Composable
fun ResultsScreen(
    results: Screen.Results,
    artwork: File?,
    settings: AppSettings,
    dark: Boolean,
    onPlayAgain: () -> Unit,
    onHome: () -> Unit,
) {
    BackHandler(onBack = onHome)
    val song = results.song
    val result = results.result
    val scheme = remember(song.seedColor, song.title, dark, settings.pureBlack) {
        songColorScheme(songSeed(song.seedColor, song.title), dark, settings.pureBlack)
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Spacer(Modifier.height(16.dp))
                SongArtwork(song, artwork, 160.dp, cornerPercent = 22)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(difficultyName(results.difficulty)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                PoppingStars(result.stars, settings.animations)
                if (results.newBest) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.results_new_best),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = result.score.toString(),
                    style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.results_score),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.widthIn(max = 480.dp)) {
                    SettingsGroup(stringResource(R.string.results_details)) {
                        StatRow(stringResource(R.string.results_accuracy), stringResource(R.string.percent, (result.accuracy * 100).roundToInt()))
                        StatRow(stringResource(R.string.judgement_perfect), result.perfect.toString())
                        StatRow(stringResource(R.string.judgement_great), result.great.toString())
                        StatRow(stringResource(R.string.judgement_good), result.good.toString())
                        StatRow(stringResource(R.string.results_missed), result.missed.toString())
                        StatRow(stringResource(R.string.results_best_combo), result.maxCombo.toString())
                    }
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onPlayAgain, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_play_again))
                    }
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_choose_song))
                    }
                }
            }
        }
    }
}

@Composable
private fun PoppingStars(count: Int, animations: Boolean) {
    val scale = remember { Animatable(if (animations) 0.4f else 1f) }
    LaunchedEffect(Unit) {
        if (animations) scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Stars(
        count = count,
        size = 48.dp,
        description = stringResource(R.string.stars_description, count),
        modifier = Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
}

@Composable
private fun StatRow(label: String, value: String) {
    GroupCard {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium)
        }
    }
}
