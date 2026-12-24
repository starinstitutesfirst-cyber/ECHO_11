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
private const val PREFS = "prism_final" // Kept for backward-compatible migration of existing installs.
private const val CACHE_KEY = "stories_cache"
private val DEFAULT_TOPICS = listOf("Tamil Nadu", "National", "World", "Architecture", "Urban Planning", "Transport", "Climate Change", "Technology")

private fun parseDate(raw: String): Long? {
    val s = raw.trim()
    if (s.isBlank()) return null
    runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()?.let { return it }
    runCatching { OffsetDateTime.parse(s, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
    runCatching { ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
    val patterns = listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd HH:mm:ss")
    patterns.forEach { pattern ->
        runCatching { SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(s)?.time }.getOrNull()?.let { return it }
    }
    return null
}

private fun NewsStory.isFresh(now: Long = System.currentTimeMillis()): Boolean {
    val time = publishedAt ?: return false
    return time <= now + TimeUnit.MINUTES.toMillis(5) && now - time <= MAX_AGE_MS
}

internal object NewsRepository {
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadCache(context: Context): List<NewsStory> = runCatching {
        val array = JSONArray(prefs(context).getString(CACHE_KEY, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i -> runCatching { NewsStory.fromJson(array.getJSONObject(i)) }.getOrNull() }
            .filter { it.isFresh() }
            .map { story -> if (isBadImage(story.image)) story.copy(image = null) else story }
            .distinctBy { "${it.category.lowercase(Locale.ROOT)}|${it.key}" }
            .sortedByDescending { it.publishedAt ?: 0L }.take(400)
    }.getOrDefault(emptyList())

    fun saveCache(context: Context, stories: List<NewsStory>) {
        val array = JSONArray()
        stories.asSequence().filter { it.isFresh() }.distinctBy { "${it.category.lowercase(Locale.ROOT)}|${it.key}" }.take(400).forEach { array.put(it.json()) }
        prefs(context).edit().putString(CACHE_KEY, array.toString()).apply()
    }

    fun merge(existing: List<NewsStory>, incoming: List<NewsStory>): List<NewsStory> {
        val oldByKey = existing.associateBy { "${it.category.lowercase()}|${it.key}" }
        return incoming.asSequence().filter { it.title.isNotBlank() && it.link.startsWith("http") && it.isFresh() }
            .map { fresh ->
                val old = oldByKey["${fresh.category.lowercase()}|${fresh.key}"]
                fresh.copy(image = fresh.image?.takeUnless { isBadImage(it) } ?: old?.image?.takeUnless { isBadImage(it) })
            }
            .plus(existing.asSequence().filter { it.title.isNotBlank() && it.link.startsWith("http") && it.isFresh() })
            .distinctBy { "${it.category.lowercase()}|${it.key}" }
            .sortedByDescending { it.publishedAt ?: 0L }.take(400).toList()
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

    suspend fun refresh(context: Context, topics: List<String>): List<NewsStory> = withContext(Dispatchers.IO) {
        val feeds = buildFeeds(topics)
        val semaphore = Semaphore(3)
        val results = coroutineScope {
            feeds.map { feed -> async {
                semaphore.withPermit {
                    withTimeoutOrNull(8_000L) { runCatching { readFeed(feed) }.getOrDefault(emptyList()) } ?: emptyList()
                }
            } }.awaitAll()
        }
        val now = System.currentTimeMillis()
        val byTopic = linkedMapOf<String, MutableList<NewsStory>>()
        results.flatten()
            .filter { it.isFresh(now) }
            .filter { isRelevantToTopic(it) }
            .forEach { story -> byTopic.getOrPut(story.category) { mutableListOf() }.add(story) }
        val fresh = byTopic.flatMap { (_, list) -> list.distinctBy { it.key }.sortedByDescending { it.publishedAt ?: 0L }.take(40) }
        // Revalidate persisted entries too, so previously mislabelled stories do not
        // survive the relevance fix merely because they were already cached.
        val cached = loadCache(context).filter { isRelevantToTopic(it) }
        val combined = merge(cached, fresh).filter { isRelevantToTopic(it) }
        // Reuse cached publisher images and recent negative results before opening article pages again.
        val imageLookups = combined.filter { it.image.isNullOrBlank() }
            .associate { story -> story.link to cachedImage(context, story.link) }
        val fromImageCache = combined.map { story ->
            val cached = imageLookups[story.link]
            if (story.image.isNullOrBlank() && cached?.url != null) story.copy(image = cached.url) else story
        }

        // Resolve a rotating batch with bounded concurrency so image work cannot freeze the feed.
        val missing = fromImageCache.filter { it.image.isNullOrBlank() && imageLookups[it.link]?.found != true }
            .distinctBy { it.link }
        val start = prefs(context).getInt("image_enrich_cursor", 0).let { if (missing.isEmpty()) 0 else it % missing.size }
        val candidates = (missing.drop(start) + missing.take(start)).take(8)
        if (missing.isNotEmpty()) prefs(context).edit().putInt("image_enrich_cursor", (start + candidates.size) % missing.size).apply()
        val enrichSemaphore = Semaphore(4)
        val extracted = coroutineScope {
            candidates.map { story -> async {
                enrichSemaphore.withPermit {
                    val image = withTimeoutOrNull(4_500L) {
                        runCatching { extractPublisherImage(story.link) }.getOrNull()
                    }
                    story.link to image
                }
            } }.awaitAll()
        }
        storeCachedImages(context, extracted)
        val newImages = extracted.toMap()
        val resolved = fromImageCache.map { story ->
            if (story.image.isNullOrBlank()) story.copy(image = newImages[story.link]) else story
        }
        val result = merge(emptyList(), resolved)
        saveCache(context, result)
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
        val transportTopic = listOf("transport", "mobility", "traffic", "transit", "road")
            .any { topic.contains(it) }
        if (!transportTopic) return true

        val text = "${story.title} ${story.teaser}".lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        if (text.isBlank()) return false

        val mobilityTerms = listOf(
            "transport", "transportation", "mobility", "public transport", "public transit",
            "transit", "commute", "commuter", "traffic", "congestion", "road", "roads",
            "highway", "expressway", "motorway", "bridge", "flyover", "underpass",
            "railway", "rail", "train", "metro", "subway", "tram", "bus", "buses",
            "bus route", "bus service", "rail service", "station", "airport", "aviation",
            "port", "shipping", "ferry", "cycling", "cyclist", "pedestrian", "footpath",
            "sidewalk", "walkability", "parking", "toll", "vehicle", "vehicles", "freight",
            "logistics", "road safety", "crash", "collision", "accident", "roadwork", "roadworks", "pothole", "lane", "intersection", "signal", "tunnel", "route", "fare", "ticket", "last mile", "first mile", "multimodal"
        )
        return mobilityTerms.any { term ->
            if (term.contains(' ')) text.contains(term)
            else Regex("(^| )${Regex.escape(term)}( |$)").containsMatchIn(text)
        }
    }

    private data class Feed(val topic: String, val url: String, val trustRssImages: Boolean)
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun buildFeeds(topics: List<String>): List<Feed> {
        val out = linkedMapOf<String, Feed>()
        fun add(topic: String, url: String, images: Boolean = true) { out.putIfAbsent("${topic.lowercase()}|$url", Feed(topic, url, images)) }
        topics.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.forEach { topic ->
            val key = topic.lowercase()
            when (key) {
                "tamil nadu" -> {
                    add(topic, "https://www.thehindu.com/news/national/tamil-nadu/feeder/default.rss")
                    add(topic, "https://indianexpress.com/section/cities/chennai/feed/")
                    add(topic, "https://news.google.com/rss/search?q=${enc("Tamil Nadu Chennai when:2d")}&hl=en-IN&gl=IN&ceid=IN:en", false)
                }
                "national", "india" -> {
                    add(topic, "https://feeds.bbci.co.uk/news/india/rss.xml")
                    add(topic, "https://www.thehindu.com/news/national/feeder/default.rss")
                    add(topic, "https://indianexpress.com/section/india/feed/")
                    add(topic, "https://news.google.com/rss/search?q=${enc("India latest news when:2d")}&hl=en-IN&gl=IN&ceid=IN:en", false)
                }
                "world", "international" -> {
                    add(topic, "https://feeds.bbci.co.uk/news/world/rss.xml")
                    add(topic, "https://www.theguardian.com/world/rss")
                    add(topic, "https://www.thehindu.com/news/international/feeder/default.rss")
                    add(topic, "https://news.google.com/rss/search?q=${enc("world news when:2d")}&hl=en-IN&gl=IN&ceid=IN:en", false)
                }
                else -> {
                    val query = if (key in setOf("transport", "mobility", "traffic", "transit", "road"))
                        "(transport OR mobility OR metro OR railway OR bus OR traffic OR highway OR aviation OR port) India when:2d"
                    else "$topic when:2d"
                    add(topic, "https://news.google.com/rss/search?q=${enc(query)}&hl=en-IN&gl=IN&ceid=IN:en", false)
                }
            }
            when {
                listOf("architecture", "design", "building", "urban", "planning").any { key.contains(it) } -> {
                    add(topic, "https://www.archdaily.com/rss"); add(topic, "https://www.dezeen.com/feed/"); add(topic, "https://www.theguardian.com/cities/rss")
                }
                listOf("transport", "mobility", "traffic", "transit", "road").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/uk/transport/rss"); add(topic, "https://indianexpress.com/section/cities/feed/"); add(topic, "https://www.thehindu.com/news/cities/feeder/default.rss")
                }
                listOf("climate", "environment", "sustainability").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/environment/climate-crisis/rss"); add(topic, "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml")
                }
                listOf("technology", "tech", "science", "space").any { key.contains(it) } -> {
                    add(topic, "https://www.theguardian.com/technology/rss"); add(topic, "https://feeds.bbci.co.uk/news/technology/rss.xml")
                }
                listOf("business", "economy", "finance", "market").any { key.contains(it) } -> {
                    add(topic, "https://www.thehindu.com/business/feeder/default.rss"); add(topic, "https://feeds.bbci.co.uk/news/business/rss.xml")
                }
            }
        }
        return out.values.toList()
    }

    private fun readFeed(feed: Feed): List<NewsStory> {
        val connection = (URL(feed.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2800; readTimeout = 3500; requestMethod = "GET"; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ECHO/1.0 (Android news reader)")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
        }
        try {
            if (connection.responseCode !in 200..299) return emptyList()
            connection.inputStream.use { input ->
                val parser = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true); setInput(input, "UTF-8") }
                val items = mutableListOf<NewsStory>()
                var event = parser.eventType
                var inItem = false
                var title = ""; var link = ""; var summary = ""; var date = ""; var source = ""
                val images = mutableListOf<Pair<String, Int>>()
                fun image(raw: String?, score: Int) {
                    if (feed.trustRssImages && isUsableImage(raw) && !isBadImage(raw)) images += raw!!.trim() to score
                }
                while (event != XmlPullParser.END_DOCUMENT && items.size < 50) {
                    if (event == XmlPullParser.START_TAG) {
                        val tag = parser.name.substringAfter(':').lowercase()
                        val attrs = (0 until parser.attributeCount).associate { i -> parser.getAttributeName(i).substringAfter(':').lowercase() to parser.getAttributeValue(i) }
                        if (tag == "item" || tag == "entry") {
                            inItem = true; title = ""; link = ""; summary = ""; date = ""; source = ""; images.clear()
                        } else if (inItem) {
                            val type = attrs["type"].orEmpty().lowercase()
                            val mediaUrl = attrs["url"] ?: attrs["href"] ?: attrs["src"]
                            when (tag) {
                                "title" -> title = parser.nextTextSafe().plain()
                                "link" -> {
                                    val href = attrs["href"]
                                    val rel = attrs["rel"]
                                    if (feed.trustRssImages && type.startsWith("image/")) image(href ?: attrs["url"], 100)
                                    if (!href.isNullOrBlank() && (rel == null || rel == "alternate")) link = href else if (href.isNullOrBlank()) link = parser.nextTextSafe().trim()
                                }
                                "description", "summary", "content", "encoded" -> {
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
                                "pubdate", "published", "updated", "date", "issued" -> date = parser.nextTextSafe()
                                "source" -> source = parser.nextTextSafe().plain()
                                else -> if (feed.trustRssImages && (tag.contains("thumbnail") || tag.contains("image") || type.startsWith("image/"))) image(mediaUrl, 50)
                            }
                        }
                    } else if (event == XmlPullParser.END_TAG) {
                        val tag = parser.name.substringAfter(':').lowercase()
                        if (tag == "item" || tag == "entry") {
                            inItem = false
                            val safeLink = link.trim()
                            if (title.isNotBlank() && safeLink.startsWith("http") && date.isNotBlank()) {
                                val best = images.maxByOrNull { it.second }?.first
                                items += NewsStory(title.plain().take(240), summary.plain().take(260), safeLink, best, source.ifBlank { hostName(safeLink) }, feed.topic, date.trim())
                            }
                        }
                    }
                    event = parser.next()
                }
                return items
            }
        } finally { connection.disconnect() }
    }

    private fun extractPublisherImage(articleUrl: String): String? {
        val url = runCatching { URL(articleUrl) }.getOrNull() ?: return null
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 2800; readTimeout = 3200; requestMethod = "GET"; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36 ECHO/1.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val finalUrl = connection.url
            if (finalUrl.host.contains("news.google.com", true)) return null
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readTextLimited(300_000) }
            val meta = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
            val attr = Regex("([\\w:-]+)\\s*=\\s*[\\\"']([^\\\"']*)[\\\"']", RegexOption.IGNORE_CASE)
            val candidates = mutableListOf<Pair<String, Int>>()
            meta.findAll(html).forEach { tag ->
                val a = attr.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[2].replace("&amp;", "&") }
                val name = (a["property"] ?: a["name"] ?: "").lowercase()
                if (name in setOf("og:image", "og:image:secure_url", "twitter:image", "twitter:image:src")) {
                    val raw = a["content"]
                    val resolved = raw?.let { runCatching { URL(finalUrl, it).toString() }.getOrNull() }
                    if (isUsableImage(resolved)) resolved?.let { if (!isBadImage(it)) candidates += it to 100 }
                }
            }
            val linkTags = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
            linkTags.findAll(html).forEach { tag ->
                val a = attr.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                if (a["rel"].equals("image_src", true)) a["href"]?.let { href -> runCatching { URL(finalUrl, href).toString() }.getOrNull()?.let { if (!isBadImage(it)) candidates += it to 75 } }
            }
            extractImages(html, finalUrl).forEach { raw ->
                runCatching { URL(finalUrl, raw).toString() }.getOrNull()?.let { if (!isBadImage(it)) candidates += it to 55 }
            }
            return candidates.distinctBy { it.first }.maxByOrNull { it.second }?.first
        } finally { connection.disconnect() }
    }

    private fun extractImages(html: String, baseUrl: URL? = null): List<String> {
        val regex = Regex("<(?:img|source)[^>]+>", RegexOption.IGNORE_CASE)
        val attr = Regex("""(?:src|data-src|data-original|data-lazy-src)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val srcset = Regex("""srcset=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.findAll(html).mapNotNull { tag ->
            val raw = attr.find(tag.value)?.groupValues?.get(1)?.replace("&amp;", "&")
                ?: srcset.find(tag.value)?.groupValues?.get(1)?.substringBefore(",")?.trim()?.substringBefore(" ")
            raw?.let { value ->
                if (isUsableImage(value)) value
                else baseUrl?.let { base -> runCatching { URL(base, value).toString() }.getOrNull() }
            }
        }.filter { isUsableImage(it) && !isBadImage(it) }.distinct().take(8).toList()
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
