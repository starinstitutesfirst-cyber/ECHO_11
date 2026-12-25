package com.prism.personal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.CachePolicy
import coil.request.ImageRequest
import okhttp3.Headers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF080D17)
private val Panel = Color(0xF0223043)
private val Blue = Color(0xFFB7D2FF)
private val Muted = Color(0xFFE1E8F0)
private val EchoColors = darkColorScheme(
    primary = Blue,
    onPrimary = Ink,
    secondary = Color(0xFFB6D8FF),
    onSecondary = Ink,
    background = Ink,
    onBackground = Color(0xFFF8FAFF),
    surface = Color(0xFF142033),
    onSurface = Color(0xFFF8FAFF),
    surfaceVariant = Color(0xFF26364B),
    onSurfaceVariant = Muted,
    outline = Color(0xFF9EADC1),
    error = Color(0xFFFFB4AB)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (NewsNotifications.isEnabled(this) && NewsNotifications.canPost(this)) NewsNotifications.schedule(this)
        setContent { EchoApp() }
    }
}

private fun NewsStory.feedId(): String = "${category.trim().lowercase(Locale.ROOT)}|$key"

private fun isStoryViewed(story: NewsStory, viewed: Set<String>): Boolean =
    story.feedId() in viewed || story.key in viewed

private data class EchoInitialState(
    val stories: List<NewsStory>,
    val topics: List<String>,
    val saved: List<NewsStory>,
    val history: List<NewsStory>,
    val viewed: Set<String>,
    val selectedTopic: String
)

@Composable
private fun EchoApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stories by remember { mutableStateOf(emptyList<NewsStory>()) }
    var topics by remember { mutableStateOf(emptyList<String>()) }
    var saved by remember { mutableStateOf(emptyList<NewsStory>()) }
    var history by remember { mutableStateOf(emptyList<NewsStory>()) }
    var viewed by remember { mutableStateOf(emptySet<String>()) }
    var selectedTopic by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Discover") }
    var sequence by remember { mutableStateOf(emptyList<String>()) }
    var cursor by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var pendingRefreshTopics by remember { mutableStateOf<List<String>?>(null) }
    var message by remember { mutableStateOf("") }
    var showTopics by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var newTopic by remember { mutableStateOf("") }
    var editTopic by remember { mutableStateOf<String?>(null) }
    var editValue by remember { mutableStateOf("") }
    var topicError by remember { mutableStateOf("") }
    var notificationsEnabled by remember { mutableStateOf(NewsNotifications.isEnabled(context) && NewsNotifications.canPost(context)) }
    var notificationStatus by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf("") }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val allowed = granted && NewsNotifications.canPost(context)
        notificationsEnabled = allowed
        NewsNotifications.setEnabled(context, allowed)
        if (allowed) {
            notificationStatus = "A grouped headline briefing is scheduled every 30 minutes. New headlines replace the previous alert."
            NewsNotifications.schedule(context)
        } else {
            notificationStatus = "Notification permission is not available. Check Android app notification settings."
            NewsNotifications.cancel(context)
        }
    }
    var automaticBackupStatus by remember { mutableStateOf("") }
    var displayImageFolderStatus by remember { mutableStateOf("") }
    val displayImageFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.getSharedPreferences("echo_display_images", Context.MODE_PRIVATE).edit().putString("tree_uri", uri.toString()).apply()
                displayImageFolderStatus = "Display image folder selected. ECHO will use its images offline."
            }.onFailure { displayImageFolderStatus = "Could not access that folder: ${it.message ?: "permission unavailable"}" }
        }
    }
    val backupFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            automaticBackupStatus = "Automatic backup setup cancelled."
        } else {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
                context.getSharedPreferences("echo_automatic_backup", Context.MODE_PRIVATE)
                    .edit().putString("tree_uri", uri.toString()).apply()
                NightlyExcelBackupWorker.schedule(context)
                automaticBackupStatus = "Automatic Excel backup enabled · every night at 11:00 PM IST."
            }.onFailure {
                automaticBackupStatus = "Couldn't save folder access: ${it.message ?: "permission unavailable"}"
            }
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri == null) {
            backupStatus = "Excel backup cancelled."
        } else {
            scope.launch {
                backupStatus = "Preparing your Excel backup…"
                try {
                    withContext(Dispatchers.IO) {
                        ExcelBackup.write(context, uri, stories, saved, history, topics, viewed, selectedTopic)
                    }
                    backupStatus = "Excel backup saved successfully."
                } catch (error: Exception) {
                    backupStatus = "Backup failed: ${error.message ?: "couldn't write the selected file"}"
                }
            }
        }
    }
    fun createExcelBackup() {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
        backupLauncher.launch("ECHO_Backup_$stamp.xlsx")
    }

    fun topicStories(source: List<NewsStory> = stories, topic: String = selectedTopic): List<NewsStory> =
        source.filter { it.category.equals(topic, true) }
            .sortedByDescending { it.publishedAt ?: 0L }

    fun refresh(topicSnapshot: List<String> = topics) {
        // Keep the newest requested topic set. Rapid additions must not be dropped
        // just because an earlier network refresh is still running.
        pendingRefreshTopics = topicSnapshot.toList()
        if (refreshing) return
        refreshing = true
        message = ""
        scope.launch {
            try {
                while (pendingRefreshTopics != null) {
                    val requestedTopics = pendingRefreshTopics.orEmpty()
                    pendingRefreshTopics = null
                    val latest = NewsRepository.refresh(context, requestedTopics)
                    val existingStories = stories
                    val mergedStories = withContext(Dispatchers.Default) {
                        NewsRepository.merge(existingStories, latest)
                    }
                    stories = mergedStories
                    withContext(Dispatchers.IO) {
                        NewsRepository.saveCache(context, mergedStories)
                    }
                    val availableTopic = requestedTopics.firstOrNull { topic ->
                        mergedStories.any { it.isFreshForUi() && it.category.equals(topic, true) }
                    }
                    if (mergedStories.none { it.isFreshForUi() && it.category.equals(selectedTopic, true) } && availableTopic != null) {
                        selectedTopic = availableTopic
                        NewsRepository.saveSelectedTopic(context, availableTopic)
                        sequence = topicStories(source = mergedStories, topic = availableTopic)
                            .filterNot { isStoryViewed(it, viewed) }.map { it.feedId() }
                        cursor = 0
                        message = "Showing $availableTopic · your previous topic has no fresh stories yet."
                    } else {
                        val known = sequence.toSet()
                        val additions = topicStories(source = mergedStories, topic = selectedTopic)
                            .filterNot { isStoryViewed(it, viewed) }
                            .map { it.feedId() }.filter { it !in known }
                        sequence = sequence + additions
                    }
                    if (availableTopic == null && mergedStories.isEmpty()) {
                        message = NewsRepository.lastRefreshStatus(context).ifBlank {
                            "No topic returned fresh stories yet. Saved, History and Settings remain available; try Refresh later."
                        }
                    }
                }
            } catch (_: Exception) {
                message = "Couldn't refresh right now. Your cached briefing is still available."
            } finally {
                refreshing = false
                loading = false
            }
        }
    }

    fun selectTopic(topic: String) {
        selectedTopic = topic
        NewsRepository.saveSelectedTopic(context, topic)
        // Start a topic at its first unread story, not at its previously viewed opening.
        sequence = topicStories(topic = topic).filterNot { isStoryViewed(it, viewed) }.map { it.feedId() }
        cursor = 0
        showTopics = false
    }

    // Rebuild the queue whenever the story collection or selected topic changes.
    // This prevents refreshes, cache merges, and topic switches from leaking stories
    // from another category into vertical navigation.
    LaunchedEffect(stories, selectedTopic) {
        val currentId = sequence.getOrNull(cursor)
        val scopedIds = topicStories(topic = selectedTopic)
            .filter { story -> !isStoryViewed(story, viewed) || story.feedId() == currentId }
            .map { it.feedId() }
        sequence = scopedIds
        cursor = currentId?.let { scopedIds.indexOf(it).takeIf { index -> index >= 0 } } ?: 0
    }

    fun markCurrentViewed(story: NewsStory) {
        val id = story.feedId()
        if (id in viewed) return
        val updatedViewed = (viewed + id).toSet()
        viewed = updatedViewed
        val updatedHistory = (listOf(story) + history).distinctBy { it.feedId() }.take(300)
        history = updatedHistory
        // apply() updates SharedPreferences in memory immediately, so closing the app cannot cancel a read-marker coroutine.
        NewsRepository.saveViewed(context, updatedViewed)
        NewsRepository.saveHistory(context, updatedHistory)
    }

    LaunchedEffect(Unit) {
        val initial = withContext(Dispatchers.IO) {
            val cachedStories = NewsRepository.loadCache(context)
            val loadedTopics = NewsRepository.loadTopics(context)
            val storedViewed = NewsRepository.loadViewed(context)
            // Migrate legacy title-only read markers to category-aware story IDs.
            val migratedViewed = (storedViewed.filter { it.contains("|") } +
                cachedStories.filter { it.key in storedViewed }.map { it.feedId() }).toSet()
            if (migratedViewed != storedViewed) NewsRepository.saveViewed(context, migratedViewed)
            val storedTopic = NewsRepository.loadSelectedTopic(context)
            val cachedTopicsWithStories = loadedTopics.filter { topic ->
                cachedStories.any { it.isFreshForUi() && it.category.equals(topic, true) }
            }
            val activeTopic = cachedTopicsWithStories.firstOrNull { it.equals(storedTopic, true) }
                ?: cachedTopicsWithStories.firstOrNull()
                ?: loadedTopics.firstOrNull { it.equals(storedTopic, true) }
                ?: loadedTopics.firstOrNull().orEmpty()
            EchoInitialState(
                stories = cachedStories,
                topics = loadedTopics,
                saved = NewsRepository.loadSaved(context),
                history = NewsRepository.loadHistory(context),
                viewed = migratedViewed,
                selectedTopic = activeTopic
            )
        }
        stories = initial.stories
        topics = initial.topics
        saved = initial.saved
        history = initial.history
        viewed = initial.viewed
        selectedTopic = initial.selectedTopic
        sequence = topicStories(source = initial.stories, topic = initial.selectedTopic)
            .filterNot { isStoryViewed(it, initial.viewed) }.map { it.feedId() }
        loading = false
        if (initial.stories.isEmpty() || !NewsRepository.hasRecentRefresh(context)) refresh()
    }

    val currentKey = sequence.getOrNull(cursor)
    val current = stories.firstOrNull { it.feedId() == currentKey && it.category.equals(selectedTopic, true) }
        ?: history.firstOrNull { it.category.equals(selectedTopic, true) }
    LaunchedEffect(current?.feedId(), tab) { if (tab == "Discover" && current != null) markCurrentViewed(current) }
    LaunchedEffect(current?.feedId(), current?.image, current?.teaser, tab) {
        val visibleStory = current
        if (tab == "Discover" && visibleStory != null) {
            NewsRepository.recordRssImageLocation(context, visibleStory)
            if (visibleStory.image.isNullOrBlank() || visibleStory.teaser.length < 300) {
                val storyId = visibleStory.feedId()
                val enriched = NewsRepository.resolvePublisherStory(context, visibleStory)
                if (enriched != visibleStory) {
                    val updatedStories = stories.map { story ->
                        if (story.feedId() == storyId) enriched else story
                    }
                    stories = updatedStories
                    withContext(Dispatchers.IO) {
                        NewsRepository.saveCache(context, updatedStories)
                    }
                }
                prefetchStoryImage(context, enriched)
            } else {
                prefetchStoryImage(context, visibleStory)
            }
        }
    }

    LaunchedEffect(tab, cursor, sequence) {
        if (tab == "Discover") {
            val upcoming = sequence.drop(cursor + 1).take(5).mapNotNull { id ->
                stories.firstOrNull { it.feedId() == id }
            }
            if (upcoming.isNotEmpty()) {
                val warmed = NewsRepository.enrichUpcomingStories(context, upcoming)
                val replacements = warmed.associateBy { it.feedId() }
                val updatedStories = stories.map { replacements[it.feedId()] ?: it }
                if (updatedStories != stories) {
                    stories = updatedStories
                    withContext(Dispatchers.IO) {
                        NewsRepository.saveCache(context, updatedStories)
                    }
                }
                warmed.forEach { prefetchStoryImage(context, it) }
            }
        }
    }




    MaterialTheme(colorScheme = EchoColors) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                    when (tab) {
                "Settings" -> {
                    SettingsView(
                        topics = topics,
                        notificationsEnabled = notificationsEnabled,
                        notificationStatus = notificationStatus,
                        backupStatus = backupStatus,
                        displayImageFolderStatus = displayImageFolderStatus.ifBlank {
                            context.getSharedPreferences("echo_display_images", Context.MODE_PRIVATE).getString("tree_uri", null)?.let { "A device folder is connected for offline display images." } ?: "No device image folder selected. ECHO is using its built-in backgrounds."
                        },
                        onChooseDisplayImageFolder = { displayImageFolderLauncher.launch(null) },
                        onClearDisplayImageFolder = {
                            context.getSharedPreferences("echo_display_images", Context.MODE_PRIVATE).edit().remove("tree_uri").apply()
                            displayImageFolderStatus = "Using ECHO built-in backgrounds."
                        },
                        automaticBackupStatus = automaticBackupStatus.ifBlank {
                            context.getSharedPreferences("echo_automatic_backup", Context.MODE_PRIVATE)
                                .getString("tree_uri", null)?.let { "Automatic Excel backup folder selected · 11:00 PM IST." }
                                ?: "Choose a folder once to enable nightly Excel backups."
                        },
                        onChooseBackupFolder = { backupFolderLauncher.launch(null) },
                        onBackup = { createExcelBackup() },
                        onNotificationToggle = { enabled ->
                            if (!enabled) {
                                notificationsEnabled = false
                                NewsNotifications.setEnabled(context, false)
                                NewsNotifications.cancel(context)
                            } else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!NewsNotifications.canPost(context)) {
                                notificationsEnabled = false
                                NewsNotifications.setEnabled(context, false)
                                NewsNotifications.cancel(context)
                                notificationStatus = "Notifications are blocked by Android. Allow them in ECHO app notification settings, then enable this switch again."
                            } else {
                                notificationsEnabled = true
                                notificationStatus = "A grouped headline briefing is scheduled every 30 minutes. New headlines replace the previous alert."
                                NewsNotifications.setEnabled(context, true)
                                NewsNotifications.schedule(context)
                            }
                        },
                        onBack = { tab = "Discover" },
                        onAdd = { newTopic = ""; topicError = ""; showAdd = true },
                        onEdit = { editTopic = it; editValue = it },
                        onRemove = { value ->
                            val updated = topics.filterNot { it == value }
                            topics = updated
                            NewsRepository.saveTopics(context, updated)
                            if (selectedTopic == value) selectTopic(updated.firstOrNull().orEmpty())
                            refresh(updated)
                        },
                        onMove = { from, to ->
                            if (from in topics.indices && to in topics.indices) {
                                val updated = topics.toMutableList().apply { add(to, removeAt(from)) }
                                topics = updated
                                NewsRepository.saveTopics(context, updated)
                            }
                        }
                    )
                    if (showAdd) {
                        AlertDialog(
                            onDismissRequest = { showAdd = false; topicError = "" },
                            containerColor = Color(0xFF172233),
                            title = { Text("Add a topic", color = Color(0xFFF8FAFF), fontWeight = FontWeight.Bold) },
                            text = {
                                OutlinedTextField(
                                    value = newTopic,
                                    onValueChange = { newTopic = it; topicError = "" },
                                    label = { Text("Topic or interest") },
                                    singleLine = true,
                                    isError = topicError.isNotBlank(),
                                    supportingText = { if (topicError.isNotBlank()) Text(topicError, color = Color(0xFFFFB4AB)) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color(0xFFF8FAFF), unfocusedTextColor = Color(0xFFF8FAFF),
                                        focusedLabelColor = Blue, unfocusedLabelColor = Muted,
                                        focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFF9EADC1),
                                        cursorColor = Blue, errorTextColor = Color(0xFFFFB4AB), errorBorderColor = Color(0xFFFFB4AB)
                                    )
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    val value = newTopic.trim()
                                    when {
                                        value.isBlank() -> topicError = "Enter a topic name."
                                        topics.any { it.equals(value, true) } -> topicError = "That topic is already in your list."
                                        else -> {
                                            val updated = topics + value
                                            topics = updated
                                            NewsRepository.saveTopics(context, updated)
                                            showAdd = false
                                            newTopic = ""
                                            topicError = ""
                                            refresh(updated)
                                            message = "Added $value. Its briefing will appear as qualifying stories arrive."
                                        }
                                    }
                                }) { Text("Add topic", color = Blue, fontWeight = FontWeight.SemiBold) }
                            },
                            dismissButton = { TextButton(onClick = { showAdd = false; topicError = "" }) { Text("Cancel", color = Muted) } }
                        )
                    }
                    if (editTopic != null) {
                        AlertDialog(
                            onDismissRequest = { editTopic = null },
                            containerColor = Color(0xFF172233),
                            title = { Text("Rename topic", color = Color(0xFFF8FAFF), fontWeight = FontWeight.Bold) },
                            text = {
                                OutlinedTextField(
                                    value = editValue,
                                    onValueChange = { editValue = it },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color(0xFFF8FAFF), unfocusedTextColor = Color(0xFFF8FAFF),
                                        focusedLabelColor = Blue, unfocusedLabelColor = Muted,
                                        focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFF9EADC1), cursorColor = Blue
                                    )
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    val old = editTopic
                                    val value = editValue.trim()
                                    if (old != null && value.isNotBlank() && topics.none { it != old && it.equals(value, true) }) {
                                        val updated = topics.map { if (it == old) value else it }
                                        topics = updated
                                        NewsRepository.saveTopics(context, updated)
                                        if (selectedTopic == old) selectTopic(value)
                                        refresh(updated)
                                    }
                                    editTopic = null
                                }) { Text("Save", color = Blue, fontWeight = FontWeight.SemiBold) }
                            },
                            dismissButton = { TextButton(onClick = { editTopic = null }) { Text("Cancel", color = Muted) } }
                        )
                    }
                }
                "Saved", "History" -> CollectionView(
                    title = tab,
                    entries = if (tab == "Saved") saved else history,
                    onBack = { tab = "Discover" },
                    onOpen = { openStory(context, it) },
                    onRemove = { story ->
                        if (tab == "Saved") {
                            val updated = saved.filterNot { it.feedId() == story.feedId() }; saved = updated
                            scope.launch(Dispatchers.IO) { NewsRepository.saveSaved(context, updated) }
                        } else {
                            val updated = history.filterNot { it.feedId() == story.feedId() }; history = updated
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
                            isSaved = saved.any { it.feedId() == current.feedId() },
                            refreshing = refreshing,
                            onRefresh = { refresh() },
                            onTopics = { showTopics = true },
                            onNext = { if (cursor < sequence.lastIndex) cursor++ else message = "You've reached the end of this briefing. Refresh for new stories." },
                            onPrevious = { if (cursor > 0) cursor-- },
                            onNextTopic = { val choices = topics; if (choices.isNotEmpty()) { val i = choices.indexOf(selectedTopic).coerceAtLeast(0); selectTopic(choices[(i + 1) % choices.size]) } },
                            onPreviousTopic = { val choices = topics; if (choices.isNotEmpty()) { val i = choices.indexOf(selectedTopic).coerceAtLeast(0); selectTopic(choices[if (i == 0) choices.lastIndex else i - 1]) } },
                            onSave = {
                                val updatedSaved = if (saved.any { it.feedId() == current.feedId() }) saved.filterNot { it.feedId() == current.feedId() } else listOf(current) + saved
                                saved = updatedSaved
                                scope.launch(Dispatchers.IO) { NewsRepository.saveSaved(context, updatedSaved) }
                            },
                            onDiscover = { tab = "Discover" },
                            onHistory = { tab = "History" },
                            onSaved = { tab = "Saved" },
                            onSettings = { tab = "Settings" },
                            onImageLoadError = { failedUrl ->
                                scope.launch {
                                    val replacement = NewsRepository.resolveImageForStory(
                                        context,
                                        current,
                                        forceRefresh = true,
                                        rejectedImageUrl = failedUrl
                                    )
                                    if (!replacement.isNullOrBlank() && replacement != failedUrl) {
                                        val storyId = current.feedId()
                                        val updatedStories = stories.map { item ->
                                            if (item.feedId() == storyId) item.copy(image = replacement) else item
                                        }
                                        stories = updatedStories
                                        withContext(Dispatchers.IO) {
                                            NewsRepository.saveCache(context, updatedStories)
                                        }
                                    }
                                }
                            }
                        )
                    } else {
                        EmptyView(loading || refreshing, message, { refresh() }, { tab = "Settings" })
                    }
                    if (showTopics) TopicDialog(topics, selectedTopic, stories.groupingBy { it.category.lowercase(Locale.ROOT) }.eachCount(), { selectTopic(it) }, { showTopics = false })
                }
                    }
                }
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                    color = Color(0x99304054),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(25.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x668FAAC8)),
                    shadowElevation = 18.dp
                ) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 7.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EditorialNavItem("Discover", Icons.Default.Home, tab == "Discover") { tab = "Discover" }
                        EditorialNavItem("Saved", Icons.Default.BookmarkBorder, tab == "Saved") { tab = "Saved" }
                        EditorialNavItem("History", Icons.Default.History, tab == "History") { tab = "History" }
                        EditorialNavItem("Settings", Icons.Default.Settings, tab == "Settings") { tab = "Settings" }
                    }
                }
            }
        }
    }
}

private fun NewsStory.isFreshForUi(): Boolean = (publishedAt ?: 0L) > System.currentTimeMillis() - 48L * 60L * 60L * 1000L

private fun prefetchStoryImage(context: Context, story: NewsStory) {
    val imageUrl = story.image?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return
    val request = ImageRequest.Builder(context)
        .data(imageUrl)
        .size(1440, 1920)
        .headers(
            Headers.Builder()
                .add("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36 ECHO/1.0")
                .add("Referer", story.link)
                .add("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                .build()
        )
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .build()
    context.imageLoader.enqueue(request)
}

private fun openStory(context: Context, story: NewsStory) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(story.link))) }
}

@Composable
private fun DiscoverView(
    story: NewsStory,
    topicKey: String,
    position: Int,
    total: Int,
    isSaved: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onTopics: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onNextTopic: () -> Unit,
    onPreviousTopic: () -> Unit,
    onSave: () -> Unit,
    onDiscover: () -> Unit,
    onHistory: () -> Unit,
    onSaved: () -> Unit,
    onSettings: () -> Unit,
    onImageLoadError: (String) -> Unit
) {
    var dx by remember(story.feedId()) { mutableFloatStateOf(0f) }
    var dy by remember(story.feedId()) { mutableFloatStateOf(0f) }
    var imageRetryCount by remember(story.feedId()) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val headlineShadow = TextStyle(
        shadow = Shadow(
            color = Color.Black.copy(alpha = 0.88f),
            offset = Offset(0f, 2f),
            blurRadius = 8f
        )
    )
    val request = remember(story.image) {
        ImageRequest.Builder(context)
            .data(story.image)
            .size(1440, 1920)
            .headers(
                Headers.Builder()
                    .add("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36 ECHO/1.0")
                    .add("Referer", story.link)
                    .add("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .build()
            )
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(180)
            .build()
    }

    Box(
        Modifier.fillMaxSize().background(Ink).pointerInput(story.feedId(), topicKey) {
            detectDragGestures(
                onDragEnd = {
                    if (kotlin.math.abs(dy) > 75f && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                        if (dy < 0) onNext() else onPrevious()
                    } else if (kotlin.math.abs(dx) > 75f && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        if (dx < 0) onNextTopic() else onPreviousTopic()
                    }
                    dx = 0f
                    dy = 0f
                },
                onDrag = { change, amount ->
                    change.consume()
                    dx += amount.x
                    dy += amount.y
                }
            )
        }
    ) {
        if (!story.image.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = request,
                contentDescription = "Editorial image for ${story.title}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = {
                    if (imageRetryCount < 3) {
                        imageRetryCount += 1
                        onImageLoadError(story.image.orEmpty())
                    }
                },
                loading = { _ -> EchoFallbackImage(story.feedId(), Modifier.fillMaxSize()) },
                error = { _ -> EchoFallbackImage(story.feedId(), Modifier.fillMaxSize()) },
                success = { _ -> SubcomposeAsyncImageContent() }
            )
        } else {
            EchoFallbackImage(story.feedId(), Modifier.fillMaxSize())
        }

        Column(
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 112.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "ECHO",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.4.sp,
                        style = headlineShadow
                    )
                    Text(
                        topicKey.uppercase(Locale.ROOT),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        style = headlineShadow
                    )
                }

                if (refreshing) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh briefing", tint = Color.White)
                    }
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.38f),
                    shape = CircleShape,
                    modifier = Modifier.clickable { onTopics() }
                ) {
                    Row(
                        Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Category, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Topics", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    Modifier.weight(1f).clickable { openStory(context, story) }
                ) {
                    Text(
                        story.category.uppercase(Locale.ROOT),
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        style = headlineShadow
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        story.title,
                        color = Color.White,
                        fontSize = 28.sp,
                        lineHeight = 33.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = headlineShadow
                    )
                    if (story.teaser.isNotBlank()) {
                        Spacer(Modifier.height(7.dp))
                        Text(
                            story.teaser.take(520),
                            color = Color.White.copy(alpha = 0.97f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            style = headlineShadow
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Text(
                        "${story.publisher.ifBlank { "Publisher" }}  •  ${story.published.take(25)}",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = headlineShadow
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
                    IconButton(
                        onClick = onSave,
                        modifier = Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.40f), CircleShape)
                    ) {
                        Icon(
                            if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            "Save story",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "${story.title}\n${story.link}")
                            }
                            context.startActivity(Intent.createChooser(send, "Share story"))
                        },
                        modifier = Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.40f), CircleShape)
                    ) {
                        Icon(Icons.Default.Share, "Share story", tint = Color.White)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${position.toString().padStart(2, '0')} / ${total.toString().padStart(2, '0')}",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    modifier = Modifier.weight(1f),
                    style = headlineShadow
                )
            }

        }
    }
}

@Composable
private fun EditorialNavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(horizontal = 13.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) Blue else Color(0xFFD1DCEB), modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = if (selected) Color.White else Color(0xFFD1DCEB), fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun TopicDialog(topics: List<String>, selected: String, storyCounts: Map<String, Int>, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF172233),
        title = { Text("Topics", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                LazyColumn {
                    items(topics, key = { it }) { topic ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSelect(topic) }.background(if (topic == selected) Color(0xFF2A405B) else Color.Transparent).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(topic, color = Color.White, modifier = Modifier.weight(1f), fontWeight = if (topic == selected) FontWeight.Bold else FontWeight.Normal)
                            Text(if (topic == selected) "Selected" else "${storyCounts[topic.lowercase(Locale.ROOT)] ?: 0} stories", color = if (topic == selected) Blue else Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Blue) } })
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
        if (title == "Saved" || title == "History") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            filters.forEach { item -> Surface(color = if (filter == item) Blue else Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.clickable { filter = item }) { Text(item, color = if (filter == item) Ink else Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)) } }
        }
        if (visible.isEmpty()) Text("Nothing here yet.", color = Muted, modifier = Modifier.padding(top = 22.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(visible, key = { it.feedId() }) { story ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable { onOpen(story) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (story.image.isNullOrBlank()) {
                        Image(painterResource(R.drawable.echo_news_placeholder), "ECHO placeholder", Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    } else {
                        SubcomposeAsyncImage(model = ImageRequest.Builder(LocalContext.current).data(story.image).size(320, 240).crossfade(false).build(), contentDescription = null, modifier = Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop, error = { Image(painterResource(R.drawable.echo_news_placeholder), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) })
                    }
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
private fun SettingsView(
    topics: List<String>,
    notificationsEnabled: Boolean,
    notificationStatus: String,
    backupStatus: String,
    automaticBackupStatus: String,
    displayImageFolderStatus: String,
    onChooseDisplayImageFolder: () -> Unit,
    onClearDisplayImageFolder: () -> Unit,
    onChooseBackupFolder: () -> Unit,
    onBackup: () -> Unit,
    onNotificationToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    var showTopicEditor by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Blue, fontSize = 32.sp, modifier = Modifier.clickable {
                if (showTopicEditor) showTopicEditor = false else onBack()
            }.padding(end = 12.dp))
            Text(if (showTopicEditor) "Topics" else "Settings", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (showTopicEditor) TextButton(onClick = onAdd) { Text("+ Add topic", color = Blue) }
        }
        if (showTopicEditor) {
            Text("Add, rename, rearrange or remove the topics in your briefing.", color = Color(0xFFE1E8F0), fontSize = 13.sp)
            LazyColumn(Modifier.weight(1f).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(topics, key = { it }) { topic ->
                    val index = topics.indexOf(topic)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(topic, color = Color.White, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("↑", color = if (index > 0) Blue else Muted, fontSize = 19.sp,
                                modifier = Modifier.clickable(enabled = index > 0) { onMove(index, index - 1) }.padding(horizontal = 9.dp))
                            Text("↓", color = if (index < topics.lastIndex) Blue else Muted, fontSize = 19.sp,
                                modifier = Modifier.clickable(enabled = index < topics.lastIndex) { onMove(index, index + 1) }.padding(horizontal = 9.dp))
                        }
                        Text("Edit", color = Blue, modifier = Modifier.clickable { onEdit(topic) }.padding(horizontal = 8.dp))
                        Text("Remove", color = Color(0xFFFF9C8E), modifier = Modifier.clickable { onRemove(topic) }.padding(start = 5.dp))
                    }
                }
                if (topics.isEmpty()) item { Text("No topics yet. Add a topic to start your briefing.", color = Muted, modifier = Modifier.padding(12.dp)) }
            }
        } else {
            Text("Manage your ECHO experience.", color = Color(0xFFE1E8F0), fontSize = 13.sp)
            LazyColumn(Modifier.weight(1f).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable { showTopicEditor = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Topics", color = Color(0xFFF8FAFF), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("${topics.size} topics · Add, rearrange and remove your interests", color = Color(0xFFE1E8F0), fontSize = 12.sp)
                        }
                        Text("›", color = Blue, fontSize = 27.sp)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(15.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Notifications", color = Color(0xFFF8FAFF), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(3.dp))
                                Text("One grouped headline alert every 30 minutes", color = Color(0xFFE1E8F0), fontSize = 12.sp, lineHeight = 17.sp)
                            }
                            Switch(checked = notificationsEnabled, onCheckedChange = onNotificationToggle)
                        }
                        Text("ECHO checks your selected topics every 30 minutes and puts up to six new headlines into one notification. Android may defer checks to protect battery life; notification permission is required.", color = Color(0xFFD6E0ED), fontSize = 11.sp, lineHeight = 16.sp)
                        if (notificationStatus.isNotBlank()) Text(notificationStatus, color = Color(0xFFB7D2FF), fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
                        Text("Display images", color = Color(0xFFF8FAFF), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text("Choose a folder on this device. ECHO will use its image files as offline editorial backgrounds. Add or delete images with your phone file manager; reopening ECHO refreshes the folder contents.", color = Color(0xFFE1E8F0), fontSize = 12.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onChooseDisplayImageFolder, colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Ink), shape = RoundedCornerShape(13.dp)) { Text("Choose device image folder", fontWeight = FontWeight.Bold) }
                        Text(displayImageFolderStatus, color = Color(0xFFB7D2FF), fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 7.dp))
                        TextButton(onClick = onClearDisplayImageFolder) { Text("Use built-in backgrounds", color = Color(0xFFE1E8F0)) }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
                        Text("Excel backup", color = Color(0xFFF8FAFF), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text("Export your news cache, saved stories, reading history, topics and app state to a workbook.", color = Color(0xFFE1E8F0), fontSize = 12.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(11.dp))
                        Button(onClick = onChooseBackupFolder, colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Ink), shape = RoundedCornerShape(13.dp)) { Text("Choose nightly backup folder", fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.height(7.dp))
                        Text(automaticBackupStatus, color = Color(0xFFB7D2FF), fontSize = 11.sp, lineHeight = 16.sp)
                        Spacer(Modifier.height(7.dp))
                        Button(onClick = onBackup, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34465D), contentColor = Color.White), shape = RoundedCornerShape(13.dp)) { Text("Export Excel now", fontWeight = FontWeight.Bold) }
                        if (backupStatus.isNotBlank()) {
                            Spacer(Modifier.height(7.dp))
                            Text(backupStatus, color = Color(0xFFD6E6FF), fontSize = 11.sp, lineHeight = 16.sp)
                        }
                        Text("Android will let you choose the folder and file name.", color = Color(0xFFBFCDE0), fontSize = 10.sp)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(15.dp)) {
                        Text("About ECHO", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text("ECHO collects recent headlines from publisher RSS feeds and topic searches. Discover only includes stories with a verifiable publication time within 48 hours. Some publishers do not expose article images; those stories use a neutral placeholder rather than a logo or unrelated image.", color = Color(0xFFE1E8F0), fontSize = 12.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(9.dp))
                        Text("Open-source components: AndroidX, Jetpack Compose, Kotlin and Coil. Apache License 2.0.", color = Color(0xFFE1E8F0), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
