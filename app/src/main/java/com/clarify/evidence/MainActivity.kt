package com.clarify.evidence

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import com.clarify.evidence.data.ExhibitListing
import com.clarify.evidence.media.Imaging
import com.clarify.evidence.media.VideoFrames
import com.clarify.evidence.ui.ClarifyTheme
import com.clarify.evidence.ui.DetailScreen
import com.clarify.evidence.ui.EmptyHint
import com.clarify.evidence.ui.Hairline
import com.clarify.evidence.ui.PanelHeader
import com.clarify.evidence.ui.RibbonDivider
import com.clarify.evidence.ui.SmallAction
import com.clarify.evidence.ui.StatusStrip
import com.clarify.evidence.ui.ToolButton
import com.clarify.evidence.ui.WbGlyph
import com.clarify.evidence.ui.WbIcon
import com.clarify.evidence.ui.WbTag
import com.clarify.evidence.ui.Workbench
import com.clarify.evidence.ui.WorkbenchButton
import com.clarify.evidence.ui.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ClarifyTheme {
                ClarifyApp()
            }
        }
    }
}

private enum class SortOrder(val label: String) {
    RECENT("Newest first"),
    NAME("Name A–Z")
}

@Composable
private fun ClarifyApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { EvidenceStore(context.applicationContext) }

    var listings by remember { mutableStateOf<List<ExhibitListing>>(emptyList()) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(SortOrder.RECENT) }

    fun reload() {
        scope.launch {
            listings = withContext(Dispatchers.IO) { store.listings() }
        }
    }

    LaunchedEffect(Unit) { reload() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = "Copying the source into protected storage and computing SHA-256…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { store.ingest(uri, context.contentResolver.getType(uri)) }
            }
            busy = false
            result.onSuccess { imported ->
                status = "Imported and hashed: ${imported.name}"
                listings = withContext(Dispatchers.IO) { store.listings() }
                selectedId = imported.id
            }.onFailure {
                status = "Import failed: ${it.message}"
            }
        }
    }

    val visible = listings
        .filter { listing ->
            query.isBlank() ||
                listing.item.name.contains(query, ignoreCase = true) ||
                listing.item.sha256.contains(query, ignoreCase = true) ||
                listing.item.kind.contains(query, ignoreCase = true)
        }
        .sortedWith(
            if (sort == SortOrder.RECENT) {
                compareByDescending { it.item.ingestedAt }
            } else {
                compareBy { it.item.name.lowercase() }
            }
        )

    val current = listings.firstOrNull { it.item.id == selectedId }?.item
    if (current != null) {
        DetailScreen(
            initial = current,
            store = store,
            onBack = {
                selectedId = null
                reload()
            }
        )
        return
    }

    val version = remember { EvidenceStore.appVersion(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Workbench.Window)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(Workbench.Chrome)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "CLARIFY",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 3.sp,
                    color = Workbench.Text
                )
                Text(
                    "FORENSIC MEDIA WORKBENCH",
                    fontSize = 7.5.sp,
                    letterSpacing = 1.7.sp,
                    color = Workbench.Faint
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                WbTag("v$version", Workbench.Muted)
                Spacer(Modifier.height(3.dp))
                Text(
                    "ON-DEVICE",
                    fontSize = 7.sp,
                    letterSpacing = 0.8.sp,
                    color = Workbench.Faint
                )
            }
        }

        Hairline()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(Workbench.Ribbon)
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolButton(
                glyph = WbGlyph.IMPORT,
                label = "Import",
                enabled = !busy,
                onClick = { picker.launch(arrayOf("image/*", "video/*")) }
            )
            RibbonDivider()
            ToolButton(
                glyph = WbGlyph.HISTORY,
                label = "Refresh",
                enabled = !busy,
                onClick = ::reload
            )
            ToolButton(
                glyph = if (sort == SortOrder.RECENT) WbGlyph.DOWN else WbGlyph.UP,
                label = if (sort == SortOrder.RECENT) "Recent" else "A–Z",
                onClick = {
                    sort = if (sort == SortOrder.RECENT) SortOrder.NAME else SortOrder.RECENT
                }
            )
            Spacer(Modifier.weight(1f))
            if (busy) {
                Row(
                    modifier = Modifier.padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier.width(46.dp).height(2.dp),
                        color = Workbench.Accent,
                        trackColor = Workbench.Border
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "HASHING",
                        fontSize = 7.5.sp,
                        letterSpacing = 0.6.sp,
                        color = Workbench.Accent
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(Workbench.PanelRaised)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WbIcon(WbGlyph.SEARCH, size = 13.dp, tint = Workbench.Faint)
            Spacer(Modifier.width(7.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Workbench.Text, fontSize = 11.sp),
                cursorBrush = SolidColor(Workbench.Accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "Search exhibits by name, type or SHA-256…",
                                fontSize = 11.sp,
                                color = Workbench.Faint
                            )
                        }
                        inner()
                    }
                }
            )
            if (query.isNotEmpty()) {
                WbIcon(
                    WbGlyph.CLOSE,
                    size = 13.dp,
                    tint = Workbench.Muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .clickable { query = "" }
                        .padding(3.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            SmallAction(
                label = sort.label.uppercase(),
                onClick = {
                    sort = if (sort == SortOrder.RECENT) SortOrder.NAME else SortOrder.RECENT
                },
                tone = Workbench.Accent
            )
        }

        PanelHeader("Project exhibits") {
            Text(
                "${visible.size} ${if (visible.size == 1) "EXHIBIT" else "EXHIBITS"}",
                fontSize = 8.5.sp,
                fontFamily = Workbench.Monospace,
                color = Workbench.Faint
            )
        }

        if (visible.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WbIcon(WbGlyph.IMAGE, size = 34.dp, tint = Workbench.Faint)
                    Spacer(Modifier.height(12.dp))
                    if (query.isBlank()) {
                        EmptyHint(
                            title = "No exhibits in this project",
                            body = "Import a photo or video from the system picker. Clarify copies the " +
                                "source once, hashes it during the copy, and never writes to it again."
                        )
                        Spacer(Modifier.height(8.dp))
                        WorkbenchButton(
                            label = "Import evidence",
                            glyph = WbGlyph.IMPORT,
                            enabled = !busy,
                            onClick = { picker.launch(arrayOf("image/*", "video/*")) }
                        )
                    } else {
                        EmptyHint(
                            title = "No matching exhibits",
                            body = "Nothing in this project matches \"$query\"."
                        )
                        Spacer(Modifier.height(4.dp))
                        SmallAction("CLEAR SEARCH", { query = "" }, tone = Workbench.Accent)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 6.dp)
            ) {
                items(visible, key = { it.item.id }) { listing ->
                    ExhibitRow(
                        store = store,
                        listing = listing,
                        onOpen = { selectedId = listing.item.id }
                    )
                    Hairline(Workbench.Border.copy(alpha = 0.6f))
                }
            }
        }

        StatusStrip(
            left = status ?: "ORIGINALS ARE WRITTEN ONCE AND HASHED DURING THE COPY",
            right = "${listings.size} EXHIBITS · ${listings.sumOf { it.chain.size }} CHAIN STEPS",
            tone = when {
                status == null -> Workbench.Muted
                status!!.contains("failed", true) -> Workbench.Danger
                else -> Workbench.Accent
            }
        )
    }
}

@Composable
private fun ExhibitRow(
    store: EvidenceStore,
    listing: ExhibitListing,
    onOpen: () -> Unit
) {
    val item = listing.item
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Workbench.Panel)
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExhibitThumbnail(store = store, item = item)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Workbench.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                WbTag(
                    if (item.kind == "video") "VIDEO" else "IMAGE",
                    if (item.kind == "video") Workbench.Warning else Workbench.Accent
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                buildString {
                    append(item.kind.uppercase())
                    item.width?.let { width -> append(" · ${width} × ${item.height ?: "?"}") }
                    item.durationMs?.let { append(" · ${EvidenceStore.formatDuration(it)}") }
                    item.frameRate?.let { append(String.format(Locale.US, " · %.2f fps", it)) }
                    append(" · ${formatBytes(item.sizeBytes)}")
                },
                fontSize = 8.5.sp,
                fontFamily = Workbench.Monospace,
                color = Workbench.Faint,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "CHAIN ${listing.chain.size} · ${listing.activeFilters} ACTIVE",
                    fontSize = 8.sp,
                    fontFamily = Workbench.Monospace,
                    color = if (listing.chain.isEmpty()) Workbench.Faint else Workbench.Accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "SHA ${item.sha256.take(10)}…",
                    fontSize = 8.sp,
                    fontFamily = Workbench.Monospace,
                    color = Workbench.Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text("›", fontSize = 18.sp, color = Workbench.BorderStrong)
    }
}

@Composable
private fun ExhibitThumbnail(store: EvidenceStore, item: EvidenceItem) {
    val thumbnail by produceState<ImageBitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            val file = store.originalFile(item) ?: return@withContext null
            val bitmap: Bitmap? = if (item.kind == "video") {
                VideoFrames.frameAt(file, 0L, 180)
            } else {
                Imaging.decode(file, 180)
            }
            bitmap?.asImageBitmap()
        }
    }
    Box(
        modifier = Modifier
            .width(70.dp)
            .height(46.dp)
            .background(Workbench.Viewer)
            .border(1.dp, Workbench.Border, RoundedCornerShape(1.dp)),
        contentAlignment = Alignment.Center
    ) {
        val image = thumbnail
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            WbIcon(
                if (item.kind == "video") WbGlyph.VIDEO else WbGlyph.IMAGE,
                size = 15.dp,
                tint = Workbench.Faint
            )
        }
    }
}
