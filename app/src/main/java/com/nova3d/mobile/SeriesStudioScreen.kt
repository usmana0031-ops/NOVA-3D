package com.nova3d.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova3d.mobile.director.CharacterProfile
import com.nova3d.mobile.director.Episode
import com.nova3d.mobile.director.ScriptSplitter
import com.nova3d.mobile.director.Series
import com.nova3d.mobile.director.Shot
import com.nova3d.mobile.director.StoryScene
import java.util.UUID

private val SeriesInk = Color(0xFF090B13)
private val SeriesPanel = Color(0xFF141927)
private val SeriesCyan = Color(0xFF56D9E8)
private val SeriesViolet = Color(0xFF9274FF)
private val SeriesMuted = Color(0xFF929AAF)

/**
 * Scene-by-scene production workspace. SeriesJson is persisted by the host per project.
 * Building a shot sends only its brief to the existing offline Director/Studio approval flow.
 */
@Composable
internal fun SeriesStudioScreen(
    series: Series,
    onSeriesChange: (Series) -> Unit,
    onBuildShot: (String) -> Unit
) {
    var script by remember(series.title) { mutableStateOf("") }
    var characterName by remember(series.title) { mutableStateOf("") }
    var characterDescription by remember(series.title) { mutableStateOf("") }
    var selectedEpisodeNumber by remember(series.title) {
        mutableIntStateOf(series.episodes.lastOrNull()?.number ?: 1)
    }
    val selectedEpisode = series.episodes.firstOrNull { it.number == selectedEpisodeNumber }
        ?: series.episodes.lastOrNull()

    Text("SERIES WORKSPACE", color = SeriesMuted, fontSize = 10.sp, letterSpacing = 2.sp)
    Text("Build your story", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text("Create a series bible, split scripts into scenes and shots, then build each shot in the 3D Studio.", color = SeriesMuted, fontSize = 11.sp)
    Spacer(Modifier.height(12.dp))

    Surface(color = SeriesPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("SERIES IDENTITY", color = SeriesCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            OutlinedTextField(
                value = series.title,
                onValueChange = { onSeriesChange(series.copy(title = it.take(80))) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Series title") }
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = series.style,
                onValueChange = { onSeriesChange(series.copy(style = it.take(240))) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3,
                label = { Text("Visual style / genre") },
                placeholder = { Text("Example: cinematic 3D anime, dark fantasy, dramatic lighting") }
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = series.bible,
                onValueChange = { onSeriesChange(series.copy(bible = it.take(2000))) },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 5,
                label = { Text("Story bible / continuity rules") },
                placeholder = { Text("World rules, tone, locations, continuity details...") }
            )
        }
    }

    Spacer(Modifier.height(10.dp))
    Surface(color = SeriesPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("CHARACTER BIBLE", color = SeriesCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            if (series.characters.isEmpty()) {
                Text("No character profiles yet. Add names and descriptions to keep story references together.", color = SeriesMuted, fontSize = 10.sp)
            } else {
                series.characters.forEachIndexed { index, character ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(character.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(character.description, color = SeriesMuted, fontSize = 10.sp)
                        }
                        TextButton(onClick = {
                            onSeriesChange(series.copy(characters = series.characters.filterIndexed { i, _ -> i != index }))
                        }) { Text("Remove", color = Color(0xFFFF7B86), fontSize = 10.sp) }
                    }
                }
            }
            OutlinedTextField(value = characterName, onValueChange = { characterName = it.take(60) },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Character name") })
            OutlinedTextField(value = characterDescription, onValueChange = { characterDescription = it.take(500) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3, label = { Text("Appearance and personality") })
            Button(
                onClick = {
                    val name = characterName.trim()
                    if (name.isNotEmpty()) {
                        onSeriesChange(series.copy(characters = series.characters + CharacterProfile(name, characterDescription.trim())))
                        characterName = ""; characterDescription = ""
                    }
                },
                enabled = characterName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = SeriesViolet)
            ) { Icon(Icons.Default.Add, null); Text("Add character") }
        }
    }

    Spacer(Modifier.height(10.dp))
    Surface(color = SeriesPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("SCRIPT → SCENES → SHOTS", color = SeriesCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Use headings such as SCENE 1, INT. CASTLE or EXT. FOREST. Blank lines separate shot beats.", color = SeriesMuted, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))
            var episodeTitle by remember(series.title) { mutableStateOf("Episode ${(series.episodes.maxOfOrNull { it.number } ?: 0) + 1}") }
            OutlinedTextField(value = episodeTitle, onValueChange = { episodeTitle = it.take(80) },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("New episode title") })
            OutlinedTextField(
                value = script, onValueChange = { script = it.take(20000) },
                modifier = Modifier.fillMaxWidth(), minLines = 6, maxLines = 10,
                label = { Text("Paste episode script") },
                placeholder = { Text("SCENE 1: THE ARRIVAL\n\nA lone hero enters the ruined city...\n\nA shadow moves behind the tower...") }
            )
            Button(
                onClick = {
                    val scenes = ScriptSplitter.split(script)
                    if (scenes.isNotEmpty()) {
                        val number = (series.episodes.maxOfOrNull { it.number } ?: 0) + 1
                        val episode = Episode(number, episodeTitle.trim().ifBlank { "Episode $number" }, scenes)
                        onSeriesChange(series.copy(episodes = series.episodes + episode))
                        selectedEpisodeNumber = number
                        script = ""
                        episodeTitle = "Episode ${number + 1}"
                    }
                },
                enabled = script.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SeriesViolet)
            ) { Icon(Icons.Default.Movie, null); Spacer(Modifier.width(7.dp)); Text("Split script into episode") }
        }
    }

    Spacer(Modifier.height(10.dp))
    Text("EPISODE LIBRARY  •  ${series.episodes.size}", color = SeriesMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    if (series.episodes.isEmpty()) {
        Surface(color = SeriesPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Text("Your episodes will appear here after you split a script.", color = SeriesMuted, modifier = Modifier.padding(14.dp), fontSize = 11.sp)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            series.episodes.forEach { episode ->
                FilterChip(
                    selected = selectedEpisode?.number == episode.number,
                    onClick = { selectedEpisodeNumber = episode.number },
                    label = { Text("EP ${episode.number}", fontSize = 10.sp) }
                )
            }
        }
        selectedEpisode?.let { episode ->
            Surface(color = SeriesPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(episode.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("${episode.scenes.size} scene(s) • ${episode.scenes.sumOf { it.shots.size }} shot(s)", color = SeriesMuted, fontSize = 10.sp)
                    episode.scenes.forEachIndexed { sceneIndex, scene ->
                        Spacer(Modifier.height(10.dp))
                        Text("SCENE ${sceneIndex + 1}  •  ${scene.title}", color = SeriesCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        scene.shots.forEachIndexed { shotIndex, shot ->
                            Surface(color = SeriesInk, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("SHOT ${shotIndex + 1}  •  ${shot.durationSec}s", color = SeriesMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(shot.description, color = Color.White, fontSize = 11.sp)
                                    TextButton(
                                        onClick = {
                                            val characterContext = series.characters.joinToString("; ") { "${it.name}: ${it.description}" }
                                            val brief = buildString {
                                                append("Create a 3D scene for this animated-series shot: ")
                                                append(shot.description)
                                                if (series.style.isNotBlank()) append(". Visual style: ${series.style}.")
                                                if (characterContext.isNotBlank()) append(" Character continuity: ${characterContext.take(700)}.")
                                                if (series.bible.isNotBlank()) append(" Story continuity: ${series.bible.take(500)}.")
                                            }
                                            onBuildShot(brief.take(1800))
                                        },
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, tint = SeriesCyan)
                                        Text("Build shot in Studio", color = SeriesCyan, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text("Saved automatically on this device with the active project. Shot building creates an editable 3D scene brief; animation and final video rendering are separate upcoming stages.", color = SeriesMuted, fontSize = 10.sp)
}
