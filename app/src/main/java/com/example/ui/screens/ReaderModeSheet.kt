package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderHighlightEntity
import com.example.engine.ReaderArticleResult
import com.example.engine.ReaderTtsController
import com.example.ui.theme.InterFamily
import com.example.ui.theme.JetBrainsMonoFamily

enum class ReaderPaperTheme(val labelFr: String, val bg: Color, val fg: Color) {
    PAPER("Papier", Color(0xFFFAFAFA), Color(0xFF18181B)),
    SEPIA("Sépia", Color(0xFFF6EED9), Color(0xFF3E3021)),
    NIGHT("Nuit", Color(0xFF111114), Color(0xFFE4E4E7))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderModeFullScreenDialog(
    article: ReaderArticleResult,
    ttsController: ReaderTtsController,
    initialFontChoice: ReaderFontChoice,
    initialLineHeightScale: Float,
    initialColumnMaxDp: Int,
    highlights: List<ReaderHighlightEntity>,
    onChangeFontChoice: (ReaderFontChoice) -> Unit,
    onChangeLineHeight: (Float) -> Unit,
    onChangeColumnMaxDp: (Int) -> Unit,
    onToggleHighlight: (paragraphText: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isSpeaking by ttsController.isSpeaking.collectAsStateWithLifecycle()
    val speechRate by ttsController.speechRate.collectAsStateWithLifecycle()

    var paperTheme by remember { mutableStateOf(ReaderPaperTheme.SEPIA) }
    var fontSizeSp by remember { mutableFloatStateOf(17f) }
    var fontChoice by remember(initialFontChoice) { mutableStateOf(initialFontChoice) }
    var lineHeightScale by remember(initialLineHeightScale) { mutableFloatStateOf(initialLineHeightScale) }
    var columnMaxDp by remember(initialColumnMaxDp) { mutableIntStateOf(initialColumnMaxDp) }

    val activeFontFamily: FontFamily = when (fontChoice) {
        ReaderFontChoice.SANS -> InterFamily
        ReaderFontChoice.SERIF -> FontFamily.Serif
        ReaderFontChoice.MONO -> JetBrainsMonoFamily
    }
    val highlightedTexts = remember(highlights) { highlights.map { it.text }.toSet() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            containerColor = paperTheme.bg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = paperTheme.bg,
                        titleContentColor = paperTheme.fg,
                        navigationIconContentColor = paperTheme.fg,
                        actionIconContentColor = paperTheme.fg
                    ),
                    title = {
                        Column {
                            Text(
                                text = "Mode Lecture",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${article.wordCount} mots • ~${article.readingMinutes} min • ${highlights.size} note(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = paperTheme.fg.copy(alpha = 0.7f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_reader_btn")) {
                            Icon(Icons.Filled.Close, contentDescription = "Quitter le mode lecture")
                        }
                    },
                    actions = {
                        IconButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(13f) }) {
                            Icon(Icons.Filled.TextDecrease, contentDescription = "Réduire la police")
                        }
                        IconButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(26f) }) {
                            Icon(Icons.Filled.TextIncrease, contentDescription = "Agrandir la police")
                        }
                        IconButton(
                            onClick = {
                                if (isSpeaking) {
                                    ttsController.stop()
                                } else {
                                    ttsController.speak("${article.title}. " + article.paragraphs.joinToString(". "))
                                }
                            },
                            modifier = Modifier.testTag("reader_tts_btn")
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = if (isSpeaking) "Arrêter la lecture audio" else "Lire à voix haute"
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(paperTheme.bg)
                    .padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = paperTheme.bg,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReaderPaperTheme.entries.forEach { t ->
                                FilterChip(
                                    selected = paperTheme == t,
                                    onClick = { paperTheme = t },
                                    label = { Text(t.labelFr) }
                                )
                            }
                            ReaderFontChoice.entries.forEach { fc ->
                                FilterChip(
                                    selected = fontChoice == fc,
                                    onClick = {
                                        fontChoice = fc
                                        onChangeFontChoice(fc)
                                    },
                                    label = { Text(fc.labelFr.substringBefore(' ')) }
                                )
                            }
                            listOf(540 to "Étroit", 680 to "Normal", 860 to "Large").forEach { (w, lbl) ->
                                FilterChip(
                                    selected = columnMaxDp == w,
                                    onClick = {
                                        columnMaxDp = w
                                        onChangeColumnMaxDp(w)
                                    },
                                    label = { Text(lbl) }
                                )
                            }
                            listOf(1.0f to "1x", 1.25f to "1.25x", 1.5f to "1.5x").forEach { (r, label) ->
                                FilterChip(
                                    selected = kotlin.math.abs(speechRate - r) < 0.05f,
                                    onClick = { ttsController.setRate(r) },
                                    leadingIcon = { Icon(Icons.Filled.VolumeUp, null, Modifier.size(14.dp)) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Interligne ${String.format("%.1fx", lineHeightScale)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = paperTheme.fg.copy(alpha = 0.75f)
                            )
                            Slider(
                                value = lineHeightScale,
                                onValueChange = { lineHeightScale = it },
                                onValueChangeFinished = { onChangeLineHeight(lineHeightScale) },
                                valueRange = 1.15f..2.05f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                HorizontalDivider(color = paperTheme.fg.copy(alpha = 0.14f))

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = columnMaxDp.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            text = article.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = activeFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = paperTheme.fg
                        )
                        if (article.byline.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = article.byline,
                                style = MaterialTheme.typography.labelMedium,
                                color = paperTheme.fg.copy(alpha = 0.72f)
                            )
                        }
                        Text(
                            text = "${article.url} • Touchez un paragraphe pour le surligner",
                            style = MaterialTheme.typography.labelSmall,
                            color = paperTheme.fg.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    items(article.paragraphs) { para ->
                        val isHeading = para.startsWith("• ")
                        val cleanPara = if (isHeading) para.removePrefix("• ") else para
                        val isHighlighted = cleanPara in highlightedTexts
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isHighlighted) Color(0x40FACC15) else Color.Transparent
                                )
                                .clickable { onToggleHighlight(cleanPara) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = cleanPara,
                                fontFamily = activeFontFamily,
                                fontSize = if (isHeading) (fontSizeSp + 3f).sp else fontSizeSp.sp,
                                lineHeight = (fontSizeSp * lineHeightScale).sp,
                                fontWeight = if (isHeading) FontWeight.SemiBold else FontWeight.Normal,
                                color = paperTheme.fg,
                                modifier = Modifier.weight(1f)
                            )
                            if (isHighlighted) {
                                Icon(
                                    Icons.Filled.BookmarkAdd,
                                    contentDescription = "Surligné",
                                    tint = Color(0xFFCA8A04),
                                    modifier = Modifier.size(16.dp).padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
