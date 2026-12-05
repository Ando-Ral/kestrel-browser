package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.RssArticleEntity
import com.example.data.local.RssFeedEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RssReaderScreen(
    feeds: List<RssFeedEntity>,
    articles: List<RssArticleEntity>,
    suggestedFeedUrl: String?,
    onSubscribeFeed: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDeleteFeed: (RssFeedEntity) -> Unit,
    onToggleArticleRead: (RssArticleEntity, Boolean) -> Unit,
    onMarkFeedAllRead: (String) -> Unit,
    onOpenArticleUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedFeedId by remember { mutableStateOf<String?>(null) }
    var unreadOnly by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newFeedUrl by remember(suggestedFeedUrl) { mutableStateOf(suggestedFeedUrl.orEmpty()) }

    val feedTitleMap = remember(feeds) { feeds.associateBy({ it.id }, { it.title }) }

    val filteredArticles = remember(articles, selectedFeedId, unreadOnly) {
        articles.filter { art ->
            (selectedFeedId == null || art.feedId == selectedFeedId) &&
                (!unreadOnly || !art.isRead)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Lecteur RSS (${feeds.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("rss_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    if (selectedFeedId != null) {
                        IconButton(onClick = { onMarkFeedAllRead(selectedFeedId!!) }) {
                            Icon(Icons.Filled.DoneAll, contentDescription = "Tout marquer comme lu")
                        }
                    }
                    IconButton(onClick = onRefreshAll, modifier = Modifier.testTag("rss_refresh_btn")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualiser les flux")
                    }
                    IconButton(onClick = { showAddDialog = true }, modifier = Modifier.testTag("rss_add_btn")) {
                        Icon(Icons.Filled.Add, contentDescription = "Ajouter un flux RSS")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!suggestedFeedUrl.isNullOrBlank() && feeds.none { it.feedUrl == suggestedFeedUrl }) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.RssFeed, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Flux détecté sur l'onglet actif", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(suggestedFeedUrl, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(onClick = { onSubscribeFeed(suggestedFeedUrl) }) {
                            Text("S'abonner")
                        }
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = unreadOnly,
                        onClick = { unreadOnly = !unreadOnly },
                        label = { Text("Non lus") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedFeedId == null,
                        onClick = { selectedFeedId = null },
                        label = { Text("Tous (${articles.size})") }
                    )
                }
                items(feeds, key = { it.id }) { feed ->
                    val unread = articles.count { it.feedId == feed.id && !it.isRead }
                    FilterChip(
                        selected = selectedFeedId == feed.id,
                        onClick = { selectedFeedId = if (selectedFeedId == feed.id) null else feed.id },
                        label = { Text("${feed.title} ($unread)") },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (selectedFeedId == feed.id) selectedFeedId = null
                                    onDeleteFeed(feed)
                                },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Supprimer flux", modifier = Modifier.size(14.dp))
                            }
                        }
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (filteredArticles.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.RssFeed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text(
                                text = if (feeds.isEmpty()) "Aucun abonnement RSS pour le moment." else "Aucun article à afficher.",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Ajoutez l'URL d'un flux RSS ou Atom (ex: https://www.lemonde.fr/rss/une.xml) pour lire vos actualités sans publicité.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = { showAddDialog = true }) {
                                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ajouter un flux RSS")
                            }
                        }
                    }
                } else {
                    items(filteredArticles, key = { it.id }) { article ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (article.isRead) {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rss_article_${article.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = feedTitleMap[article.feedId] ?: "RSS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (article.publishedLabel.isNotBlank()) {
                                        Text(
                                            text = article.publishedLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = article.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (article.isRead) FontWeight.Normal else FontWeight.Bold
                                )
                                if (article.summary.isNotBlank()) {
                                    Text(
                                        text = article.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = {
                                            onToggleArticleRead(article, true)
                                            onOpenArticleUrl(article.link)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Lire l'article")
                                    }
                                    OutlinedButton(
                                        onClick = { onToggleArticleRead(article, !article.isRead) }
                                    ) {
                                        Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (article.isRead) "Non lu" else "Lu")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Ajouter un flux RSS / Atom") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Collez l'adresse XML du flux RSS ou Atom à suivre :", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = newFeedUrl,
                        onValueChange = { newFeedUrl = it },
                        label = { Text("URL du flux") },
                        placeholder = { Text("https://example.com/feed.xml") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("rss_url_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubscribeFeed(newFeedUrl)
                        newFeedUrl = ""
                        showAddDialog = false
                    },
                    modifier = Modifier.testTag("rss_confirm_subscribe_btn")
                ) {
                    Text("S'abonner")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Annuler") }
            }
        )
    }
}
