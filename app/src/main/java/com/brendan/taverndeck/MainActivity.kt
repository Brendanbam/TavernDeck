package com.brendan.taverndeck

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brendan.taverndeck.data.*
import com.brendan.taverndeck.service.DeckOverlayService
import com.brendan.taverndeck.service.HearthstoneAccessibilityService
import com.brendan.taverndeck.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = (application as TavernDeckApplication).repository
        setContent {
            TavernDeckTheme {
                TavernDeckRoot(repo = repo)
            }
        }
    }
}

@Composable
fun TavernDeckRoot(repo: CardRepository) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Overlay" to Icons.Default.Layers,
        "Cards" to Icons.Default.LibraryBooks,
        "Decks" to Icons.Default.Style,
        "Track" to Icons.Default.PlayArrow
    )

    Scaffold(
        containerColor = TavernBg,
        bottomBar = {
            NavigationBar(containerColor = TavernPanel) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (selectedTab) {
                0 -> OverlayScannerScreen(repo)
                1 -> CollectionEditorScreen(repo)
                2 -> DecksAndBuilderScreen(repo)
                3 -> LiveTrackerScreen(repo)
            }
        }
    }
}

@Composable
fun OverlayScannerScreen(repo: CardRepository) {
    val context = LocalContext.current
    val hasOverlayPerm = remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val accConnected by HearthstoneAccessibilityService.isConnected.collectAsState()
    val autoScanning by HearthstoneAccessibilityService.isAutoScanning.collectAsState()
    val lastSummary by HearthstoneAccessibilityService.lastScanSummary.collectAsState()
    val recentScans by repo.recentOcrScans.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("TavernDeck Android", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TavernGold)
            Text(
                "On-device ML Kit OCR collection scanner & floating deck overlay for Pixel Fold / Android tablet.",
                fontSize = 12.sp,
                color = Color(0xFF94A3B8)
            )
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = TavernPanel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Required Permissions (No Root)", fontWeight = FontWeight.Bold, color = Color.White)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Draw Over Hearthstone", fontSize = 13.sp)
                        Button(onClick = {
                            val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            context.startActivity(i)
                        }) { Text(if (hasOverlayPerm.value) "Granted ✓" else "Enable") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Accessibility OCR Service", fontSize = 13.sp)
                        Button(onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }) { Text(if (accConnected) "Connected ✓" else "Enable") }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = TavernPanel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("2. Launch Overlay & Scan Collection", fontWeight = FontWeight.Bold, color = Color.White)
                    Text(lastSummary, fontSize = 12.sp, color = Color(0xFF38BDF8))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                hasOverlayPerm.value = Settings.canDrawOverlays(context)
                                if (hasOverlayPerm.value) {
                                    context.startForegroundService(Intent(context, DeckOverlayService::class.java))
                                    Toast.makeText(context, "Overlay started — open Hearthstone!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Enable Draw Over Apps first", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) { Text("Start Overlay") }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { HearthstoneAccessibilityService.toggleAutoScan() }
                        ) { Text(if (autoScanning) "Stop Auto-Scan" else "Auto-Scan") }
                    }
                }
            }
        }

        if (recentScans.isNotEmpty()) {
            item { Text("Recently Scanned Cards (Tap Cards tab to edit)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TavernGreen) }
            items(recentScans, key = { it.dbfId }) { scan ->
                Card(colors = CardDefaults.cardColors(containerColor = TavernCard), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ManaGem(scan.cost)
                            Text(scan.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text("x${scan.detectedCopies}", color = TavernGold, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionEditorScreen(repo: CardRepository) {
    val context = LocalContext.current
    val collection by repo.collection.collectAsState()
    val dust by repo.dust.collectAsState()
    var search by remember { mutableStateOf("") }
    var selectedCls by remember { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(collection, search, selectedCls) {
        collection.filter { e ->
            (selectedCls == "ALL" || e.cls == selectedCls) &&
                (search.isBlank() || e.name.contains(search, ignoreCase = true))
        }.sortedWith(compareBy<CollectionEntry> { it.cost }.thenBy { it.name })
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("My Collection (${collection.count { it.copies > 0 }} entries)", fontWeight = FontWeight.Bold, color = TavernGold)
                Text("Total copies: ${collection.sumOf { it.copies }} · Dust: $dust", fontSize = 11.sp, color = Color(0xFF94A3B8))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { showAddDialog = true }) { Text("+ Add") }
                OutlinedButton(onClick = {
                    val csv = repo.exportCollectionCsv()
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_TEXT, csv)
                        putExtra(Intent.EXTRA_SUBJECT, "Hearthstone Collection CSV")
                    }
                    context.startActivity(Intent.createChooser(share, "Export Collection CSV"))
                }) { Text("CSV") }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search owned cards...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val classes = listOf("ALL" to "All") + HsClass.entries.map { it.code to it.displayName }
            items(classes) { (code, label) ->
                FilterChip(selected = selectedCls == code, onClick = { selectedCls = code }, label = { Text(label, fontSize = 11.sp) })
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            items(filtered.take(150), key = { it.id }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = TavernCard), shape = RoundedCornerShape(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ManaGem(entry.cost)
                            Column {
                                Text(entry.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${HsClass.fromCode(entry.cls).displayName}${if (entry.version != CardVersion.NORMAL) " · ${entry.version.label}" else ""}",
                                    fontSize = 10.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = { repo.updateCollectionCopies(entry.id, -1) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease")
                            }
                            Text("x${entry.copies}", color = TavernGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            IconButton(onClick = { repo.updateCollectionCopies(entry.id, 1) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Add, contentDescription = "Increase")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var query by remember { mutableStateOf("") }
        val matches = remember(query) {
            if (query.length < 2) emptyList()
            else repo.allCards.filter { !it.isHero && it.name.contains(query, ignoreCase = true) }.take(20)
        }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Card to Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Search 8,342 cards...") }, singleLine = true)
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(matches, key = { it.dbfId }) { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    repo.addOrIncrementCard(c)
                                    Toast.makeText(context, "Added ${c.name}", Toast.LENGTH_SHORT).show()
                                    showAddDialog = false
                                }.padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("[${c.cost}] ${c.name}", fontSize = 12.sp)
                                Text("+ Add", color = TavernGold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
fun DecksAndBuilderScreen(repo: CardRepository) {
    val context = LocalContext.current
    val decks by repo.decks.collectAsState()
    val activeId by repo.activeDeckId.collectAsState()
    var importText by remember { mutableStateOf("") }
    var editingDeck by remember { mutableStateOf<SavedDeck?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = TavernPanel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Import Deck Code", fontWeight = FontWeight.Bold, color = TavernGold)
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        placeholder = { Text("Paste Hearthstone deck code...") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            repo.importDeckCode(importText)
                                .onSuccess {
                                    importText = ""
                                    Toast.makeText(context, "Imported ${it.name}", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Invalid code", Toast.LENGTH_SHORT).show() }
                        }) { Text("Import") }
                        OutlinedButton(onClick = { creatingNew = true }) { Text("+ Build from Owned") }
                    }
                }
            }
        }

        items(decks, key = { it.id }) { deck ->
            val (owned, total, dust) = repo.checkDeckOwnership(deck.code)
            Card(colors = CardDefaults.cardColors(containerColor = TavernPanel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(deck.name, fontWeight = FontWeight.Bold, color = Color.White)
                        if (deck.id == activeId) Text("ACTIVE", fontSize = 10.sp, color = TavernGold, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "${HsClass.fromCode(deck.cls).displayName} · ${deck.format} · $owned/$total Owned${if (dust > 0) " ($dust dust missing)" else ""}",
                        fontSize = 11.sp,
                        color = if (owned >= total) TavernGreen else TavernGold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            repo.selectActiveDeck(deck.id)
                            Toast.makeText(context, "Loaded ${deck.name} into Tracker & Overlay", Toast.LENGTH_SHORT).show()
                        }) { Text("Track") }
                        FilledTonalButton(onClick = { editingDeck = deck }) { Text("Edit List") }
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Hearthstone Deck", deck.code))
                            Toast.makeText(context, "Deck code copied!", Toast.LENGTH_SHORT).show()
                        }) { Text("Copy") }
                    }
                }
            }
        }
    }

    if (editingDeck != null || creatingNew) {
        OwnedDeckEditorDialog(
            repo = repo,
            initialDeck = editingDeck,
            onDismiss = { editingDeck = null; creatingNew = false }
        )
    }
}

@Composable
fun OwnedDeckEditorDialog(repo: CardRepository, initialDeck: SavedDeck?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initialDeck?.name ?: "New Owned Deck") }
    var cls by remember { mutableStateOf(initialDeck?.cls ?: "DK") }
    var format by remember { mutableStateOf(initialDeck?.format ?: "Standard") }
    var search by remember { mutableStateOf("") }

    val initialCards = remember(initialDeck) {
        initialDeck?.let { d ->
            runCatching { DeckstringCodec.decode(d.code).cards }.getOrNull()?.toMap()?.toMutableMap()
        } ?: mutableMapOf()
    }
    var cardCounts by remember { mutableStateOf(initialCards.toMap()) }

    val ownedMap = remember(repo.collection.collectAsState().value) { repo.ownedCopiesByName() }
    val ownedPool = remember(ownedMap, cls, search) {
        repo.allCards.filter { c ->
            !c.isHero &&
                (c.cls == cls || c.cls == "NE") &&
                (ownedMap[c.name.lowercase()] ?: 0) > 0 &&
                (search.isBlank() || c.name.contains(search, ignoreCase = true))
        }.distinctBy { it.name.lowercase() }
            .sortedWith(compareBy<CardInfo> { it.cost }.thenBy { it.name })
            .take(80)
    }

    val totalCards = cardCounts.values.sum()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Deck ($totalCards/30 Owned)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Deck Name") }, singleLine = true)
                OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Filter your owned cards...") }, singleLine = true)
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(ownedPool, key = { it.dbfId }) { c ->
                        val have = ownedMap[c.name.lowercase()] ?: 0
                        val cap = minOf(have, c.maxDeckCopies)
                        val used = cardCounts[c.dbfId] ?: 0
                        Row(
                            Modifier.fillMaxWidth().background(TavernCard, RoundedCornerShape(8.dp)).padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("[${c.cost}] ${c.name}", fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    if (used > 0) {
                                        val next = cardCounts.toMutableMap()
                                        if (used == 1) next.remove(c.dbfId) else next[c.dbfId] = used - 1
                                        cardCounts = next
                                    }
                                }) { Text("-") }
                                Text("$used/$cap", fontSize = 11.sp, color = TavernGold)
                                TextButton(onClick = {
                                    if (used < cap && totalCards < 30) {
                                        val next = cardCounts.toMutableMap()
                                        next[c.dbfId] = used + 1
                                        cardCounts = next
                                    }
                                }) { Text("+") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (cardCounts.isNotEmpty()) {
                    repo.saveOrUpdateDeck(initialDeck?.id, name, cls, format, cardCounts.entries.map { it.key to it.value })
                    Toast.makeText(context, "Saved deck & generated Hearthstone code!", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun LiveTrackerScreen(repo: CardRepository) {
    val cards by repo.liveTrackerCards.collectAsState()
    val totalRem = cards.sumOf { it.remaining }
    val totalInit = cards.sumOf { it.total }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Remaining: $totalRem/$totalInit", fontWeight = FontWeight.Bold, color = TavernGold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { repo.undoLastDraw() }) { Text("Undo") }
                OutlinedButton(onClick = { repo.resetActiveDeck() }) { Text("Reset") }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val ordered = cards.filter { it.remaining > 0 } + cards.filter { it.remaining == 0 }
            items(ordered, key = { it.dbfId }) { c ->
                val prob = DeckstringCodec.hypergeometricDrawProb(c.remaining, totalRem, 1)
                Card(
                    colors = CardDefaults.cardColors(containerColor = if (c.remaining > 0) TavernCard else Color(0xFF10151E)),
                    modifier = Modifier.fillMaxWidth().clickable { repo.markCardDrawn(c.dbfId) }
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ManaGem(c.cost)
                            Text(c.name, fontSize = 13.sp, color = if (c.remaining > 0) Color.White else Color.Gray)
                        }
                        Text("${String.format("%.1f%%", prob)}  x${c.remaining}", fontSize = 12.sp, color = Color(0xFF38BDF8))
                    }
                }
            }
        }
    }
}

@Composable
fun ManaGem(cost: Int) {
    Box(
        modifier = Modifier.size(24.dp).clip(CircleShape).background(TavernMana),
        contentAlignment = Alignment.Center
    ) {
        Text("$cost", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
