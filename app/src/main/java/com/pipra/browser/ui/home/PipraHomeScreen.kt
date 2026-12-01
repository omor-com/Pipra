package com.pipra.browser.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.pipra.browser.Bookmark
import com.pipra.browser.DomainUtils
import com.pipra.browser.HistoryEntry
import com.pipra.browser.InstalledExtensionInfo
import com.pipra.browser.PomodoroSessionState
import com.pipra.browser.PrivacyStatsSnapshot
import com.pipra.browser.Store
import com.pipra.browser.ui.theme.PipraColors
import com.pipra.browser.ui.theme.PipraIcons
import kotlin.math.absoluteValue

data class PipraHomeState(
    val isPrivate: Boolean = false,
    val activeEngine: String = Store.DEFAULT_SEARCH_ENGINE,
    val availableEngines: List<String> = Store.SEARCH_ENGINES.keys.toList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val recentHistory: List<HistoryEntry> = emptyList(),
    val privacyStats: PrivacyStatsSnapshot = PrivacyStatsSnapshot(),
    val pomodoro: PomodoroSessionState = PomodoroSessionState(),
    val extensions: List<InstalledExtensionInfo> = emptyList()
)

private data class HomeShortcut(
    val title: String,
    val url: String,
    val bookmark: Bookmark? = null
)

private val DEFAULT_STARTER_SHORTCUTS = listOf(
    HomeShortcut("Mozilla Add-ons", "https://addons.mozilla.org/en-US/android/"),
    HomeShortcut("Wikipedia", "https://www.wikipedia.org/"),
    HomeShortcut("DuckDuckGo", "https://duckduckgo.com/"),
    HomeShortcut("GitHub", "https://github.com/")
)

private val SHORTCUT_PALETTE = listOf(
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFF7C3AED),
    Color(0xFFD97706),
    Color(0xFFDC2626),
    Color(0xFF0284C7),
    Color(0xFF16A34A),
    Color(0xFFDB2777)
)

@Composable
fun PipraHomeScreen(
    state: PipraHomeState,
    onSearchSubmit: (String) -> Unit,
    onSelectEngine: (String) -> Unit,
    onAddCustomEngine: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenOfflineBookmark: (Bookmark) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenExtensions: () -> Unit,
    onTriggerExtension: (String) -> Unit,
    onOpenFocusMode: () -> Unit,
    onOpenPrivacyStats: () -> Unit,
    onOpenGame: () -> Unit,
    onOpenSettings: () -> Unit,
    onTogglePrivateWindow: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var engineMenuExpanded by remember { mutableStateOf(false) }

    val topGlowColor = if (state.isPrivate) {
        Color(0xFF4F46E5).copy(alpha = 0.22f)
    } else {
        PipraColors.ElectricBlue.copy(alpha = 0.11f)
    }
    val baseBg = if (state.isPrivate) Color(0xFF080A0F) else PipraColors.MatteBlack
    val cardBg = if (state.isPrivate) Color(0xFF131724) else PipraColors.Charcoal
    val borderCol = if (state.isPrivate) Color(0xFF2B3146) else PipraColors.SilverBorder
    val titleCol = if (state.isPrivate) Color(0xFFF3F4F6) else PipraColors.SilverPrimary
    val mutedCol = if (state.isPrivate) Color(0xFF9CA3AF) else PipraColors.SilverMuted
    val accentCol = if (state.isPrivate) Color(0xFF818CF8) else PipraColors.ElectricBlueLight

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(topGlowColor, baseBg, baseBg)
                )
            )
            .testTag("pipra_home_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Header Brand Row + Private Window Switch
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (state.isPrivate) Color(0xFF312E81) else PipraColors.CardElevated,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (state.isPrivate) {
                                Icon(
                                    imageVector = PipraIcons.VisibilityOff,
                                    contentDescription = "Private Window",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Image(
                                    painter = painterResource(R.drawable.ic_pipra_ant_mark),
                                    contentDescription = "Pipra Logo",
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (state.isPrivate) "Private Browsing" else "Pipra",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = titleCol,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accentCol.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accentCol.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = if (state.isPrivate) "ISOLATED" else "v5.0",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accentCol,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = if (state.isPrivate) {
                                "Separate :incognito process · erased on close"
                            } else {
                                "Fast GeckoView engine · Shields & Extensions"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = mutedCol,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        onClick = onTogglePrivateWindow,
                        shape = RoundedCornerShape(999.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_private_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.isPrivate) Icons.Default.Close else PipraIcons.VisibilityOff,
                                contentDescription = if (state.isPrivate) "Close private window" else "Open private window",
                                tint = accentCol,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isPrivate) "Exit" else "Private",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = titleCol,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 2. Live Privacy Shield Summary Pill or Private Isolation Info
            item {
                if (state.isPrivate) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF15192B),
                        border = BorderStroke(1.dp, Color(0xFF312E81)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = PipraIcons.VerifiedUser,
                                contentDescription = null,
                                tint = Color(0xFF818CF8),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "History, cookies, form data, and site permissions are never saved in Private mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD1D5DB)
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = onOpenPrivacyStats,
                        shape = RoundedCornerShape(14.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_shield_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = PipraIcons.VerifiedUser,
                                contentDescription = "Privacy Shield Stats",
                                tint = PipraColors.Success,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${state.privacyStats.totalBlocked} trackers & ads blocked · ${state.privacyStats.httpsUpgrades} HTTPS upgrades",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = titleCol,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Stats",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accentCol
                            )
                        }
                    }
                }
            }

            // 3. Firefox-Inspired Hero Search Box with Engine Picker
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    border = BorderStroke(1.5.dp, accentCol.copy(alpha = 0.55f)),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Surface(
                                onClick = { engineMenuExpanded = true },
                                shape = RoundedCornerShape(14.dp),
                                color = accentCol.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_engine_picker_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search engine: ${state.activeEngine}",
                                        tint = accentCol,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = state.activeEngine.take(8),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = accentCol,
                                        maxLines = 1
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = engineMenuExpanded,
                                onDismissRequest = { engineMenuExpanded = false }
                            ) {
                                state.availableEngines.forEach { engine ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (engine == state.activeEngine) "✓ $engine" else engine,
                                                fontWeight = if (engine == state.activeEngine) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            engineMenuExpanded = false
                                            onSelectEngine(engine)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("+ Custom search URL…") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                    },
                                    onClick = {
                                        engineMenuExpanded = false
                                        onAddCustomEngine()
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search with ${state.activeEngine} or enter URL",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = mutedCol,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = titleCol),
                                cursorBrush = SolidColor(accentCol),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val clean = query.trim()
                                        if (clean.isNotEmpty()) {
                                            onSearchSubmit(clean)
                                            query = ""
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_search_input")
                            )
                        }

                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.testTag("home_search_clear_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = mutedCol,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                val clean = query.trim()
                                if (clean.isNotEmpty()) {
                                    onSearchSubmit(clean)
                                    query = ""
                                }
                            },
                            shape = CircleShape,
                            color = accentCol,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("home_search_go_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Search or Go",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Active Pomodoro Focus Banner (if running)
            if (state.pomodoro.isRunning()) {
                item {
                    Card(
                        onClick = onOpenFocusMode,
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = PipraColors.Success.copy(alpha = 0.14f)),
                        border = BorderStroke(1.dp, PipraColors.Success.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = PipraIcons.Schedule,
                                contentDescription = "Active Focus Session",
                                tint = PipraColors.Success,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Focus Pomodoro Active · ${state.pomodoro.remainingMinutes()}m left",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = titleCol
                                )
                                Text(
                                    text = "Blocking: ${state.pomodoro.blockedHosts.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mutedCol,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 5. Shortcuts Grid (Bookmarks or Starter Sites)
            if (!state.isPrivate) {
                val shortcuts = if (state.bookmarks.isNotEmpty()) {
                    state.bookmarks.take(8).map { HomeShortcut(it.title.ifBlank { DomainUtils.extractHostFromUrl(it.url) ?: it.url }, it.url, it) }
                } else {
                    DEFAULT_STARTER_SHORTCUTS
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (state.bookmarks.isNotEmpty()) "Bookmarks & Shortcuts" else "Quick Shortcuts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = titleCol
                            )
                            TextButton(onClick = onOpenBookmarks) {
                                Text("Manage", color = accentCol)
                            }
                        }

                        shortcuts.chunked(4).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { item ->
                                    ShortcutTile(
                                        shortcut = item,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        titleCol = titleCol,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val bm = item.bookmark
                                            if (bm != null && bm.hasOfflineCopy) {
                                                onOpenOfflineBookmark(bm)
                                            } else {
                                                onOpenUrl(item.url)
                                            }
                                        }
                                    )
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // 6. Jump Back In (Recent History)
                if (state.recentHistory.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Jump Back In",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = titleCol
                                )
                                TextButton(onClick = onOpenHistory) {
                                    Text("History", color = accentCol)
                                }
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.recentHistory.take(8)) { entry ->
                                    val host = DomainUtils.extractHostFromUrl(entry.url) ?: entry.url
                                    Card(
                                        onClick = { onOpenUrl(entry.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = cardBg),
                                        border = BorderStroke(1.dp, borderCol),
                                        modifier = Modifier.width(176.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = entry.title.ifBlank { host },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = titleCol,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = host,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mutedCol,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Quick Browser & Privacy Tools Grid
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Tools & Privacy",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = titleCol
                        )

                        val extLabel = if (state.extensions.isNotEmpty()) {
                            "Add-ons (${state.extensions.count { it.enabled }})"
                        } else {
                            "Add-ons"
                        }
                        val tools = listOf(
                            Triple("Bookmarks", PipraIcons.Bookmark, onOpenBookmarks),
                            Triple("History", PipraIcons.History, onOpenHistory),
                            Triple("Downloads", PipraIcons.Download, onOpenDownloads),
                            Triple(extLabel, PipraIcons.Extension, onOpenExtensions),
                            Triple("Focus", PipraIcons.Schedule, onOpenFocusMode),
                            Triple("Shields", PipraIcons.BarChart, onOpenPrivacyStats),
                            Triple("Ant Dash", PipraIcons.SportsEsports, onOpenGame),
                            Triple("Settings", Icons.Default.Settings, onOpenSettings)
                        )

                        tools.chunked(4).forEach { rowTools ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTools.forEach { (label, icon, action) ->
                                    QuickToolButton(
                                        label = label,
                                        icon = icon,
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        titleCol = titleCol,
                                        accentCol = accentCol,
                                        modifier = Modifier.weight(1f),
                                        onClick = action
                                    )
                                }
                            }
                        }
                    }
                }

                // 8. Active Extensions Quick Launch Bar
                val activeExts = state.extensions.filter { it.enabled }
                if (activeExts.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Installed Add-ons",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = titleCol
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeExts.forEach { ext ->
                                    Surface(
                                        onClick = { onTriggerExtension(ext.id) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = cardBg,
                                        border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f)),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = PipraIcons.Extension,
                                                contentDescription = ext.name,
                                                tint = accentCol,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (ext.badgeText.isNotBlank()) "${ext.name} (${ext.badgeText})" else ext.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = titleCol,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ShortcutTile(
    shortcut: HomeShortcut,
    cardBg: Color,
    borderCol: Color,
    titleCol: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val host = DomainUtils.extractHostFromUrl(shortcut.url) ?: shortcut.title
    val initial = (shortcut.title.firstOrNull() ?: host.firstOrNull() ?: 'W').uppercaseChar().toString()
    val tintColor = SHORTCUT_PALETTE[host.hashCode().absoluteValue % SHORTCUT_PALETTE.size]
    val hasOffline = shortcut.bookmark?.hasOfflineCopy == true

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBg,
                border = BorderStroke(1.dp, borderCol),
                modifier = Modifier.size(50.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tintColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initial,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = tintColor
                    )
                }
            }
            if (hasOffline) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(PipraColors.Success)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.labelSmall,
            color = titleCol,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun QuickToolButton(
    label: String,
    icon: ImageVector,
    cardBg: Color,
    borderCol: Color,
    titleCol: Color,
    accentCol: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentCol,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = titleCol,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
