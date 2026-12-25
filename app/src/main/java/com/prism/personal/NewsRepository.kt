package com.prism.personal

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

internal data class NewsStory(
    val title: String,
    val teaser: String,
    val link: String,
    val image: String?,
    val publisher: String,
    val category: String,
    val published: String
) {
    // Title-normalized identity deduplicates the same story when several publishers syndicate it.
    val key: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")
    }
    val publishedAt: Long? by lazy(LazyThreadSafetyMode.PUBLICATION) { parseDate(published) }

    fun json() = JSONObject().apply {
        put("title", title); put("teaser", teaser); put("link", link)
        put("image", image ?: JSONObject.NULL); put("publisher", publisher)
        put("category", category); put("published", published)
    }

    companion object {
        fun fromJson(o: JSONObject) = NewsStory(
            o.optString("title"), o.optString("teaser"), o.optString("link"),
            o.optString("image").takeIf { it.isNotBlank() && it != "null" },
            o.optString("publisher"), o.optString("category"), o.optString("published")
        )
    }
}

private const val MAX_AGE_MS = 48L * 60L * 60L * 1000L
private const val FUTURE_SKEW_MS = 5L * 60L * 1000L
private const val REFRESH_STATUS_KEY = "last_refresh_status"
private const val PUBLISHER_ASSET_MAP_KEY = "publisher_asset_map_v1"
private const val LAST_NEWS_REFRESH_AT_KEY = "last_news_refresh_at"

private data class PublisherPageData(
    val imageUrl: String?,
    val teaser: String?,
    val publisherHost: String,
    val imageHost: String?,
    val imageLocator: String
)

private data class CachedPublisherAsset(
    val imageUrl: String?,
    val teaser: String?,
    val publisherHost: String,
    val imageHost: String?,
    val imageLocator: String,
    val checkedAt: Long
)

private data class PublisherImageProfile(
    val name: String,
    val domainSuffixes: List<String>,
    val leadMarkers: List<String>,
    val metaBoosts: Map<String, Int>,
    val leadContainerBoost: Int
)

private val PUBLISHER_IMAGE_PROFILES = listOf(
    PublisherImageProfile(
        "The Hindu",
        listOf("thehindu.com"),
        listOf("article-body", "articlebody", "article-content", "article-content__body", "story-body"),
        mapOf("og:image" to 24, "og:image:secure_url" to 24, "twitter:image" to 12),
        42
    ),
    PublisherImageProfile(
        "Forbes India",
        listOf("forbesindia.com", "forbes.com"),
        listOf("article-image", "article__image", "image-gallery", "gallery-slide", "gallery__slide", "hero-image", "article-body"),
        mapOf("og:image" to 24, "og:image:secure_url" to 24, "twitter:image" to 14),
        48
    ),
    PublisherImageProfile(
        "The Indian Express",
        listOf("indianexpress.com"),
        listOf("story-image", "custom-image", "article-image", "storybody", "articlebody"),
        mapOf("og:image" to 20, "twitter:image" to 14),
        38
    ),
    PublisherImageProfile(
        "BBC",
        listOf("bbc.com", "bbc.co.uk"),
        listOf("article__body-content", "story-body", "bbc-article"),
        mapOf("og:image" to 20, "twitter:image" to 12),
        36
    ),
    PublisherImageProfile(
        "The Guardian",
        listOf("theguardian.com"),
        listOf("article-body-commercial-selector", "content__article-body", "article-body"),
        mapOf("og:image" to 20, "twitter:image" to 12),
        36
    ),
    PublisherImageProfile(
        "Hindustan Times",
        listOf("hindustantimes.com"),
        listOf("story__body", "article-body", "story__image", "detail"),
        mapOf("og:image" to 22, "twitter:image" to 12),
        38
    ),
    PublisherImageProfile(
        "India Today",
        listOf("indiatoday.in"),
        listOf("story__content", "story-content", "article-body", "stryimg"),
        mapOf("og:image" to 22, "twitter:image" to 12),
        38
    ),
    PublisherImageProfile(
        "OneIndia",
        listOf("oneindia.com"),
        listOf("article-content", "article-body", "story-content"),
        mapOf("og:image" to 18, "twitter:image" to 10),
        34
    ),
    PublisherImageProfile(
        "ArchDaily",
        listOf("archdaily.com"),
        listOf("article-content", "afd-article", "gallery-container", "gallery"),
        mapOf("og:image" to 24, "twitter:image" to 12),
        42
    ),
    PublisherImageProfile(
        "Dezeen",
        listOf("dezeen.com"),
        listOf("article-body", "article__body", "gallery", "main-image"),
        mapOf("og:image" to 24, "twitter:image" to 12),
        42
    )
)

private fun publisherImageProfile(articleUrl: String): PublisherImageProfile? {
    val host = runCatching { URL(articleUrl).host.lowercase(Locale.ROOT) }.getOrNull() ?: return null
    return PUBLISHER_IMAGE_PROFILES.firstOrNull { profile ->
        profile.domainSuffixes.any { host == it || host.endsWith(".$it") }
    }
}


private const val PREFS = "prism_final" // Kept for backward-compatible migration of existing installs.
private const val CACHE_KEY = "stories_cache"
private val DEFAULT_TOPICS = listOf("Tamil Nadu", "National", "World", "Architecture", "Urban Planning", "Transport", "Climate Change", "Technology")

private fun parseDate(raw: String): Long? {
    val value = raw.trim()
    if (value.isBlank()) return null
    value.toLongOrNull()?.let { numeric ->
        return when {
            numeric > 10_000_000_000L -> numeric
            numeric > 1_000_000_000L -> numeric * 1000L
            else -> null
        }
    }
    runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()?.let { return it }
    runCatching { OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }
        .getOrNull()?.let { return it }
    runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        .getOrNull()?.let { return it }
    val patterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss z", "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm z", "EEE, dd MMM yyyy HH:mm:ss",
        "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd"
    )
    patterns.forEach { pattern ->
        runCatching {
            SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.parse(value)?.time
        }.getOrNull()?.let { return it }
    }
    return null
}

private fun NewsStory.isFresh(now: Long = System.currentTimeMillis()): Boolean {
    val time = publishedAt ?: return false
    return time >= now - MAX_AGE_MS && time <= now + FUTURE_SKEW_MS
}

internal object NewsRepository {
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadCache(context: Context): List<NewsStory> = runCatching {
        val array = JSONArray(prefs(context).getString(CACHE_KEY, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i -> runCatching { NewsStory.fromJson(array.getJSONObject(i)) }.getOrNull() }
            .filter { it.isFresh() }
            .map { story -> if (isBadImage(story.image)) story.copy(image = null) else story }
            .distinctBy { it.key }
            .sortedByDescending { it.publishedAt ?: 0L }.take(600)
    }.getOrDefault(emptyList())

    fun saveCache(context: Context, stories: List<NewsStory>) {
        val array = JSONArray()
        stories.asSequence().filter { it.isFresh() }.distinctBy { it.key }.take(600).forEach { array.put(it.json()) }
        prefs(context).edit().putString(CACHE_KEY, array.toString()).apply()
    }

    fun merge(existing: List<NewsStory>, incoming: List<NewsStory>): List<NewsStory> {
        val oldByKey = existing.associateBy { it.key }
        return (incoming.asSequence() + existing.asSequence())
            .filter { it.title.isNotBlank() && it.link.startsWith("http") && it.isFresh() }
            .map { story ->
                val previous = oldByKey[story.key]
                story.copy(image = story.image?.takeUnless { isBadImage(it) }
                    ?: previous?.image?.takeUnless { isBadImage(it) })
            }
            .sortedByDescending { it.publishedAt ?: 0L }
            .distinctBy { it.key }
            .take(600)
            .toList()
    }

    fun lastRefreshStatus(context: Context): String =
        prefs(context).getString(REFRESH_STATUS_KEY, "").orEmpty()

    fun hasRecentRefresh(context: Context, maxAgeMs: Long = 5L * 60L * 1000L): Boolean {
        val checkedAt = prefs(context).getLong(LAST_NEWS_REFRESH_AT_KEY, 0L)
        return checkedAt > 0L && System.currentTimeMillis() - checkedAt in 0..maxAgeMs
    }

    fun loadTopics(context: Context): List<String> = prefs(context).getString("topics", null)
        ?.split('\n')?.map { it.trim() }?.filter { it.isNotBlank() }?.distinctBy { it.lowercase() } ?: DEFAULT_TOPICS

    fun saveTopics(context: Context, topics: List<String>) {
        prefs(context).edit().putString("topics", topics.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString("\n")).apply()
    }

    fun loadSaved(context: Context) = loadStories(context, "saved")
    fun saveSaved(context: Context, stories: List<NewsStory>) = saveStories(context, "saved", stories)
    fun loadHistory(context: Context) = loadStories(context, "history")
    fun saveHistory(context: Context, stories: List<NewsStory>) = saveStories(context, "history", stories)
    private fun loadStories(context: Context, key: String): List<NewsStory> = runCatching {
        val a = JSONArray(prefs(context).getString(key, "[]") ?: "[]")
        (0 until a.length()).mapNotNull { i -> runCatching { NewsStory.fromJson(a.getJSONObject(i)) }.getOrNull() }.distinctBy { it.category.lowercase(Locale.ROOT) + "|" + it.key }
    }.getOrDefault(emptyList())
    private fun saveStories(context: Context, key: String, stories: List<NewsStory>) {
        val a = JSONArray(); stories.distinctBy { it.category.lowercase(Locale.ROOT) + "|" + it.key }.take(300).forEach { a.put(it.json()) }
        prefs(context).edit().putString(key, a.toString()).apply()
    }

    fun loadViewed(context: Context): Set<String> = prefs(context).getStringSet("viewed_story_keys", emptySet())?.toSet() ?: emptySet()
    fun markViewed(context: Context, key: String) {
        if (key.isBlank()) return
        val updated = (loadViewed(context) + key).toList().takeLast(1500).toSet()
        prefs(context).edit().putStringSet("viewed_story_keys", updated).apply()
    }

    fun saveViewed(context: Context, ids: Set<String>) {
        prefs(context).edit().putStringSet("viewed_story_keys", ids.toList().takeLast(1500).toSet()).apply()
    }

    fun loadSelectedTopic(context: Context): String =
        prefs(context).getString("selected_topic", "All")?.takeIf { it.isNotBlank() } ?: "All"

    fun saveSelectedTopic(context: Context, topic: String) {
        prefs(context).edit().putString("selected_topic", topic).apply()
    }

    /**
     * Resolve the publisher's lead image for a story that is currently on screen.
     * This bypasses a short-lived negative cache: an article may have been skipped by
     * the rotating background batch, so it deserves a direct attempt when the reader opens it.
     */
    fun recordRssImageLocation(context: Context, story: NewsStory) {
        val imageUrl = story.image?.takeIf { isUsableImage(it) && !isBadImage(it) } ?: return
        val existing = cachedPublisherAsset(context, story.link)
        if (existing?.imageUrl != null) return
        val publisherHost = runCatching { URL(story.link).host.lowercase(Locale.ROOT) }.getOrDefault("")
        val imageHost = runCatching { URL(imageUrl).host.lowercase(Locale.ROOT) }.getOrNull()
        storePublisherAsset(
            context,
            story.link,
            PublisherPageData(imageUrl, story.teaser, publisherHost, imageHost, "RSS feed image")
        )
    }

    suspend fun resolvePublisherStory(
        context: Context,
        story: NewsStory,
        forceRefresh: Boolean = false,
        rejectedImageUrl: String? = null
    ): NewsStory = withContext(Dispatchers.IO) {
        val cachedAsset = cachedPublisherAsset(context, story.link)
        val legacyCachedImage = if (cachedAsset == null) cachedImage(context, story.link).url else null
        // Do not trust an RSS or disk-cached image URL merely because it is non-empty.
        // Some feeds return tracking pixels, expired CDN URLs, or HTML error pages.
        // Probe the candidate using the same article Referer before allowing it to
        // short-circuit publisher-page extraction.
        val rejected = mutableSetOf<String>().apply {
            rejectedImageUrl?.takeIf { it.isNotBlank() }?.let(::add)
            listOfNotNull(story.image, cachedAsset?.imageUrl, legacyCachedImage)
                .distinct()
                .filter { it !in this }
                .forEach { candidate ->
                    if (!validateImageCandidate(story.link, candidate)) add(candidate)
                }
        }
        val cachedImageUrl = cachedAsset?.imageUrl ?: legacyCachedImage
        val imageFromCache = cachedImageUrl?.takeUnless { it in rejected }
        val cachedTeaser = cachedAsset?.teaser
        val bestCachedTeaser = betterTeaser(story.teaser, cachedTeaser)

        val imageAlreadyAvailable = !story.image.isNullOrBlank() && story.image !in rejected
        val cachedImageAvailable = !imageFromCache.isNullOrBlank()
        val teaserAlreadyUseful = (story.teaser.length >= 300) || (bestCachedTeaser?.length ?: 0) >= 300
        val cacheRecentlyChecked = cachedAsset != null &&
            System.currentTimeMillis() - cachedAsset.checkedAt < TimeUnit.MINUTES.toMillis(15)

        val cachedStory = story.copy(
            image = if (imageAlreadyAvailable) story.image else imageFromCache,
            teaser = bestCachedTeaser ?: story.teaser
        )
        if (!forceRefresh &&
            (imageAlreadyAvailable || cachedImageAvailable) &&
            cachedAsset == null &&
            teaserAlreadyUseful
        ) {
            val mappedImage = if (imageAlreadyAvailable) story.image else imageFromCache
            val publisherHost = runCatching { URL(story.link).host.lowercase(Locale.ROOT) }.getOrDefault("")
            val imageHost = mappedImage?.let { runCatching { URL(it).host.lowercase(Locale.ROOT) }.getOrNull() }
            val locator = if (imageAlreadyAvailable) "RSS feed image" else "legacy publisher image cache"
            storePublisherAsset(
                context,
                story.link,
                PublisherPageData(mappedImage, cachedStory.teaser, publisherHost, imageHost, locator)
            )
            return@withContext cachedStory
        }
        if (!forceRefresh &&
            (imageAlreadyAvailable || cachedImageAvailable || cachedAsset != null) &&
            teaserAlreadyUseful
        ) return@withContext cachedStory

        if (!forceRefresh && cacheRecentlyChecked &&
            (!imageAlreadyAvailable || teaserAlreadyUseful)
        ) return@withContext cachedStory

        val ignored = rejected + if (forceRefresh) setOfNotNull(story.image) else emptySet()
        val page = withTimeoutOrNull(12_000L) {
            runCatching { extractPublisherPage(story.link, ignored) }.getOrNull()
        } ?: return@withContext cachedStory

        storePublisherAsset(context, story.link, page)
        page.imageUrl?.let { storeCachedImages(context, listOf(story.link to it)) }

        story.copy(
            image = when {
                forceRefresh && page.imageUrl != null -> page.imageUrl
                imageAlreadyAvailable -> story.image
                else -> page.imageUrl ?: imageFromCache
            },
            teaser = betterTeaser(story.teaser, page.teaser) ?: story.teaser
        )
    }

    suspend fun resolveImageForStory(
        context: Context,
        story: NewsStory,
        forceRefresh: Boolean = false,
        rejectedImageUrl: String? = null
    ): String? = resolvePublisherStory(context, story, forceRefresh, rejectedImageUrl).image

    /**
     * Warm the article/image map for the next few stories while the current story is being read.
     * This work is independent of topic names, so manually-added topics use the same publisher map.
     */
    suspend fun enrichUpcomingStories(
        context: Context,
        stories: List<NewsStory>
    ): List<NewsStory> = withContext(Dispatchers.IO) {
        val selected = stories.distinctBy { it.link }.take(5)
        val semaphore = Semaphore(3)
        coroutineScope {
            selected.map { story ->
                async {
                    semaphore.withPermit {
                        recordRssImageLocation(context, story)
                        resolvePublisherStory(context, story)
                    }
                }
            }.awaitAll()
        }
    }

    private fun betterTeaser(existing: String?, candidate: String?): String? {
        val first = existing?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val second = candidate?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val usable = listOf(first, second).filter {
            it.length >= 45 &&
                !it.startsWith("read more", true) &&
                !it.startsWith("advertisement", true) &&
                !it.startsWith("subscribe", true)
        }
        return usable.maxByOrNull { it.length }?.take(560)
    }

    private fun cachedPublisherAsset(
        context: Context,
        articleUrl: String,
        now: Long = System.currentTimeMillis()
    ): CachedPublisherAsset? {
        val entries = runCatching {
            JSONArray(prefs(context).getString(PUBLISHER_ASSET_MAP_KEY, "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        for (index in entries.length() - 1 downTo 0) {
            val item = entries.optJSONObject(index) ?: continue
            if (item.optString("articleUrl") != articleUrl) continue
            val checkedAt = item.optLong("checkedAt", 0L)
            val image = item.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" }
            val teaser = item.optString("teaser").takeIf { it.isNotBlank() && it != "null" }
            val ttl = if (image != null) TimeUnit.DAYS.toMillis(7) else TimeUnit.MINUTES.toMillis(3)
            if (checkedAt > 0L && now - checkedAt < ttl) {
                return CachedPublisherAsset(
                    image,
                    teaser,
                    item.optString("publisherHost"),
                    item.optString("imageHost").takeIf { it.isNotBlank() && it != "null" },
                    item.optString("imageLocator"),
                    checkedAt
                )
            }
            entries.remove(index)
            prefs(context).edit().putString(PUBLISHER_ASSET_MAP_KEY, entries.toString()).apply()
            break
        }
        return null
    }

    private fun storePublisherAsset(context: Context, articleUrl: String, page: PublisherPageData) {
        val entries = runCatching {
            JSONArray(prefs(context).getString(PUBLISHER_ASSET_MAP_KEY, "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        for (index in entries.length() - 1 downTo 0) {
            if (entries.optJSONObject(index)?.optString("articleUrl") == articleUrl) entries.remove(index)
        }
        entries.put(JSONObject().apply {
            put("articleUrl", articleUrl)
            put("publisherHost", page.publisherHost)
            put("imageUrl", page.imageUrl ?: JSONObject.NULL)
            put("imageHost", page.imageHost ?: JSONObject.NULL)
            put("imageLocator", page.imageLocator)
            put("teaser", page.teaser ?: JSONObject.NULL)
            put("checkedAt", System.currentTimeMillis())
        })
        while (entries.length() > 512) entries.remove(0)
        prefs(context).edit().putString(PUBLISHER_ASSET_MAP_KEY, entries.toString()).apply()
    }


    private data class CachedImage(val found: Boolean, val url: String?)

    private fun cachedImage(context: Context, articleUrl: String, now: Long = System.currentTimeMillis()): CachedImage {
        val entries = runCatching { JSONArray(prefs(context).getString("publisher_image_cache_v1", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            if (item.optString("key") != articleUrl) continue
            val timestamp = item.optLong("at", 0L)
            val image = item.optString("url").takeIf { it.isNotBlank() && it != "null" }
            val ttl = if (image == null) TimeUnit.MINUTES.toMillis(15) else TimeUnit.DAYS.toMillis(30)
            if (timestamp > 0L && now - timestamp < ttl) return CachedImage(true, image)
            entries.remove(i)
            prefs(context).edit().putString("publisher_image_cache_v1", entries.toString()).apply()
            break
        }
        return CachedImage(false, null)
    }

    private fun storeCachedImages(context: Context, results: List<Pair<String, String?>>) {
        if (results.isEmpty()) return
        val entries = runCatching { JSONArray(prefs(context).getString("publisher_image_cache_v1", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        results.forEach { (key, url) ->
            for (i in entries.length() - 1 downTo 0) {
                if (entries.optJSONObject(i)?.optString("key") == key) entries.remove(i)
            }
            entries.put(JSONObject().apply {
                put("key", key)
                put("url", url ?: JSONObject.NULL)
                put("at", System.currentTimeMillis())
            })
        }
        while (entries.length() > 256) entries.remove(0)
        prefs(context).edit().putString("publisher_image_cache_v1", entries.toString()).apply()
    }

    private data class FeedOutcome(val feed: Feed, val stories: List<NewsStory>, val error: String? = null)

    suspend fun refresh(
        context: Context,
        topics: List<String>,
        resolveImages: Boolean = true
    ): List<NewsStory> = withContext(Dispatchers.IO) {
        val feeds = buildFeeds(topics)
        if (feeds.isEmpty()) {
            prefs(context).edit().putString(REFRESH_STATUS_KEY, "Add at least one topic to build your briefing.").apply()
            return@withContext emptyList()
        }
        val semaphore = Semaphore(6)
        val outcomes = coroutineScope {
            feeds.map { feed ->
                async {
                    semaphore.withPermit {
                        val attempt = withTimeoutOrNull(12_000L) { runCatching { readFeed(feed) } }
                        when {
                            attempt == null -> FeedOutcome(feed, emptyList(), "timed out")
                            attempt.isSuccess -> FeedOutcome(feed, attempt.getOrNull().orEmpty())
                            else -> FeedOutcome(feed, emptyList(), attempt.exceptionOrNull()?.message?.take(90) ?: "feed error")
                        }
                    }
                }
            }.awaitAll()
        }
        val successful = outcomes.count { it.error == null }
        val rawCount = outcomes.sumOf { it.stories.size }
        val fetchedFresh = outcomes.asSequence()
            .flatMap { it.stories.asSequence() }
            .filter { it.isFresh() }
            .filter { isRelevantToTopic(it) }
            .groupBy { it.category }
            .values
            .flatMap { group -> group.sortedByDescending { it.publishedAt ?: 0L }.take(50) }
            .sortedByDescending { it.publishedAt ?: 0L }
            .distinctBy { it.key }
            .take(600)

        val cached = loadCache(context).filter { isRelevantToTopic(it) }
        val combined = merge(cached, fetchedFresh).filter { isRelevantToTopic(it) }
        val imageLookups = if (resolveImages) combined.filter { it.image.isNullOrBlank() }
            .associate { story -> story.link to cachedImage(context, story.link) } else emptyMap()
        val fromImageCache = combined.map { story ->
            val cachedImage = imageLookups[story.link]
            if (story.image.isNullOrBlank() && cachedImage?.url != null) story.copy(image = cachedImage.url) else story
        }

        val withImages = if (!resolveImages) fromImageCache else {
            val missing = fromImageCache.filter { it.image.isNullOrBlank() && imageLookups[it.link]?.found != true }.distinctBy { it.link }
            val start = prefs(context).getInt("image_enrich_cursor", 0).let { if (missing.isEmpty()) 0 else it % missing.size }
            val rotated = missing.drop(start) + missing.take(start)
            val candidates = rotated.groupBy { it.category.lowercase(Locale.ROOT) }.values.flatMap { it.take(3) }.take(24)
            if (missing.isNotEmpty()) prefs(context).edit().putInt("image_enrich_cursor", (start + candidates.size) % missing.size).apply()
            val enrichSemaphore = Semaphore(4)
            val extracted = coroutineScope {
                candidates.map { story -> async {
                    enrichSemaphore.withPermit {
                        val page = withTimeoutOrNull(4_800L) { runCatching { extractPublisherPage(story.link) }.getOrNull() }
                        story.link to page
                    }
                } }.awaitAll()
            }
            extracted.forEach { (articleUrl, page) -> if (page != null) storePublisherAsset(context, articleUrl, page) }
            val newPages = extracted.toMap()
            fromImageCache.map { story ->
                val page = newPages[story.link]
                story.copy(
                    image = if (story.image.isNullOrBlank()) page?.imageUrl ?: story.image else story.image,
                    teaser = betterTeaser(story.teaser, page?.teaser) ?: story.teaser
                )
            }
        }

        val result = merge(emptyList(), withImages)
        saveCache(context, result)

        val failures = outcomes.filter { it.error != null }
        val status = when {
            successful == 0 -> {
                val details = failures.take(3).joinToString("; ") { hostName(it.feed.url) + ": " + it.error }
                "Could not connect to any of " + feeds.size + " news sources. Check your connection and retry. " + details
            }
            fetchedFresh.isEmpty() && rawCount == 0 ->
                "Connected to " + successful + " of " + feeds.size + " sources, but they returned no readable articles."
            fetchedFresh.isEmpty() ->
                "Checked " + successful + " of " + feeds.size + " sources. Received " + rawCount +
                    " items, but none had a verifiable publication date within 48 hours."
            else ->
                "Found " + fetchedFresh.size + " recent stories from " + successful + " of " + feeds.size + " sources."
        }
        prefs(context).edit().putString(REFRESH_STATUS_KEY, status).apply()
        if (successful > 0) prefs(context).edit().putLong(LAST_NEWS_REFRESH_AT_KEY, System.currentTimeMillis()).apply()
        result
    }

    /**
     * RSS feeds are sometimes broader than the topic they are attached to (for example,
     * city-news feeds used to supplement Transport). Never label an article as Transport
     * solely because it came from one of those feeds. Require an explicit mobility signal
     * in the headline or teaser before it enters that topic.
     */
    private fun isRelevantToTopic(story: NewsStory): Boolean {
        val topic = story.category.trim().lowercase(Locale.ROOT)
        val text = "${story.title} ${story.teaser}".lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        if (text.isBlank()) return false
        fun matches(vararg terms: String): Boolean = terms.any { term ->
            val needle = term.lowercase(Locale.ROOT)
            if (needle.contains(' ')) text.contains(needle)
            else Regex("(^| )${Regex.escape(needle)}( |$)").containsMatchIn(text)
        }
        val transportTopic = listOf("transport", "mobility", "traffic", "transit", "road").any { topic.contains(it) }
        if (transportTopic) return matches(
            "transport", "transportation", "mobility", "public transport", "public transit",
            "transit", "commute", "commuter", "traffic", "congestion", "road", "roads",
            "highway", "expressway", "motorway", "bridge", "flyover", "underpass", "railway",
            "rail", "train", "metro", "subway", "tram", "bus", "buses", "bus route",
            "bus service", "station", "airport", "aviation", "port", "shipping", "ferry",
            "cycling", "cyclist", "pedestrian", "footpath", "sidewalk", "walkability",
            "parking", "toll", "vehicle", "freight", "logistics", "road safety", "crash",
            "collision", "accident", "roadwork", "pothole", "lane", "intersection", "signal",
            "route", "fare", "ticket", "last mile", "first mile", "multimodal"
        )
        val urbanTopic = listOf("urban", "planning", "city planning", "regional planning").any { topic.contains(it) }
        if (urbanTopic) return matches(
            "urban", "urban planning", "city planning", "town planning", "regional planning",
            "master plan", "land use", "zoning", "urban design", "city development",
            "municipal", "municipality", "metropolitan", "smart city", "housing policy",
            "affordable housing", "slum", "informal settlement", "public space", "public realm",
            "streetscape", "street design", "urban infrastructure", "stormwater", "drainage",
            "sewerage", "solid waste", "water supply", "urban heat", "city resilience",
            "urban sprawl", "densification", "transit oriented", "walkability", "mixed use",
            "development plan", "land pooling", "building regulations", "planning authority"
        )
        val architectureTopic = listOf("architecture", "architectural", "building design").any { topic.contains(it) }
        if (architectureTopic) return matches(
            "architecture", "architectural", "architect", "building design", "built environment",
            "building construction", "facade", "structural design", "heritage conservation",
            "adaptive reuse", "interior architecture", "landscape architecture", "architectural design"
        )
        val climateTopic = listOf("climate", "environment", "sustainability").any { topic.contains(it) }
        if (climateTopic) return matches(
            "climate", "climate change", "global warming", "emission", "carbon", "renewable",
            "air pollution", "pollution", "biodiversity", "conservation", "sustainability",
            "extreme heat", "flood", "drought", "sea level", "environment", "ecosystem"
        )
        // Broad geography/news topics intentionally remain broad; specialist topics do not.
        return true
    }

    private data class Feed(val topic: String, val url: String, val trustRssImages: Boolean)
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun buildFeeds(topics: List<String>): List<Feed> {
        val out = linkedMapOf<String, Feed>()
        fun add(topic: String, url: String, images: Boolean = true) {
            out.putIfAbsent("${topic.lowercase(Locale.ROOT)}|$url", Feed(topic, url, images))
        }
        fun google(topic: String, query: String) {
            add(topic, "https://news.google.com/rss/search?q=${enc("$query when:7d")}&hl=en-IN&gl=IN&ceid=IN:en", false)
        }
        topics.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase(Locale.ROOT) }.forEach { topic ->
            val key = topic.lowercase(Locale.ROOT)
            when (key) {
                "tamil nadu" -> {
                    google(topic, "Tamil Nadu OR Chennai OR Coimbatore OR Madurai")
                    google(topic, "Chennai Tamil Nadu district government infrastructure development")
                    add(topic, "https://www.thehindu.com/news/national/tamil-nadu/feeder/default.rss")
                    add(topic, "https://indianexpress.com/section/cities/chennai/feed/")
                    add(topic, "https://www.oneindia.com/rss/feeds/chennai-fb.xml")
                }
                "national", "india" -> {
                    google(topic, "India national news")
                    google(topic, "India government policy economy parliament science")
                    add(topic, "https://www.thehindu.com/news/national/feeder/default.rss")
                    add(topic, "https://indianexpress.com/section/india/feed/")
                    add(topic, "https://feeds.bbci.co.uk/news/world/asia/india/rss.xml")
                    add(topic, "https://www.hindustantimes.com/feeds/rss/india-news/rssfeed.xml")
                    add(topic, "https://www.indiatoday.in/rss/1206514")
                }
                "world", "international" -> {
                    google(topic, "world international news")
                    google(topic, "world geopolitics climate economy science")
                    add(topic, "https://feeds.bbci.co.uk/news/world/rss.xml")
                    add(topic, "https://www.theguardian.com/world/rss")
                    add(topic, "https://www.hindustantimes.com/feeds/rss/world-news/rssfeed.xml")
                }
                else -> {
                    val query = when {
                        listOf("transport", "mobility", "traffic", "transit", "road").any { key.contains(it) } ->
                            "(transport OR mobility OR metro OR railway OR bus OR traffic OR highway OR aviation OR port) India"
                        listOf("architecture", "urban", "planning", "design", "building").any { key.contains(it) } ->
                            "\"$topic\" India city development"
                        else -> "$topic India"
                    }
                    google(topic, query)
                    google(topic, "$topic latest developments projects research")
                }
            }
            when {
                listOf("architecture", "design", "building").any { key.contains(it) } -> {
                    add(topic, "https://www.archdaily.com/rss")
                    add(topic, "https://www.dezeen.com/feed/")
                    add(topic, "https://www.theguardian.com/cities/rss")
                    add(topic, "https://indianexpress.com/section/lifestyle/art-and-culture/feed/")
                }
                listOf("urban", "planning").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/cities/rss")
                    add(topic, "https://indianexpress.com/section/cities/feed/")
                    add(topic, "https://www.thehindu.com/news/cities/feeder/default.rss")
                }
                listOf("transport", "mobility", "traffic", "transit", "road").any { key.contains(it) } -> {
                    add(topic, "https://indianexpress.com/section/cities/feed/")
                    add(topic, "https://www.thehindu.com/news/cities/feeder/default.rss")
                    add(topic, "https://www.theguardian.com/uk/transport/rss")
                }
                listOf("climate", "environment", "sustainability").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/environment/climate-crisis/rss")
                    add(topic, "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml")
                }
                listOf("technology", "tech", "science", "space").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/technology/rss")
                    add(topic, "https://feeds.bbci.co.uk/news/technology/rss.xml")
                }
                listOf("business", "economy", "finance", "market").any { key.contains(it) } -> {
                    add(topic, "https://www.thehindu.com/business/feeder/default.rss")
                    add(topic, "https://feeds.bbci.co.uk/news/business/rss.xml")
                }
            }
        }
        return out.values.toList()
    }

    private fun readFeed(feed: Feed): List<NewsStory> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36 ECHO/1.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
            setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
        }
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw java.io.IOException("HTTP $responseCode")
            connection.inputStream.use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                    setInput(input, "UTF-8")
                }
                val items = mutableListOf<NewsStory>()
                var event = parser.eventType
                var inItem = false
                var title = ""
                var link = ""
                var summary = ""
                var publishedDate = ""
                var updatedDate = ""
                var source = ""
                val images = mutableListOf<Pair<String, Int>>()
                fun image(raw: String?, score: Int) {
                    if (feed.trustRssImages && isUsableImage(raw) && !isBadImage(raw)) images += raw!!.trim() to score
                }

                while (event != XmlPullParser.END_DOCUMENT && items.size < 100) {
                    if (event == XmlPullParser.START_TAG) {
                        val tag = parser.name.substringAfterLast(':').lowercase(Locale.ROOT)
                        val attrs = (0 until parser.attributeCount).associate { index ->
                            parser.getAttributeName(index).substringAfterLast(':').lowercase(Locale.ROOT) to parser.getAttributeValue(index)
                        }
                        if (tag == "item" || tag == "entry") {
                            inItem = true
                            title = ""; link = ""; summary = ""; publishedDate = ""; updatedDate = ""; source = ""
                            images.clear()
                        } else if (inItem) {
                            val type = attrs["type"].orEmpty().lowercase(Locale.ROOT)
                            val mediaUrl = attrs["url"] ?: attrs["href"] ?: attrs["src"]
                            when (tag) {
                                "title" -> title = parser.nextTextSafe().plain()
                                "link" -> {
                                    val href = attrs["href"]
                                    val rel = attrs["rel"]
                                    if (feed.trustRssImages && type.startsWith("image/")) image(href ?: attrs["url"], 100)
                                    if (!href.isNullOrBlank() && (rel == null || rel == "alternate")) link = href
                                    else if (href.isNullOrBlank()) link = parser.nextTextSafe().trim()
                                }
                                "description", "summary", "content", "encoded" -> {
                                    if (tag == "content" &&
                                        (attrs["medium"].equals("image", true) || type.startsWith("image/"))
                                    ) image(mediaUrl, 100)
                                    val value = parser.nextTextSafe()
                                    if (summary.isBlank()) summary = value
                                    if (feed.trustRssImages) {
                                        extractImages(value).forEach { image(it, 60) }
                                        if (type.startsWith("image/")) image(mediaUrl, 95)
                                    }
                                }
                                "enclosure", "thumbnail" -> if (type.startsWith("image/") || isUsableImage(mediaUrl)) {
                                    image(mediaUrl, if (tag == "enclosure") 90 else 45)
                                }
                                "pubdate", "published", "issued", "date", "created" -> {
                                    val candidate = parser.nextTextSafe().trim()
                                    if (publishedDate.isBlank() && candidate.isNotBlank()) publishedDate = candidate
                                }
                                "updated", "modified" -> {
                                    val candidate = parser.nextTextSafe().trim()
                                    if (updatedDate.isBlank() && candidate.isNotBlank()) updatedDate = candidate
                                }
                                "source" -> source = parser.nextTextSafe().plain()
                                else -> if (feed.trustRssImages && (tag.contains("thumbnail") || tag.contains("image") || type.startsWith("image/"))) {
                                    image(mediaUrl, 50)
                                }
                            }
                        }
                    } else if (event == XmlPullParser.END_TAG) {
                        val tag = parser.name.substringAfterLast(':').lowercase(Locale.ROOT)
                        if (tag == "item" || tag == "entry") {
                            inItem = false
                            val rawLink = link.trim()
                            val resolvedLink = runCatching { URL(URL(feed.url), rawLink).toString() }.getOrDefault(rawLink)
                            val date = publishedDate.ifBlank { updatedDate }
                            if (title.isNotBlank() &&
                                (resolvedLink.startsWith("https://") || resolvedLink.startsWith("http://")) &&
                                date.isNotBlank()
                            ) {
                                val bestImage = images.maxByOrNull { it.second }?.first
                                items += NewsStory(
                                    title.plain().take(240), summary.plain().take(560), resolvedLink,
                                    bestImage, source.ifBlank { hostName(resolvedLink) }, feed.topic, date
                                )
                            }
                        }
                    }
                    event = parser.next()
                }
                return items
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun extractPublisherPage(articleUrl: String, rejectedImageUrls: Set<String> = emptySet()): PublisherPageData? {
        val url = runCatching { URL(articleUrl) }.getOrNull() ?: return null
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_500
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
            setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
            setRequestProperty("Referer", "https://www.google.com/")
        }

        try {
            if (connection.responseCode !in 200..299) return null
            val finalUrl = connection.url
            if (finalUrl.host.contains("news.google.com", true)) return null
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8)
                .use { it.readTextLimited(1_200_000) }

            val profile = publisherImageProfile(finalUrl.toString())
            val candidates = mutableListOf<Pair<String, Int>>()
            fun addCandidate(raw: String?, score: Int) {
                if (raw.isNullOrBlank()) return
                val resolved = runCatching { URL(finalUrl, raw.trim()).toString() }.getOrNull() ?: return
                if (isUsableImage(resolved) && !isBadImage(resolved) && resolved !in rejectedImageUrls) candidates += resolved to score
            }

            val metaRegex = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
            val attrRegex = Regex("""([\w:-]+)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            metaRegex.findAll(html).forEach { tag ->
                val attrs = attrRegex.findAll(tag.value)
                    .associate { it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2].replace("&amp;", "&") }
                val property = (attrs["property"] ?: attrs["name"] ?: attrs["itemprop"] ?: "")
                    .lowercase(Locale.ROOT)
                val score = when (property) {
                    "og:image", "og:image:secure_url" -> 125
                    "twitter:image", "twitter:image:src" -> 115
                    "image", "thumbnail", "thumbnailurl" -> 100
                    else -> if (attrs["itemprop"].equals("image", true)) 120 else 0
                }
                if (score > 0) addCandidate(attrs["content"] ?: attrs["href"], score + (profile?.metaBoosts?.get(property) ?: 0))
            }

            // The Hindu and several other publishers expose the article image in JSON-LD
            // even when RSS contains only the headline and canonical URL.
            val jsonLdRegex = Regex(
                """<script\b[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            jsonLdRegex.findAll(html).take(12).forEach { script ->
                val payload = script.groupValues[1].trim()
                if (payload.isNotBlank()) {
                    runCatching {
                        val value: Any = if (payload.startsWith("[")) JSONArray(payload) else JSONObject(payload)
                        collectStructuredImageUrls(value, finalUrl, candidates)
                    }
                }
            }

            // Known publishers place lead images in different article/gallery containers.
            // This is a host-to-locator map, not a topic-to-image hardcode.
            profile?.leadMarkers?.forEach { marker ->
                val markerIndex = html.indexOf(marker, ignoreCase = true)
                if (markerIndex >= 0) {
                    val start = (markerIndex - 1800).coerceAtLeast(0)
                    val end = (markerIndex + 28_000).coerceAtMost(html.length)
                    extractImages(html.substring(start, end), finalUrl).forEach {
                        addCandidate(it, 150 + profile.leadContainerBoost)
                    }
                }
            }

            // Prefer an article's first figure image over unrelated images later on the page.
            val figureRegex = Regex(
                """<figure\b[^>]*>.*?</figure>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            figureRegex.findAll(html).take(4).forEachIndexed { index, figure ->
                extractImages(figure.value, finalUrl).forEach { addCandidate(it, 105 - index * 3) }
            }

            val linkRegex = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
            linkRegex.findAll(html).forEach { tag ->
                val attrs = attrRegex.findAll(tag.value)
                    .associate { it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2] }
                if (attrs["rel"].orEmpty().contains("image_src", true)) {
                    addCandidate(attrs["href"], 95)
                }
            }

            extractImages(html, finalUrl).forEach { addCandidate(it, 60) }

            val selected = candidates
                .distinctBy { it.first }
                .filter { it.first !in rejectedImageUrls }
                .sortedByDescending { it.second }
                .take(24)
                .firstNotNullOfOrNull { (candidate, score) ->
                    candidate.takeIf { validateImageCandidate(finalUrl.toString(), it) }?.let { it to score }
                }
            val imageUrl = selected?.first
            val imageScore = selected?.second ?: 0
            val locator = when {
                imageScore >= 170 -> "publisher lead container"
                imageScore >= 145 -> "Open Graph / publisher metadata"
                imageScore >= 118 -> "JSON-LD structured data"
                imageScore >= 105 -> "article figure"
                imageScore >= 95 -> "image_src link"
                imageScore > 0 -> "article image element"
                else -> "not found"
            }
            return PublisherPageData(
                imageUrl = imageUrl,
                teaser = extractArticleTeaser(html),
                publisherHost = finalUrl.host.lowercase(Locale.ROOT),
                imageHost = imageUrl?.let { runCatching { URL(it).host.lowercase(Locale.ROOT) }.getOrNull() },
                imageLocator = locator
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun collectStructuredTeasers(
        value: Any?,
        output: MutableList<String>,
        depth: Int = 0
    ) {
        if (depth > 10 || output.size >= 30 || value == null || value == JSONObject.NULL) return
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    when (key.lowercase(Locale.ROOT)) {
                        "description", "articlebody", "abstract", "summary" -> {
                            if (child is String) {
                                child.plain().takeIf { it.length >= 45 }?.let(output::add)
                            } else {
                                collectStructuredTeasers(child, output, depth + 1)
                            }
                        }
                        else -> collectStructuredTeasers(child, output, depth + 1)
                    }
                }
            }
            is JSONArray -> {
                for (index in 0 until minOf(value.length(), 20)) {
                    collectStructuredTeasers(value.opt(index), output, depth + 1)
                }
            }
        }
    }

    private fun extractArticleTeaser(html: String): String? {
        val metaRegex = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([\w:-]+)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        val metaDescriptions = mutableListOf<String>()
        val jsonLdRegex = Regex(
            """<script\b[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val structuredDescriptions = mutableListOf<String>()
        jsonLdRegex.findAll(html).take(12).forEach { script ->
            val payload = script.groupValues[1].trim()
            if (payload.isNotBlank()) {
                runCatching {
                    val value: Any = if (payload.startsWith("[")) JSONArray(payload) else JSONObject(payload)
                    collectStructuredTeasers(value, structuredDescriptions)
                }
            }
        }
        metaRegex.findAll(html).forEach { tag ->
            val attrs = attrRegex.findAll(tag.value)
                .associate { it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2].replace("&amp;", "&") }
            val name = (attrs["property"] ?: attrs["name"] ?: "").lowercase(Locale.ROOT)
            if (name in setOf("og:description", "twitter:description", "description", "article:summary")) {
                attrs["content"]?.plain()?.takeIf { it.length >= 45 }?.let(metaDescriptions::add)
            }
        }

        val articleBlock = Regex(
            """<article\b[^>]*>.*?</article>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.value ?: html

        val cleaned = articleBlock
            .replace(
                Regex("""<(script|style|noscript|nav|aside|footer|header)[^>]*>.*?</\1>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                " "
            )
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")

        val paragraphs = Regex(
            """<p\b[^>]*>(.*?)</p>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(cleaned).map { it.groupValues[1].plain() }
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter {
                it.length >= 55 &&
                    !it.startsWith("advertisement", true) &&
                    !it.startsWith("subscribe", true) &&
                    !it.startsWith("read more", true) &&
                    !it.startsWith("also read", true) &&
                    !it.contains("sign up for our newsletter", true)
            }
            .distinct()
            .take(3)
            .toList()

        val paragraphText = paragraphs.joinToString(" ").take(560)
        val metaText = (metaDescriptions + structuredDescriptions).maxByOrNull { it.length }.orEmpty()
        val best = when {
            paragraphText.length >= 150 && paragraphText.length >= metaText.length -> paragraphText
            metaText.length >= 80 -> metaText
            paragraphText.isNotBlank() -> paragraphText
            else -> metaText
        }
        return best.take(560).takeIf { it.length >= 45 }
    }

    private fun collectStructuredImageUrls(
        value: Any?,
        baseUrl: URL,
        target: MutableList<Pair<String, Int>>,
        inheritedImageContext: Boolean = false,
        depth: Int = 0
    ) {
        if (depth > 12 || target.size > 80 || value == null || value == JSONObject.NULL) return
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    val normalized = key.lowercase(Locale.ROOT)
                    val isImageField = normalized in setOf(
                        "image", "images", "thumbnail", "thumbnailurl", "contenturl",
                        "primaryimageofpage", "associatedmedia", "heroimage", "featuredimage",
                        "leadimage", "socialimage", "ogimage", "coverimage", "imageurl"
                    )
                    collectStructuredImageUrls(
                        child,
                        baseUrl,
                        target,
                        inheritedImageContext || isImageField,
                        depth + 1
                    )
                }
            }
            is JSONArray -> {
                for (index in 0 until minOf(value.length(), 30)) {
                    collectStructuredImageUrls(
                        value.opt(index), baseUrl, target, inheritedImageContext, depth + 1
                    )
                }
            }
            is String -> {
                if (inheritedImageContext) {
                    val candidate = runCatching { URL(baseUrl, value.trim()).toString() }.getOrNull()
                    if (candidate != null && isUsableImage(candidate) && !isBadImage(candidate)) {
                        target += candidate to 118
                    }
                }
            }
        }
    }

    private fun validateImageCandidate(articleUrl: String, imageUrl: String): Boolean {
        val url = runCatching { URL(imageUrl) }.getOrNull() ?: return false
        val connection = runCatching { url.openConnection() as HttpURLConnection }.getOrNull() ?: return false
        try {
            connection.connectTimeout = 2_800
            connection.readTimeout = 3_500
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36 ECHO/1.0"
            )
            connection.setRequestProperty("Referer", articleUrl)
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
            if (connection.responseCode !in 200..299) return false

            val mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val header = ByteArray(32)
            val count = connection.inputStream.use { it.read(header) }
            if (count <= 0) return false
            val prefix = String(header, 0, count, Charsets.US_ASCII).trimStart().lowercase(Locale.ROOT)
            if (prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("<?xml")) {
                return false
            }

            val jpeg = count >= 3 && header[0] == 0xFF.toByte() &&
                header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
            val png = count >= 8 && header[0] == 0x89.toByte() &&
                header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
            val gif = count >= 6 && prefix.startsWith("gif8")
            val webp = count >= 12 && prefix.startsWith("riff") &&
                String(header, 8, 4, Charsets.US_ASCII) == "WEBP"
            val avif = count >= 12 && String(header, 4, 4, Charsets.US_ASCII) == "ftyp" &&
                String(header, 8, 4, Charsets.US_ASCII).startsWith("avi")
            return mime.startsWith("image/") || jpeg || png || gif || webp || avif
        } catch (_: Exception) {
            return false
        } finally {
            connection.disconnect()
        }
    }

    private fun extractImages(html: String, baseUrl: URL? = null): List<String> {
        val tagRegex = Regex("<(?:img|source)[^>]+>", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([\w:-]+)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val imageAttrs = listOf(
            "src", "data-src", "data-original", "data-lazy-src", "data-original-src",
            "data-image-src", "data-actualsrc", "data-fallback-src", "data-full-src",
            "data-img-src", "data-image", "data-image-url", "data-zoom-src"
        )
        val srcsetAttrs = listOf("srcset", "data-srcset", "data-lazy-srcset", "data-original-srcset", "data-full-srcset")
        val result = mutableListOf<String>()

        fun resolve(value: String): String? {
            val raw = value.trim().substringBefore(" ").trim()
            if (raw.isBlank() || raw.startsWith("data:", true) || raw.startsWith("blob:", true)) return null
            val resolved = runCatching {
                if (baseUrl == null) URL(raw).toString() else URL(baseUrl, raw).toString()
            }.getOrNull() ?: return null
            return resolved.takeIf { isUsableImage(it) && !isBadImage(it) }
        }

        tagRegex.findAll(html).take(300).forEach { tag ->
            val attrs = attrRegex.findAll(tag.value)
                .associate { it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2].replace("&amp;", "&") }

            imageAttrs.firstNotNullOfOrNull { key -> attrs[key]?.let(::resolve) }?.let(result::add)

            val style = attrs["style"].orEmpty()
            Regex("""background(?:-image)?\s*:[^;]*url\([\s\"']*([^\s\"')]+)""", RegexOption.IGNORE_CASE)
                .find(style)?.groupValues?.getOrNull(1)?.let(::resolve)?.let(result::add)

            val srcset = srcsetAttrs.firstNotNullOfOrNull { key -> attrs[key] }
            if (!srcset.isNullOrBlank()) {
                val best = srcset.split(',')
                    .mapNotNull { candidate ->
                        val parts = candidate.trim().split(Regex("\\s+"))
                        val imageUrl = parts.firstOrNull()?.let(::resolve) ?: return@mapNotNull null
                        val width = parts.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: 0
                        val density = parts.getOrNull(1)?.removeSuffix("x")?.toFloatOrNull() ?: 0f
                        Triple(imageUrl, width, density)
                    }
                    .maxByOrNull { maxOf(it.second.toFloat(), it.third * 1000f) }
                    ?.first
                best?.let(result::add)
            }
        }
        return result.distinct().take(80)
    }

    private fun isUsableImage(value: String?): Boolean = !value.isNullOrBlank() &&
        (value.startsWith("https://", true) || value.startsWith("http://", true)) && !value.startsWith("data:", true)

    private fun isBadImage(value: String?): Boolean {
        if (value.isNullOrBlank()) return true
        val s = value.lowercase()
        return listOf("news.google.com", "gstatic.com/images/branding", "googlelogo", "google_logo", "googleusercontent.com", "ggpht.com", "favicon", "apple-touch-icon", "publisher-logo", "site-logo", "/logo.", "logo_", "logo-").any { token -> s.contains(token) }
    }

    private fun String.plain() = android.text.Html.fromHtml(this, android.text.Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim()
    private fun XmlPullParser.nextTextSafe(): String = runCatching { nextText() }.getOrDefault("")
    private fun java.io.BufferedReader.readTextLimited(max: Int): String {
        val out = StringBuilder(); val buffer = CharArray(8192); var total = 0
        while (total < max) { val n = read(buffer, 0, minOf(buffer.size, max - total)); if (n <= 0) break; out.append(buffer, 0, n); total += n }
        return out.toString()
    }
    private fun hostName(url: String): String = runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("News")
}
