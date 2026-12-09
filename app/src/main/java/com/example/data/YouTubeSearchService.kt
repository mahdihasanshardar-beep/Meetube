package com.example.data

import com.example.model.MediaEntry
import com.example.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class PagedFeedResult(
    val items: List<MediaEntry>,
    val continuationToken: String? = null
)

class YouTubeSearchService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val categoryQueries = mapOf(
        "All" to listOf(
            "trending music tech documentary 4k",
            "new popular science space travel vlog",
            "world news highlights cinema trailer",
            "best acoustic live session gaming review",
            "nature 4k wildlife documentary"
        ),
        "Music" to listOf(
            "official music video hits",
            "top acoustic indie live performance",
            "electronic chillwave mix concert",
            "classical piano symphony orchestra"
        ),
        "Gaming" to listOf(
            "gaming walkthrough gameplay highlights",
            "esports tournament finals best moments",
            "indie game review trailer 4k"
        ),
        "News" to listOf(
            "world news live headlines",
            "international breaking news analysis",
            "science technology news report"
        ),
        "Sports" to listOf(
            "football cricket sports highlights",
            "champions league best goals highlights",
            "international cricket match highlights"
        ),
        "Live" to listOf(
            "lofi hip hop radio live stream",
            "earth from space live nasa cam",
            "jazz coffee shop live radio"
        ),
        "Focus" to listOf(
            "study focus ambient music rain",
            "deep work instrumental pomodoro music",
            "rain on window cozy fireplace ambience"
        )
    )

    suspend fun fetchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        runCatching {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$encoded"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string() ?: return@use emptyList()
                val root = JSONArray(body)
                if (root.length() < 2) return@use emptyList()
                val suggestionsArray = root.getJSONArray(1)
                buildList {
                    for (i in 0 until suggestionsArray.length()) {
                        val item = suggestionsArray.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchVideosPaged(
        query: String,
        categoryHint: String = "All"
    ): PagedFeedResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext PagedFeedResult(emptyList(), null)

        val ytResult = searchViaYouTubeInnertube(trimmed, categoryHint)
        if (ytResult.items.isNotEmpty()) return@withContext ytResult

        val webResult = searchViaYouTubeWeb(trimmed, categoryHint)
        if (webResult.items.isNotEmpty()) return@withContext webResult

        val archiveItems = searchViaInternetArchive(trimmed, categoryHint)
        PagedFeedResult(archiveItems, null)
    }

    suspend fun fetchCategoryFeed(category: String, pageOffset: Int = 0): PagedFeedResult {
        val pool = categoryQueries[category] ?: listOf(category)
        val query = pool[pageOffset.mod(pool.size)]
        return searchVideosPaged(query, categoryHint = category)
    }

    suspend fun resolvePlayableStreamUrl(videoId: String): String? = withContext(Dispatchers.IO) {
        val candidates = listOf(
            fetchStreamFromInnertubePlayer(
                videoId = videoId,
                clientName = "ANDROID",
                clientVersion = "19.29.37",
                userAgentHeader = "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip",
                extraClientFields = mapOf(
                    "osName" to "Android",
                    "osVersion" to "14",
                    "androidSdkVersion" to 34
                )
            ),
            fetchStreamFromInnertubePlayer(
                videoId = videoId,
                clientName = "ANDROID_VR",
                clientVersion = "1.60.19",
                userAgentHeader = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                extraClientFields = mapOf(
                    "deviceMake" to "Oculus",
                    "deviceModel" to "Quest 3",
                    "osName" to "Android",
                    "osVersion" to "12L",
                    "androidSdkVersion" to 32
                )
            )
        )

        for (candidate in candidates) {
            if (!candidate.isNullOrBlank() && probeStreamAccessible(candidate)) {
                return@withContext candidate
            }
        }
        null
    }

    private fun fetchStreamFromInnertubePlayer(
        videoId: String,
        clientName: String,
        clientVersion: String,
        userAgentHeader: String,
        extraClientFields: Map<String, Any>
    ): String? {
        return runCatching {
            val clientJson = JSONObject().apply {
                put("clientName", clientName)
                put("clientVersion", clientVersion)
                put("hl", "en")
                put("gl", "US")
                extraClientFields.forEach { (k, v) -> put(k, v) }
            }
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                put("context", JSONObject().put("client", clientJson))
            }

            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", userAgentHeader)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val json = JSONObject(body)
                val status = json.optJSONObject("playabilityStatus")?.optString("status")
                if (status != "OK") return@use null

                val streamingData = json.optJSONObject("streamingData") ?: return@use null
                val formats = streamingData.optJSONArray("formats") ?: return@use null
                var fallbackUrl: String? = null
                for (i in 0 until formats.length()) {
                    val fmt = formats.optJSONObject(i) ?: continue
                    val directUrl = fmt.optString("url")
                    val mimeType = fmt.optString("mimeType")
                    val width = fmt.optInt("width", 0)
                    val audioChannels = fmt.optInt("audioChannels", 0)
                    if (directUrl.isNotBlank() &&
                        mimeType.startsWith("video/mp4") &&
                        width > 0 &&
                        audioChannels > 0
                    ) {
                        val itag = fmt.optInt("itag", 0)
                        if (itag == 22 || itag == 37) return@use directUrl
                        if (fallbackUrl == null) fallbackUrl = directUrl
                    }
                }
                fallbackUrl
            }
        }.getOrNull()
    }

    private fun probeStreamAccessible(streamUrl: String): Boolean {
        return runCatching {
            val request = Request.Builder()
                .url(streamUrl)
                .header("Range", "bytes=0-1023")
                .build()
            client.newCall(request).execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty()
                (response.code == 200 || response.code == 206) &&
                    contentType.startsWith("video/")
            }
        }.getOrDefault(false)
    }

    suspend fun fetchContinuationPage(
        continuationToken: String,
        categoryHint: String = "All"
    ): PagedFeedResult = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("continuation", continuationToken)
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB")
                            .put("clientVersion", "2.20250101.00.00")
                            .put("hl", "en")
                            .put("gl", "US")
                    )
                )
            }

            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", userAgent)
                .header("Content-Type", "application/json")
                .header("Origin", "https://www.youtube.com")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use PagedFeedResult(emptyList(), null)
                val body = response.body?.string() ?: return@use PagedFeedResult(emptyList(), null)
                parseContinuationJson(JSONObject(body), categoryHint)
            }
        }.getOrDefault(PagedFeedResult(emptyList(), null))
    }

    private fun searchViaYouTubeInnertube(query: String, categoryHint: String): PagedFeedResult {
        return runCatching {
            val payload = JSONObject().apply {
                put("query", query)
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB")
                            .put("clientVersion", "2.20250101.00.00")
                            .put("hl", "en")
                            .put("gl", "US")
                    )
                )
            }

            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", userAgent)
                .header("Content-Type", "application/json")
                .header("Origin", "https://www.youtube.com")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return PagedFeedResult(emptyList(), null)
                val body = response.body?.string() ?: return PagedFeedResult(emptyList(), null)
                parseInnertubeSearchJson(JSONObject(body), categoryHint)
            }
        }.getOrDefault(PagedFeedResult(emptyList(), null))
    }

    private fun searchViaYouTubeWeb(query: String, categoryHint: String): PagedFeedResult {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val request = Request.Builder()
                .url("https://www.youtube.com/results?search_query=$encoded")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return PagedFeedResult(emptyList(), null)
                val html = response.body?.string() ?: return PagedFeedResult(emptyList(), null)
                val marker = "var ytInitialData = "
                val startIdx = html.indexOf(marker)
                if (startIdx == -1) return PagedFeedResult(emptyList(), null)
                val jsonStart = startIdx + marker.length
                val endIdx = html.indexOf(";</script>", jsonStart)
                if (endIdx == -1) return PagedFeedResult(emptyList(), null)
                val jsonStr = html.substring(jsonStart, endIdx)
                parseInnertubeSearchJson(JSONObject(jsonStr), categoryHint)
            }
        }.getOrDefault(PagedFeedResult(emptyList(), null))
    }

    private fun parseInnertubeSearchJson(root: JSONObject, categoryHint: String): PagedFeedResult {
        val sectionList = root
            .optJSONObject("contents")
            ?.optJSONObject("twoColumnSearchResultsRenderer")
            ?.optJSONObject("primaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return PagedFeedResult(emptyList(), null)

        return parseSectionListArray(sectionList, categoryHint)
    }

    private fun parseContinuationJson(root: JSONObject, categoryHint: String): PagedFeedResult {
        val commands = root.optJSONArray("onResponseReceivedCommands")
            ?: return PagedFeedResult(emptyList(), null)
        for (i in 0 until commands.length()) {
            val continuationItems = commands.optJSONObject(i)
                ?.optJSONObject("appendContinuationItemsAction")
                ?.optJSONArray("continuationItems") ?: continue
            return parseSectionListArray(continuationItems, categoryHint)
        }
        return PagedFeedResult(emptyList(), null)
    }

    private fun parseSectionListArray(sectionList: JSONArray, categoryHint: String): PagedFeedResult {
        val results = mutableListOf<MediaEntry>()
        var nextToken: String? = null

        for (i in 0 until sectionList.length()) {
            val sectionObj = sectionList.optJSONObject(i) ?: continue

            val contToken = sectionObj
                .optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token")
                ?.takeIf { it.isNotBlank() }
            if (contToken != null) {
                nextToken = contToken
            }

            val itemSection = sectionObj
                .optJSONObject("itemSectionRenderer")
                ?.optJSONArray("contents") ?: continue

            for (j in 0 until itemSection.length()) {
                val entryObj = itemSection.optJSONObject(j) ?: continue
                entryObj.optJSONObject("videoRenderer")?.let { vr ->
                    parseVideoRenderer(vr, categoryHint)?.let { results.add(it) }
                }
                val shelfItems = entryObj
                    .optJSONObject("shelfRenderer")
                    ?.optJSONObject("content")
                    ?.optJSONObject("verticalListRenderer")
                    ?.optJSONArray("items")
                if (shelfItems != null) {
                    for (k in 0 until shelfItems.length()) {
                        val vr = shelfItems.optJSONObject(k)?.optJSONObject("videoRenderer") ?: continue
                        parseVideoRenderer(vr, categoryHint)?.let { results.add(it) }
                    }
                }
            }
        }
        return PagedFeedResult(results, nextToken)
    }

    private fun parseVideoRenderer(videoRenderer: JSONObject, categoryHint: String): MediaEntry? {
        val videoId = videoRenderer.optString("videoId").trim()
        if (videoId.isEmpty()) return null

        val title = extractRunsText(videoRenderer.optJSONObject("title"))
        if (title.isEmpty()) return null

        val channelName = extractRunsText(videoRenderer.optJSONObject("ownerText"))
            .ifEmpty { extractRunsText(videoRenderer.optJSONObject("longBylineText")) }
            .ifEmpty { "YouTube Creator" }

        val channelHandle = "@" + channelName.replace(Regex("[^a-zA-Z0-9]"), "")
        val durationLabel = videoRenderer.optJSONObject("lengthText")
            ?.optString("simpleText")
            ?.ifEmpty { "LIVE" }
            ?: "LIVE"

        val viewsLabel = videoRenderer.optJSONObject("shortViewCountText")
            ?.optString("simpleText")
            ?.ifEmpty { extractRunsText(videoRenderer.optJSONObject("shortViewCountText")) }
            ?.ifEmpty { "Streaming" }
            ?: "Streaming"

        val publishedLabel = videoRenderer.optJSONObject("publishedTimeText")
            ?.optString("simpleText")
            ?.ifEmpty { "Recent" }
            ?: "Recent"

        val thumbArray = videoRenderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumbnailUrl = thumbArray?.let { arr ->
            if (arr.length() > 0) arr.getJSONObject(arr.length() - 1).optString("url") else null
        } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val avatarUrl = videoRenderer
            .optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { arr -> if (arr.length() > 0) arr.getJSONObject(0).optString("url") else null }

        val mediaType = when {
            categoryHint == "Music" || title.contains("music", true) || title.contains("song", true) ->
                MediaType.MUSIC
            categoryHint == "Focus" || title.contains("lofi", true) || title.contains("study", true) ->
                MediaType.FOCUS
            else -> MediaType.VIDEO
        }

        return MediaEntry(
            id = "yt_$videoId",
            title = title,
            channelName = channelName,
            channelHandle = channelHandle,
            category = categoryHint,
            mediaType = mediaType,
            streamUrl = "https://www.youtube.com/watch?v=$videoId",
            youtubeVideoId = videoId,
            thumbnailUrl = thumbnailUrl,
            channelAvatarUrl = avatarUrl,
            durationLabel = durationLabel,
            durationSeconds = parseDurationToSeconds(durationLabel),
            viewsLabel = viewsLabel,
            publishedLabel = publishedLabel,
            description = "Streaming from $channelName on MeeTube."
        )
    }

    private fun searchViaInternetArchive(query: String, categoryHint: String): List<MediaEntry> {
        return runCatching {
            val encoded = URLEncoder.encode("$query AND mediatype:(movies OR audio)", "UTF-8")
            val url =
                "https://archive.org/advancedsearch.php?q=$encoded&fl[]=identifier,title,creator,mediatype,downloads&sort[]=downloads+desc&rows=15&output=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val docs = JSONObject(body)
                    .optJSONObject("response")
                    ?.optJSONArray("docs") ?: return emptyList()

                buildList {
                    for (i in 0 until docs.length()) {
                        val doc = docs.optJSONObject(i) ?: continue
                        val identifier = doc.optString("identifier").trim()
                        val title = doc.optString("title").trim()
                        if (identifier.isEmpty() || title.isEmpty()) continue
                        val creator = doc.optString("creator").ifBlank { "Internet Archive" }
                        val isAudio = doc.optString("mediatype") == "audio"
                        val downloadsCount = doc.optLong("downloads", 0L)

                        add(
                            MediaEntry(
                                id = "ia_$identifier",
                                title = title,
                                channelName = creator,
                                channelHandle = "@" + creator.replace(Regex("[^a-zA-Z0-9]"), ""),
                                category = categoryHint,
                                mediaType = if (isAudio) MediaType.MUSIC else MediaType.VIDEO,
                                streamUrl = "https://archive.org/download/$identifier/$identifier.mp4",
                                thumbnailUrl = "https://archive.org/services/img/$identifier",
                                durationLabel = if (isAudio) "Audio" else "Video",
                                durationSeconds = 120L,
                                viewsLabel = "${downloadsCount} plays",
                                publishedLabel = "Open Archive",
                                description = "Open-access media from $creator."
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun extractRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotEmpty()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text") ?: "")
            }
        }.trim()
    }

    private fun parseDurationToSeconds(label: String): Long {
        val parts = label.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 120L
        }
    }
}
