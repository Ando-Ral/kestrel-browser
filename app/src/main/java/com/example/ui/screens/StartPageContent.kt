package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserProfileEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.OfflinePageEntity
import com.example.data.local.WallpaperPreset
import com.example.engine.FaviconAndSearchService
import com.example.engine.SpeedDialCodec
import com.example.engine.SystemResourceSnapshot
import com.example.ui.SearchSuggestion
import com.example.ui.SearchSuggestionType

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartPageContent(
    settings: BrowserSettings,
    bookmarks: List<BookmarkEntity>,
    offlinePages: List<OfflinePageEntity>,
    profiles: List<BrowserProfileEntity>,
    activeProfileId: String,
    faviconService: FaviconAndSearchService,
    extensionsCount: Int,
    savedPasswordsCount: Int,
    resourceSnapshot: SystemResourceSnapshot,
    isPrivateTab: Boolean,
    currentUserEmail: String?,
    currentUserName: String?,
    onSelectProfile: (BrowserProfileEntity) -> Unit,
    onSearchOrNavigate: (String) -> Unit,
    onAddSpeedDial: (title: String, url: String) -> Unit,
    onRemoveSpeedDial: (String) -> Unit,
    onOpenToolbox: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenOfflineVault: () -> Unit,
    onOpenOfflinePage: (OfflinePageEntity) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAuthForSync: () -> Unit
) {
    var showAddSpeedDialDialog by remember { mutableStateOf(false) }

    val speedDials = remember(settings.speedDialJson) {
        SpeedDialCodec.decode(settings.speedDialJson)
    }

    val customWallpaperBitmap = remember(settings.wallpaperPreset, settings.customWallpaperPath) {
        if (settings.wallpaperPreset == WallpaperPreset.CUSTOM_PHOTO && settings.customWallpaperPath.isNotBlank()) {
            runCatching { BitmapFactory.decodeFile(settings.customWallpaperPath)?.asImageBitmap() }.getOrNull()
        } else null
    }

    val bgTop = MaterialTheme.colorScheme.background
    val cardContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(
        alpha = if (settings.glassBarsEnabled) 0.74f else 1f
    )
    val gradientColors = when (settings.wallpaperPreset) {
        WallpaperPreset.ICE_BLUE -> listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            bgTop.copy(alpha = 0.25f),
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.4f)
        )
        WallpaperPreset.AURORA_CYAN -> listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
            bgTop
        )
        WallpaperPreset.MIDNIGHT_SLATE -> listOf(
            Color(0xFF1E293B).copy(alpha = 0.55f),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
            bgTop
        )
        WallpaperPreset.PURE_MINIMAL, WallpaperPreset.CUSTOM_PHOTO -> listOf(
            bgTop.copy(alpha = 0.05f),
            bgTop.copy(alpha = 0.05f)
        )
    }

    val totalSavedBytes = settings.bytesSavedByAdBlock + settings.bytesSavedByDataSaver
    val savedDataLabel = if (totalSavedBytes >= 1024L * 1024L) {
        "${totalSavedBytes / (1024L * 1024L)} Mo écon."
    } else {
        "${totalSavedBytes / 1024L} Ko écon."
    }

    Box(modifier = Modifier.fillMaxSize().background(bgTop)) {
        if (customWallpaperBitmap != null) {
            val imgMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.wallpaperBlurDp > 0) {
                Modifier.fillMaxSize().blur(settings.wallpaperBlurDp.dp)
            } else {
                Modifier.fillMaxSize()
            }
            Image(
                bitmap = customWallpaperBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = imgMod
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = settings.wallpaperDimAlpha))
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(colors = gradientColors)),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = settings.uiDensity.verticalPaddingDp.dp + 6.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Top Status Bar
            item {
                Row(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${settings.totalAdsBlocked} pubs • $savedDataLabel • ${resourceSnapshot.appUsedMemoryMb} Mo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (currentUserEmail != null) {
                        Surface(
                            onClick = { onSearchOrNavigate("https://mail.google.com") },
                            shape = CircleShape,
                            color = cardContainerColor,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag("start_open_gmail_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Email,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = currentUserName?.takeIf { it.isNotBlank() } ?: "Gmail",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        TextButton(onClick = onOpenAuthForSync) {
                            Icon(Icons.Filled.AccountCircle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Connexion Gmail", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // #86 Profile Switcher Strip (if multiple profiles exist)
            if (profiles.size > 1) {
                item {
                    LazyRow(
                        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(profiles, key = { it.id }) { profile ->
                            FilterChip(
                                selected = profile.id == activeProfileId,
                                onClick = { onSelectProfile(profile) },
                                label = { Text("${profile.badgeEmoji} ${profile.name}") },
                                modifier = Modifier.testTag("start_profile_chip_${profile.id}")
                            )
                        }
                    }
                }
            }

            // Minimalist Breathing Brand & Quick Pills
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = cardContainerColor,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.kestrel_icon_1796231638393),
                                contentDescription = "Logo Kestrel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isPrivateTab) "Kestrel Privé" else "Kestrel",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isPrivateTab) "Mode furtif • Sans historique local" else "Épuré • Chromium • Extensions Desktop",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isPrivateTab) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier.testTag("start_private_stealth_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Navigation privée protégée",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Minimalist Quick Action Pills
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            Surface(
                                onClick = onOpenToolbox,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("start_toolbox_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Build, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    Text("50+ Outils", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        item {
                            MinimalActionPill(
                                icon = Icons.Filled.Extension,
                                label = "$extensionsCount ext.",
                                containerColor = cardContainerColor,
                                onClick = onOpenExtensions
                            )
                        }
                        item {
                            MinimalActionPill(
                                icon = Icons.Filled.Key,
                                label = "$savedPasswordsCount clés",
                                containerColor = cardContainerColor,
                                onClick = onOpenPasswords
                            )
                        }
                        item {
                            MinimalActionPill(
                                icon = Icons.Filled.Download,
                                label = "Fichiers",
                                containerColor = cardContainerColor,
                                onClick = onOpenDownloads
                            )
                        }
                        item {
                            MinimalActionPill(
                                icon = Icons.Filled.Code,
                                label = "DevTools",
                                containerColor = cardContainerColor,
                                onClick = onOpenDevTools
                            )
                        }
                        item {
                            MinimalActionPill(
                                icon = Icons.Filled.Info,
                                label = "À propos",
                                containerColor = cardContainerColor,
                                onClick = onOpenAbout
                            )
                        }
                    }
                }
            }

            // Airy Borderless Speed Dial Grid with Cached Favicons (#25)
            item {
                Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Raccourcis",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = { showAddSpeedDialDialog = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter un raccourci", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 86.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(((speedDials.size + 3) / 4 * 82).coerceIn(82, 230).dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        userScrollEnabled = false
                    ) {
                        items(speedDials, key = { it.id }) { item ->
                            val favicon = remember(item.url) {
                                faviconService.getCachedFavicon(item.url)?.asImageBitmap()
                            }
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = { onSearchOrNavigate(item.url) },
                                        onLongClick = { onRemoveSpeedDial(item.id) }
                                    )
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = cardContainerColor,
                                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (favicon != null) {
                                            Image(
                                                bitmap = favicon,
                                                contentDescription = item.title,
                                                modifier = Modifier.size(26.dp).clip(CircleShape)
                                            )
                                        } else {
                                            Text(
                                                text = item.title.take(1).uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Minimal Favorites List with Favicons (#25)
            if (bookmarks.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Favoris",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Tout voir",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onOpenBookmarks() }.padding(4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cardContainerColor,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                val topBookmarks = bookmarks.take(5)
                                topBookmarks.forEachIndexed { idx, bm ->
                                    val bmFavicon = remember(bm.url) {
                                        faviconService.getCachedFavicon(bm.url)?.asImageBitmap()
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSearchOrNavigate(bm.url) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (bmFavicon != null) {
                                                Image(
                                                    bitmap = bmFavicon,
                                                    contentDescription = bm.title,
                                                    modifier = Modifier.size(18.dp).clip(CircleShape)
                                                )
                                            } else {
                                                Text(
                                                    text = bm.title.take(1).uppercase(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = bm.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = Uri.parse(bm.url).host ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    if (idx < topBookmarks.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Clean Offline Pages Strip
            if (offlinePages.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hors ligne",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Coffre",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onOpenOfflineVault() }.padding(4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cardContainerColor,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                val topOffline = offlinePages.take(3)
                                topOffline.forEachIndexed { idx, page ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenOfflinePage(page) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.DownloadForOffline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = page.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${page.format} • ${page.sizeBytes / 1024} Ko",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (idx < topOffline.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Minimalist Author & About Footer
            item {
                Surface(
                    onClick = onOpenAbout,
                    shape = CircleShape,
                    color = cardContainerColor,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp).testTag("start_about_footer")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Kestrel • Par Ralambomanana Ando • À propos",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showAddSpeedDialDialog) {
        var sdTitle by remember { mutableStateOf("") }
        var sdUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSpeedDialDialog = false },
            title = { Text("Nouveau raccourci") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sdTitle,
                        onValueChange = { sdTitle = it },
                        label = { Text("Nom (ex: GitHub)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sdUrl,
                        onValueChange = { sdUrl = it },
                        label = { Text("URL (ex: github.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (sdUrl.isNotBlank()) {
                            onAddSpeedDial(sdTitle, sdUrl)
                            showAddSpeedDialDialog = false
                        }
                    }
                ) { Text("Ajouter") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSpeedDialDialog = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun MinimalActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun StartSearchSuggestionRow(
    suggestion: SearchSuggestion,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = when (suggestion.type) {
                SearchSuggestionType.BOOKMARK -> Icons.Filled.Bookmark
                SearchSuggestionType.HISTORY -> Icons.Filled.History
                SearchSuggestionType.DIRECT_URL -> Icons.Filled.Public
                SearchSuggestionType.CALCULATOR -> Icons.Filled.Calculate
                SearchSuggestionType.WEB_SEARCH -> Icons.Filled.Search
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = suggestion.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

