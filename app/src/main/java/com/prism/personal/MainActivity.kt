package com.prism.personal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF080D17)
private val Panel = Color(0xE6223043)
private val Blue = Color(0xFF9FC3FF)
private val Muted = Color(0xFFB6C2D2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { EchoApp() }
    }
}

private fun NewsStory.feedId(): String = "${category.trim().lowercase()}|$key"

@Composable
private fun EchoApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stories by remember { mutableStateOf(emptyList<NewsStory>()) }
    var topics by remember { mutableStateOf(emptyList<String>()) }
    var saved by remember { mutableStateOf(emptyList<NewsStory>()) }
    var history by remember { mutableStateOf(emptyList<NewsStory>()) }
    var viewed by remember { mutableStateOf(emptySet<String>()) }
    var selectedTopic by remember { mutableStateOf("All") }
    var tab by remember { mutableStateOf("Discover") }
    var sequence by remember { mutableStateOf(emptyList<String>()) }
    var cursor by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showTopics by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var newTopic by remember { mutableStateOf("") }
    var editTopic by remember { mutableStateOf<String?>(null) }
    var editValue by remember { mutableStateOf("") }

    fun topicStories(source: List<NewsStory> = stories, topic: String = selectedTopic): List<NewsStory> =
        source.filter { topic == "All" || it.category.equals(topic, true) }
            .sortedByDescending { it.publishedAt ?: 0L }

    fun refresh() {
        if (refreshing) return
        refreshing = true; message = ""
        scope.launch {
            try {
                val latest = NewsRepository.refresh(context, topics)
                val existingStories = stories
                val mergedStories = withContext(Dispatchers.Default) { NewsRepository.merge(existingStories, latest) }
                stories = mergedStories
                withContext(Dispatchers.IO) { NewsRepository.saveCache(context, mergedStories) }
                // Preserve the reading order already in progress; only append genuinely new stories.
                val known = sequence.toSet()
                val additions = topicStories().filter { it.key !in viewed }.map { it.feedId() }.filter { it !in known }
                sequence = sequence + additions
                if (sequence.isEmpty()) sequence = topicStories().filter { it.key !in viewed }.map { it.feedId() }
                if (stories.none { it.isFreshForUi() && (selectedTopic == "All" || it.category.equals(selectedTopic, true)) }) {
                    message = "No qualifying stories are available for this topic in the last 48 hours."
                }
            } catch (_: Exception) {
                message = "Couldn't refresh right now. Your cached briefing is still available."
            } finally { refreshing = false; loading = false }
        }
    }

    fun selectTopic(topic: String) {
        selectedTopic = topic
        // Build a fresh, topic-scoped reading sequence. Never reuse the previous topic's queue.
        sequence = topicStories(topic = topic).map { it.feedId() }
        cursor = 0
        showTopics = false
    }

    // Rebuild the queue whenever the story collection or selected topic changes.
    // This prevents refreshes, cache merges, and topic switches from leaking stories
    // from another category into vertical navigation.
    LaunchedEffect(stories, selectedTopic) {
        val scopedIds = topicStories(topic = selectedTopic).map { it.feedId() }
        val currentId = sequence.getOrNull(cursor)
        sequence = scopedIds
        cursor = currentId?.let { scopedIds.indexOf(it).takeIf { index -> index >= 0 } } ?: 0
    }

    fun markCurrentViewed(story: NewsStory) {
        if (story.key in viewed) return
        viewed = viewed + story.key
        val updatedHistory = (listOf(story) + history).distinctBy { it.key }.take(300)
        history = updatedHistory
        scope.launch(Dispatchers.IO) {
            NewsRepository.markViewed(context, story.key)
            NewsRepository.saveHistory(context, updatedHistory)
        }
    }

    LaunchedEffect(Unit) {
        val initial = withContext(Dispatchers.IO) {
            Triple(NewsRepository.loadCache(context), NewsRepository.loadTopics(context), NewsRepository.loadSaved(context)) to
                (NewsRepository.loadHistory(context) to NewsRepository.loadViewed(context))
        }
        stories = initial.first.first
        topics = initial.first.second
        saved = initial.first.third
        history = initial.second.first
        viewed = initial.second.second
        sequence = topicStories(source = initial.first.first, topic = "All").filter { it.key !in initial.second.second }.map { it.feedId() }
        loading = false
        refresh()
    }

    val currentKey = sequence.getOrNull(cursor)
    val current = stories.firstOrNull { it.feedId() == currentKey && (selectedTopic == "All" || it.category.equals(selectedTopic, true)) }
    LaunchedEffect(current?.key, tab) { if (tab == "Discover" && current != null) markCurrentViewed(current) }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            when (tab) {
                "Settings" -> SettingsView(
                    topics = topics,
                    onBack = { tab = "Discover" },
                    onAdd = { showAdd = true },
                    onEdit = { editTopic = it; editValue = it },
                    onRemove = { value -> topics = topics.filterNot { it == value }; NewsRepository.saveTopics(context, topics); if (selectedTopic == value) selectTopic("All"); refresh() }
                )
                "Saved", "History" -> CollectionView(
                    title = tab,
                    entries = if (tab == "Saved") saved else history,
                    onBack = { tab = "Discover" },
                    onOpen = { openStory(context, it) },
                    onRemove = { story ->
                        if (tab == "Saved") {
                            val updated = saved.filterNot { it.key == story.key }; saved = updated
                            scope.launch(Dispatchers.IO) { NewsRepository.saveSaved(context, updated) }
                        } else {
                            val updated = history.filterNot { it.key == story.key }; history = updated
                            scope.launch(Dispatchers.IO) { NewsRepository.saveHistory(context, updated) }
                        }
                    }
                )
                else -> {
                    if (current != null) {
                        DiscoverView(
                            story = current,
                            topicKey = selectedTopic,
                            position = cursor + 1,
                            total = sequence.size,
                            isSaved = saved.any { it.key == current.key },
                            refreshing = refreshing,
                            onRefresh = { refresh() },
                            onTopics = { showTopics = true },
                            onNext = { if (cursor < sequence.lastIndex) cursor++ else message = "You've reached the end of this briefing. Refresh for new stories." },
                            onPrevious = { if (cursor > 0) cursor-- },
                            onNextTopic = { val choices = listOf("All") + topics; val i = choices.indexOf(selectedTopic).coerceAtLeast(0); selectTopic(choices[(i + 1) % choices.size]) },
                            onPreviousTopic = { val choices = listOf("All") + topics; val i = choices.indexOf(selectedTopic).coerceAtLeast(0); selectTopic(choices[if (i == 0) choices.lastIndex else i - 1]) },
                            onSave = {
                                val updatedSaved = if (saved.any { it.key == current.key }) saved.filterNot { it.key == current.key } else listOf(current) + saved
                                saved = updatedSaved
                                scope.launch(Dispatchers.IO) { NewsRepository.saveSaved(context, updatedSaved) }
                            },
                            onHistory = { tab = "History" },
                            onSaved = { tab = "Saved" },
                            onSettings = { tab = "Settings" }
                        )
                    } else {
                        EmptyView(loading || refreshing, message, { refresh() }, { tab = "Settings" })
                    }
                    if (showTopics) TopicDialog(topics, selectedTopic, { selectTopic(it) }, { showTopics = false }, { showTopics = false; tab = "Settings" })
                    if (showAdd) {
                        AlertDialog(onDismissRequest = { showAdd = false }, containerColor = Color(0xFF202B3C),
                            title = { Text("Add a topic", color = Color.White) },
                            text = { OutlinedTextField(newTopic, { newTopic = it }, label = { Text("Topic or interest") }, singleLine = true) },
                            confirmButton = { TextButton(onClick = {
                                val v = newTopic.trim()
                                if (v.isNotBlank() && topics.none { it.equals(v, true) }) { topics = topics + v; NewsRepository.saveTopics(context, topics); refresh() }
                                newTopic = ""; showAdd = false
                            }) { Text("Add", color = Blue) } },
                            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } })
                    }
                    if (editTopic != null) {
                        AlertDialog(onDismissRequest = { editTopic = null }, containerColor = Color(0xFF202B3C),
                            title = { Text("Rename topic", color = Color.White) },
                            text = { OutlinedTextField(editValue, { editValue = it }, singleLine = true) },
                            confirmButton = { TextButton(onClick = {
                                val old = editTopic; val value = editValue.trim()
                                if (old != null && value.isNotBlank() && topics.none { it != old && it.equals(value, true) }) {
                                    topics = topics.map { if (it == old) value else it }; NewsRepository.saveTopics(context, topics)
                                    if (selectedTopic == old) selectTopic(value); refresh()
                                }
                                editTopic = null
                            }) { Text("Save", color = Blue) } },
                            dismissButton = { TextButton(onClick = { editTopic = null }) { Text("Cancel") } })
                    }
                }
            }
        }
    }
}

private fun NewsStory.isFreshForUi(): Boolean = (publishedAt ?: 0L) > System.currentTimeMillis() - 48L * 60L * 60L * 1000L

private fun openStory(context: Context, story: NewsStory) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(story.link))) }
}

@Composable
private fun DiscoverView(
    story: NewsStory, topicKey: String, position: Int, total: Int, isSaved: Boolean, refreshing: Boolean,
    onRefresh: () -> Unit, onTopics: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit,
    onNextTopic: () -> Unit, onPreviousTopic: () -> Unit, onSave: () -> Unit, onHistory: () -> Unit, onSaved: () -> Unit, onSettings: () -> Unit
) {
    var dx by remember(story.key) { mutableFloatStateOf(0f) }
    var dy by remember(story.key) { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val request = remember(story.image) {
        ImageRequest.Builder(context).data(story.image).size(1280, 1280).crossfade(false)
            .memoryCachePolicy(CachePolicy.ENABLED).diskCachePolicy(CachePolicy.ENABLED).build()
    }
    Box(Modifier.fillMaxSize().background(Ink).pointerInput(story.feedId(), topicKey) {
        detectDragGestures(onDragEnd = {
            if (kotlin.math.abs(dy) > 75f && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                if (dy < 0) onNext() else onPrevious()
            } else if (kotlin.math.abs(dx) > 75f && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                if (dx < 0) onNextTopic() else onPreviousTopic()
            }
            dx = 0f; dy = 0f
        }, onDrag = { change, amount -> change.consume(); dx += amount.x; dy += amount.y })
    }) {
        if (!story.image.isNullOrBlank()) {
            AsyncImage(model = request, contentDescription = "News image", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF344D68), Color(0xFF111B2A), Ink))))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(.28f), .38f to Color.Transparent, .62f to Color.Black.copy(.32f), .82f to Color.Black.copy(.82f), 1f to Color.Black.copy(.96f))))
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(story.publisher.ifBlank { "ECHO" }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Surface(color = Panel, shape = RoundedCornerShape(22.dp), modifier = Modifier.clickable { onTopics() }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Category, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(7.dp)); Text("Topics", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().padding(end = 58.dp).clickable { openStory(context, story) }) {
                Text(story.category.uppercase(), color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(8.dp))
                Text(story.title, color = Color.White, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (story.teaser.isNotBlank()) { Spacer(Modifier.height(9.dp)); Text(story.teaser, color = Color.White.copy(.9f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(story.publisher, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("  ·  ${story.published.take(25)}", color = Muted.copy(.8f), fontSize = 10.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$position / $total", color = Color.White.copy(.75f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                if (refreshing) CircularProgressIndicator(Modifier.size(16.dp), color = Blue, strokeWidth = 2.dp)
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Refresh", tint = Color.White) }
                IconButton(onClick = onHistory) { Icon(Icons.Default.History, "History", tint = Color.White) }
                IconButton(onClick = onSaved) { Icon(Icons.Default.Bookmark, "Saved", tint = Color.White) }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 13.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            IconButton(onClick = onSave, modifier = Modifier.size(44.dp).background(Panel, CircleShape)) {
                Icon(if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, "Save story", tint = if (isSaved) Blue else Color.White)
            }
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "${story.title}\n${story.link}") }
                context.startActivity(Intent.createChooser(send, "Share story"))
            }, modifier = Modifier.size(44.dp).background(Panel, CircleShape)) { Icon(Icons.Default.Share, "Share", tint = Color.White) }
        }
    }
}

@Composable
private fun TopicDialog(topics: List<String>, selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit, onManage: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF172233),
        title = { Text("Topics", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                LazyColumn {
                    items(listOf("All") + topics, key = { it }) { topic ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSelect(topic) }.background(if (topic == selected) Color(0xFF2A405B) else Color.Transparent).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(topic, color = Color.White, modifier = Modifier.weight(1f), fontWeight = if (topic == selected) FontWeight.Bold else FontWeight.Normal)
                            if (topic == selected) Text("Selected", color = Blue, fontSize = 11.sp)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onManage) { Text("Manage topics", color = Blue) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Close", color = Muted) } })
}

@Composable
private fun EmptyView(loading: Boolean, message: String, onRefresh: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("ECHO", color = Blue, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        Spacer(Modifier.height(18.dp))
        Text(if (loading) "Building your briefing" else "Your briefing is quiet", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(message.ifBlank { "Fresh stories from your selected topics will appear here." }, color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(22.dp))
        if (loading) CircularProgressIndicator(color = Blue) else Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Ink)) { Text("Refresh briefing") }
        TextButton(onClick = onSettings) { Text("Manage topics", color = Blue) }
    }
}

@Composable
private fun CollectionView(title: String, entries: List<NewsStory>, onBack: () -> Unit, onOpen: (NewsStory) -> Unit, onRemove: (NewsStory) -> Unit) {
    var filter by remember(title) { mutableStateOf("All") }
    val filters = listOf("All") + entries.map { it.category }.distinct().sorted()
    val visible = if (filter == "All") entries else entries.filter { it.category.equals(filter, true) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Blue, fontSize = 32.sp, modifier = Modifier.clickable { onBack() }.padding(end = 12.dp))
            Text(title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); Text("${visible.size}", color = Muted, fontSize = 12.sp)
        }
        if (title == "Saved") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            filters.forEach { item -> Surface(color = if (filter == item) Blue else Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.clickable { filter = item }) { Text(item, color = if (filter == item) Ink else Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)) } }
        }
        if (visible.isEmpty()) Text("Nothing here yet.", color = Muted, modifier = Modifier.padding(top = 22.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(visible, key = { it.key }) { story ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable { onOpen(story) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(story.image).size(320, 240).crossfade(false).build(), contentDescription = null, modifier = Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        Text(story.category.uppercase(), color = Blue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(story.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(story.publisher, color = Muted, fontSize = 10.sp, maxLines = 1)
                    }
                    Text("×", color = Blue, fontSize = 22.sp, modifier = Modifier.clickable { onRemove(story) }.padding(5.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsView(topics: List<String>, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit, onRemove: (String) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Blue, fontSize = 32.sp, modifier = Modifier.clickable { onBack() }.padding(end = 12.dp))
            Text("Settings", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); TextButton(onClick = onAdd) { Text("+ Add", color = Blue) }
        }
        Text("Manage the topics that shape your briefing.", color = Muted, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(topics, key = { it }) { topic ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(topic, color = Color.White, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text("Edit", color = Blue, modifier = Modifier.clickable { onEdit(topic) }.padding(horizontal = 9.dp))
                    Text("Remove", color = Blue, modifier = Modifier.clickable { onRemove(topic) }.padding(start = 8.dp))
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(15.dp)) {
                    Text("About ECHO", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("ECHO collects recent headlines from publisher RSS feeds and topic searches. Discover only includes stories with a verifiable publication time within 48 hours. Some publishers do not expose article images; those stories use a neutral placeholder rather than a logo or unrelated image.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(9.dp))
                    Text("Open-source components: AndroidX, Jetpack Compose, Kotlin and Coil. Apache License 2.0.", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}
