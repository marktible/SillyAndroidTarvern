package com.sillyandroid.tavern.api

import com.sillyandroid.tavern.data.AppJson
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.CustomCatalogServer
import com.sillyandroid.tavern.data.GenerationPreset
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.Images
import com.sillyandroid.tavern.data.ImportedCard
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Png
import com.sillyandroid.tavern.data.PromptIds
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.arr
import com.sillyandroid.tavern.data.bool
import com.sillyandroid.tavern.data.defaultPromptOrder
import com.sillyandroid.tavern.data.int
import com.sillyandroid.tavern.data.num
import com.sillyandroid.tavern.data.obj
import com.sillyandroid.tavern.data.str
import com.sillyandroid.tavern.data.strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

enum class OnlineNamespace(val apiValue: String, val label: String) {
    CHARACTERS("characters", "Characters"),
    LOREBOOKS("lorebooks", "Lorebooks"),
    PRESETS("presets", "Presets"),
}

enum class OnlineSort(val apiValue: String, val label: String) {
    TRENDING("trending", "Trending"),
    DOWNLOADS("download_count", "Popular"),
    STARS("star_count", "Most Starred"),
    NEWEST("created_at", "Newest"),
    RATING("rating", "Top Rated"),
    TOKENS("n_tokens", "Most Detailed"),
}

enum class BuiltinServer(
    val id: String,
    val label: String,
    val badge: String,
    val supportedNamespaces: Set<OnlineNamespace>,
) {
    ALL("all", "All Sources", "All", setOf(OnlineNamespace.CHARACTERS, OnlineNamespace.LOREBOOKS, OnlineNamespace.PRESETS)),
    CHUB("chub", "Chub.ai", "Chub", setOf(OnlineNamespace.CHARACTERS, OnlineNamespace.LOREBOOKS, OnlineNamespace.PRESETS)),
    WYVERN("wyvern", "WyvernChat", "Wyvern", setOf(OnlineNamespace.CHARACTERS, OnlineNamespace.LOREBOOKS)),
    PYGMALION("pygmalion", "Pygmalion", "Pygmalion", setOf(OnlineNamespace.CHARACTERS)),
    RISU("risu", "RisuRealm", "Risu", setOf(OnlineNamespace.CHARACTERS)),
    ST_OFFICIAL("st_official", "SillyTavern", "ST", setOf(OnlineNamespace.PRESETS)),
    ;

    val supportsLorebooks: Boolean get() = OnlineNamespace.LOREBOOKS in supportedNamespaces
    fun supports(ns: OnlineNamespace): Boolean = ns in supportedNamespaces
}

data class OnlineSearchOptions(
    val query: String = "",
    val namespace: OnlineNamespace = OnlineNamespace.CHARACTERS,
    val sort: OnlineSort = OnlineSort.TRENDING,
    val nsfw: Boolean = false,
    val includeTags: List<String> = emptyList(),
    val excludeTags: List<String> = emptyList(),
    val minTokens: Int = 0,
    val maxTokens: Int = 0,
    val page: Int = 1,
)

data class OnlineSearchResult(
    val items: List<OnlineItem>,
    val warnings: List<String> = emptyList(),
    val hasMore: Boolean = false,
)

data class OnlineItem(
    val id: String,
    val sourceId: String,
    val sourceLabel: String = "",
    val fullPath: String,
    val name: String,
    val creator: String,
    val tagline: String,
    val description: String,
    val avatarUrl: String,
    val topics: List<String>,
    val starCount: Int,
    val tokens: Int,
    val rating: Double,
    val namespace: OnlineNamespace,
    /** Optional preloaded JSON payload (e.g. Wyvern search already returns full card/lorebook!). */
    val rawPayload: JsonObject? = null,
    /** Direct download URL for custom server manifests or GitHub presets. */
    val downloadUrl: String? = null,
)

sealed class OnlineImportResult {
    data class Card(val imported: ImportedCard) : OnlineImportResult()
    data class Book(val lorebook: Lorebook) : OnlineImportResult()
    data class Preset(val preset: GenerationPreset) : OnlineImportResult()
}

/**
 * Multi-server online browser & URL importer:
 * - Unified "All Sources" parallel search across Chub.ai, WyvernChat, Pygmalion.chat, RisuRealm, and SillyTavern Official
 * - Chub.ai (characters, lorebooks, presets — with automatic gateway failover)
 * - WyvernChat (characters & lorebooks)
 * - Pygmalion.chat (characters via Galatea PublicCharacterService)
 * - RisuRealm (characters via dynamic CharX/PNG streaming endpoint — fixes HTTP 403!)
 * - SillyTavern Official GitHub presets
 * - Custom user-added servers (Chub-compatible, Wyvern-compatible, or JSON catalog feeds)
 * - Direct URL imports: Chub, Wyvern, Pygmalion, RisuRealm, Perchance, AICharacterCards, JanitorAI/JannyAI, GitHub, and any direct .png/.charx/.json
 */
class OnlineImporter(private val cacheDir: File? = null) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val browserUa = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
    private val jsonType = "application/json".toMediaType()

    /* ------------------------------------------------------------------ Multi-server search */

    suspend fun searchCatalog(
        serverId: String,
        customServers: List<CustomCatalogServer>,
        options: OnlineSearchOptions,
    ): OnlineSearchResult {
        if (serverId == BuiltinServer.ALL.id) {
            return searchAllServers(options)
        }
        val items = searchSingleServer(serverId, customServers, options)
        val filtered = applyClientSideFilters(items, options)
        val isStaticFeed = customServers.firstOrNull { it.id == serverId }?.url?.endsWith(".json", true) == true ||
            serverId == BuiltinServer.ST_OFFICIAL.id
        return OnlineSearchResult(
            items = filtered,
            hasMore = !isStaticFeed && items.size >= 14,
        )
    }

    /** Backwards-compatible convenience overload. */
    suspend fun search(
        serverId: String,
        customServers: List<CustomCatalogServer>,
        query: String,
        namespace: OnlineNamespace,
        sort: OnlineSort = OnlineSort.TRENDING,
        nsfw: Boolean = false,
        page: Int = 1,
    ): List<OnlineItem> = searchCatalog(
        serverId = serverId,
        customServers = customServers,
        options = OnlineSearchOptions(query = query, namespace = namespace, sort = sort, nsfw = nsfw, page = page),
    ).items

    private suspend fun searchAllServers(options: OnlineSearchOptions): OnlineSearchResult = coroutineScope {
        val targets = BuiltinServer.entries.filter { it != BuiltinServer.ALL && it.supports(options.namespace) }
        val perServerLimit = if (targets.size >= 3) 12 else 18
        val jobs = targets.map { srv ->
            async {
                srv to runCatching { searchSingleServer(srv.id, emptyList(), options, limit = perServerLimit) }
            }
        }
        val results = jobs.awaitAll()
        val warnings = mutableListOf<String>()
        val buckets = mutableListOf<List<OnlineItem>>()
        var anyFull = false

        for ((srv, res) in results) {
            res.onSuccess { list ->
                if (list.size >= perServerLimit - 2 && srv != BuiltinServer.ST_OFFICIAL) anyFull = true
                val filtered = applyClientSideFilters(list, options)
                if (filtered.isNotEmpty()) buckets += filtered
            }.onFailure {
                warnings += "${srv.label} unavailable"
            }
        }

        if (buckets.isEmpty() && warnings.isNotEmpty()) {
            throw IOException("All servers failed (${warnings.joinToString(", ")})")
        }

        // Round-robin interleave so every server's top hits appear near the top!
        val merged = mutableListOf<OnlineItem>()
        val maxLen = buckets.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (b in buckets) {
                if (i < b.size) merged += b[i]
            }
        }
        OnlineSearchResult(
            items = merged.distinctBy { it.fullPath },
            warnings = warnings,
            hasMore = anyFull,
        )
    }

    private suspend fun searchSingleServer(
        serverId: String,
        customServers: List<CustomCatalogServer>,
        options: OnlineSearchOptions,
        limit: Int = 24,
    ): List<OnlineItem> = when (serverId) {
        BuiltinServer.CHUB.id -> searchChubWithFailover(serverId, BuiltinServer.CHUB.badge, options, limit)
        BuiltinServer.WYVERN.id -> {
            if (!BuiltinServer.WYVERN.supports(options.namespace)) emptyList()
            else searchWyvern("https://api.wyvern.chat", serverId, BuiltinServer.WYVERN.badge, options, limit)
        }
        BuiltinServer.PYGMALION.id -> {
            if (!BuiltinServer.PYGMALION.supports(options.namespace)) emptyList()
            else searchPygmalion(options, limit)
        }
        BuiltinServer.RISU.id -> {
            if (!BuiltinServer.RISU.supports(options.namespace)) emptyList()
            else searchRisu(options)
        }
        BuiltinServer.ST_OFFICIAL.id -> {
            if (!BuiltinServer.ST_OFFICIAL.supports(options.namespace)) emptyList()
            else searchSillyTavernOfficialPresets(options)
        }
        else -> {
            val custom = customServers.firstOrNull { it.id == serverId }
                ?: throw IOException("Server not found")
            searchCustomServer(custom, options, limit)
        }
    }

    private fun applyClientSideFilters(items: List<OnlineItem>, options: OnlineSearchOptions): List<OnlineItem> {
        val excl = options.excludeTags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val incl = options.includeTags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return items.filter { item ->
            val tagsLower = item.topics.map { it.lowercase() }
            val textBlob = "${item.name} ${item.tagline} ${item.description} ${tagsLower.joinToString(" ")}".lowercase()
            val passExcl = excl.none { ex -> tagsLower.any { it.contains(ex) } || textBlob.contains(ex) }
            val passIncl = if (incl.isEmpty() || item.sourceId == BuiltinServer.CHUB.id) true
            else incl.any { tag -> tagsLower.any { it.contains(tag) } || textBlob.contains(tag) }
            val passMinTok = options.minTokens <= 0 || item.tokens <= 0 || item.tokens >= options.minTokens
            val passMaxTok = options.maxTokens <= 0 || item.tokens <= 0 || item.tokens <= options.maxTokens
            passExcl && passIncl && passMinTok && passMaxTok
        }
    }

    suspend fun downloadItem(item: OnlineItem): OnlineImportResult = when (item.sourceId) {
        BuiltinServer.CHUB.id -> when (item.namespace) {
            OnlineNamespace.LOREBOOKS -> downloadChubLorebook(item.fullPath)
            OnlineNamespace.PRESETS -> downloadChubPreset(item.fullPath)
            OnlineNamespace.CHARACTERS -> downloadChubCharacter(item.fullPath)
        }
        BuiltinServer.WYVERN.id -> downloadWyvernItem(item)
        BuiltinServer.PYGMALION.id -> downloadPygmalionCharacter(item.id)
        BuiltinServer.RISU.id -> downloadRisuCharacter(item.id, item.avatarUrl)
        BuiltinServer.ST_OFFICIAL.id -> {
            val url = item.downloadUrl ?: throw IOException("Missing preset download URL")
            downloadDirectUrl(url)
        }
        else -> {
            when {
                !item.downloadUrl.isNullOrBlank() -> importFromUrl(item.downloadUrl)
                item.rawPayload != null -> parseInlinePayload(item.rawPayload, item.name, item.avatarUrl, item.namespace)
                else -> when (item.namespace) {
                    OnlineNamespace.LOREBOOKS -> downloadChubLorebook(item.fullPath)
                    OnlineNamespace.PRESETS -> downloadChubPreset(item.fullPath)
                    OnlineNamespace.CHARACTERS -> downloadChubCharacter(item.fullPath)
                }
            }
        }
    }

    /* ------------------------------------------------------------------ Chub.ai (with gateway failover) */

    private suspend fun searchChubWithFailover(
        sourceId: String,
        badge: String,
        options: OnlineSearchOptions,
        limit: Int,
    ): List<OnlineItem> = runCatching {
        searchChub("https://api.chub.ai", sourceId, badge, options, limit)
    }.recoverCatching {
        searchChub("https://gateway.chub.ai", sourceId, badge, options, limit)
    }.getOrThrow()

    private suspend fun searchChub(
        apiBase: String,
        sourceId: String,
        badge: String,
        options: OnlineSearchOptions,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val base = apiBase.trimEnd('/')
        val b = "$base/search".toHttpUrl().newBuilder()
            .addQueryParameter("search", options.query.trim())
            .addQueryParameter("first", limit.toString())
            .addQueryParameter("page", options.page.toString())
            .addQueryParameter("namespace", options.namespace.apiValue)
            .addQueryParameter("sort", options.sort.apiValue)
            .addQueryParameter("nsfw", options.nsfw.toString())
            .addQueryParameter("nsfl", "false")
        if (options.includeTags.isNotEmpty()) {
            b.addQueryParameter("topics", options.includeTags.joinToString(","))
        }
        if (options.excludeTags.isNotEmpty()) {
            b.addQueryParameter("excludetopics", options.excludeTags.joinToString(","))
        }
        if (options.minTokens > 0) {
            b.addQueryParameter("min_tokens", options.minTokens.toString())
        }
        if (options.maxTokens > 0) {
            b.addQueryParameter("max_tokens", options.maxTokens.toString())
        }

        val body = getJsonText(b.build().toString())
        val root = AppJson.parseToJsonElement(body).jsonObject
        val nodes = root.obj("data")?.arr("nodes") ?: root.arr("nodes") ?: return@withContext emptyList()
        nodes.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val fullPath = o.str("fullPath") ?: return@mapNotNull null
            val creator = fullPath
                .removePrefix("lorebooks/")
                .removePrefix("presets/")
                .substringBefore('/', "")
            OnlineItem(
                id = (o["id"] as? JsonPrimitive)?.content ?: fullPath,
                sourceId = sourceId,
                sourceLabel = badge,
                fullPath = fullPath,
                name = cleanText(o.str("name") ?: fullPath.substringAfterLast('/')),
                creator = creator,
                tagline = cleanText(o.str("tagline") ?: ""),
                description = cleanText(o.str("description") ?: ""),
                avatarUrl = o.str("avatar_url") ?: o.str("max_res_url") ?: "",
                topics = o.arr("topics")?.strings() ?: emptyList(),
                starCount = o.int("starCount") ?: 0,
                tokens = o.int("nTokens") ?: 0,
                rating = o.num("rating") ?: 0.0,
                namespace = options.namespace,
            )
        }
    }

    /* ------------------------------------------------------------------ WyvernChat */

    private suspend fun searchWyvern(
        apiBase: String,
        sourceId: String,
        badge: String,
        options: OnlineSearchOptions,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val base = apiBase.trimEnd('/')
        val endpoint = if (options.namespace == OnlineNamespace.LOREBOOKS) "lorebooks" else "characters"
        val wyvernSort = when (options.sort) {
            OnlineSort.NEWEST -> "created_at"
            OnlineSort.DOWNLOADS -> "messages"
            OnlineSort.TRENDING, OnlineSort.STARS, OnlineSort.RATING, OnlineSort.TOKENS -> "votes"
        }
        val b = "$base/exploreSearch/$endpoint".toHttpUrl().newBuilder()
            .addQueryParameter("page", options.page.toString())
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("sort", wyvernSort)
        if (options.query.isNotBlank()) b.addQueryParameter("search", options.query.trim())
        if (options.includeTags.isNotEmpty()) b.addQueryParameter("tags", options.includeTags.joinToString(","))
        if (!options.nsfw) b.addQueryParameter("rating", "none")

        val body = getJsonText(b.build().toString())
        val root = AppJson.parseToJsonElement(body).jsonObject
        val results = root.arr("results") ?: return@withContext emptyList()

        results.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: o.str("_id") ?: return@mapNotNull null
            val creatorObj = o.obj("creator")
            val creatorName = creatorObj?.str("displayName") ?: creatorObj?.str("vanityUrl") ?: creatorObj?.str("uid")?.take(8) ?: ""
            val avatar = o.str("avatar") ?: o.str("photoURL") ?: ""
            val stats = o.obj("entity_statistics")
            val likes = o.int("likes") ?: stats?.int("likes") ?: o.int("votes") ?: 0
            val tokens = o.int("token_count") ?: o.arr("entries")?.size ?: 0
            OnlineItem(
                id = id,
                sourceId = sourceId,
                sourceLabel = badge,
                fullPath = "wyvern:$endpoint:$id",
                name = cleanText(o.str("name") ?: "Untitled"),
                creator = creatorName,
                tagline = cleanText(o.str("tagline") ?: ""),
                description = cleanText(o.str("description") ?: o.str("creator_notes") ?: ""),
                avatarUrl = avatar,
                topics = o.arr("tags")?.strings() ?: emptyList(),
                starCount = likes,
                tokens = tokens,
                rating = 0.0,
                namespace = options.namespace,
                rawPayload = o,
            )
        }
    }

    private suspend fun downloadWyvernItem(item: OnlineItem): OnlineImportResult = withContext(Dispatchers.IO) {
        val o = item.rawPayload ?: throw IOException("Missing Wyvern item payload")
        if (item.namespace == OnlineNamespace.LOREBOOKS) {
            val entries = o.arr("entries").orEmpty().mapIndexedNotNull { idx, el ->
                val eo = el as? JsonObject ?: return@mapIndexedNotNull null
                val content = eo.str("content").orEmpty()
                if (content.isBlank()) return@mapIndexedNotNull null
                val pos = when (eo.str("position")) {
                    "after_char" -> WiPosition.AFTER_CHAR
                    "at_depth" -> WiPosition.AT_DEPTH
                    else -> WiPosition.BEFORE_CHAR
                }
                WorldEntry(
                    uid = idx,
                    comment = eo.str("comment") ?: eo.str("name") ?: "Entry ${idx + 1}",
                    key = eo.arr("keys")?.strings() ?: emptyList(),
                    keysecondary = eo.arr("secondary_keys")?.strings() ?: emptyList(),
                    content = content,
                    constant = eo.bool("constant") ?: false,
                    disable = !(eo.bool("enabled") ?: true),
                    order = eo.int("priority") ?: eo.int("insertion_order") ?: 100,
                    position = pos,
                    caseSensitive = eo.bool("case_sensitive"),
                    matchWholeWords = eo.bool("whole_words_only"),
                )
            }
            return@withContext OnlineImportResult.Book(
                Lorebook(
                    name = o.str("name") ?: item.name,
                    description = o.str("description") ?: "",
                    entries = entries,
                )
            )
        }

        val ch = Character(
            name = o.str("name") ?: item.name,
            description = o.str("description") ?: "",
            personality = o.str("personality") ?: "",
            scenario = o.str("scenario") ?: "",
            firstMes = o.str("first_mes") ?: "",
            mesExample = o.str("mes_example") ?: "",
            alternateGreetings = o.arr("alternate_greetings")?.strings() ?: emptyList(),
            systemPrompt = o.str("pre_history_instructions") ?: "",
            postHistoryInstructions = o.str("post_history_instructions") ?: "",
            creatorNotes = o.str("creator_notes") ?: o.str("tagline") ?: "",
            creator = item.creator,
            tags = o.arr("tags")?.strings() ?: emptyList(),
        )
        val avatarPng = item.avatarUrl.takeIf { it.startsWith("http") }?.let { url ->
            runCatching { getBytes(url) }.getOrNull()?.let { if (Png.isPng(it)) it else Images.toPng(it) }
        }
        OnlineImportResult.Card(ImportedCard(ch, avatarPng, null))
    }

    /* ------------------------------------------------------------------ Pygmalion.chat */

    private suspend fun searchPygmalion(
        options: OnlineSearchOptions,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val orderBy = when (options.sort) {
            OnlineSort.NEWEST -> "created_at"
            OnlineSort.DOWNLOADS -> "downloads"
            OnlineSort.STARS, OnlineSort.RATING -> "stars"
            OnlineSort.TOKENS -> "token_count"
            OnlineSort.TRENDING -> "views"
        }
        val combinedQuery = buildString {
            append(options.query.trim())
            if (options.includeTags.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                append(options.includeTags.joinToString(" "))
            }
        }
        val payload = buildJsonObject {
            put("pageSize", limit)
            put("page", options.page)
            put("orderBy", orderBy)
            put("includeSensitive", options.nsfw)
            if (combinedQuery.isNotBlank()) put("query", combinedQuery)
        }
        val req = Request.Builder()
            .url("https://server.pygmalion.chat/galatea.v1.PublicCharacterService/CharacterSearch")
            .header("User-Agent", browserUa)
            .header("Accept", "application/json")
            .post(AppJson.encodeToString(JsonObject.serializer(), payload).toRequestBody(jsonType))
            .build()

        val body = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Pygmalion search failed (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }
        val root = AppJson.parseToJsonElement(body).jsonObject
        val chars = root.arr("characters") ?: return@withContext emptyList()
        chars.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val name = o.str("displayName") ?: return@mapNotNull null
            val owner = o.obj("owner")
            val creator = owner?.str("displayName")?.ifBlank { null } ?: owner?.str("username") ?: ""
            OnlineItem(
                id = id,
                sourceId = BuiltinServer.PYGMALION.id,
                sourceLabel = BuiltinServer.PYGMALION.badge,
                fullPath = "pygmalion:$id",
                name = cleanText(name),
                creator = creator,
                tagline = cleanText(o.str("source") ?: ""),
                description = cleanText(o.str("description") ?: ""),
                avatarUrl = o.str("avatarUrl") ?: "",
                topics = o.arr("tags")?.strings() ?: emptyList(),
                starCount = o.int("stars") ?: o.int("downloads") ?: o.int("views") ?: 0,
                tokens = o.int("personalityTokenCount") ?: 0,
                rating = 0.0,
                namespace = OnlineNamespace.CHARACTERS,
            )
        }
    }

    /* ------------------------------------------------------------------ RisuRealm */

    private suspend fun searchRisu(options: OnlineSearchOptions): List<OnlineItem> = withContext(Dispatchers.IO) {
        val sortParam = when (options.sort) {
            OnlineSort.NEWEST -> "latest"
            OnlineSort.DOWNLOADS, OnlineSort.STARS -> "download"
            OnlineSort.TRENDING, OnlineSort.RATING, OnlineSort.TOKENS -> "recommended"
        }
        val combinedQuery = buildString {
            append(options.query.trim())
            if (options.includeTags.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                append(options.includeTags.joinToString(" "))
            }
        }
        val b = "https://realm.risuai.net/__data.json".toHttpUrl().newBuilder()
            .addQueryParameter("page", options.page.toString())
        if (combinedQuery.isNotBlank()) b.addQueryParameter("q", combinedQuery)
        if (sortParam.isNotEmpty()) b.addQueryParameter("sort", sortParam)
        if (options.nsfw) b.addQueryParameter("nsfw", "true")

        val body = getJsonText(b.build().toString())
        val root = AppJson.parseToJsonElement(body).jsonObject
        val nodes = root.arr("nodes") ?: return@withContext emptyList()
        val dataArr = nodes.mapNotNull { it as? JsonObject }.firstNotNullOfOrNull { it.arr("data") }
            ?: return@withContext emptyList()
        val firstObj = dataArr.firstOrNull() as? JsonObject ?: return@withContext emptyList()
        val cardsIdx = (firstObj["cards"] as? JsonPrimitive)?.intOrNull ?: return@withContext emptyList()
        val cardIndices = dataArr.getOrNull(cardsIdx) as? JsonArray ?: return@withContext emptyList()

        fun resolveStr(el: JsonElement?): String {
            val p = el as? JsonPrimitive ?: return ""
            val idx = p.intOrNull
            if (idx != null && idx in 0 until dataArr.size) {
                return (dataArr[idx] as? JsonPrimitive)?.contentOrNull ?: ""
            }
            return p.contentOrNull ?: ""
        }

        fun resolveStrList(el: JsonElement?): List<String> {
            val idx = (el as? JsonPrimitive)?.intOrNull ?: return emptyList()
            val arr = dataArr.getOrNull(idx) as? JsonArray ?: return emptyList()
            return arr.mapNotNull { resolveStr(it).takeIf { s -> s.isNotBlank() } }
        }

        cardIndices.mapNotNull { ref ->
            val cIdx = (ref as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val co = dataArr.getOrNull(cIdx) as? JsonObject ?: return@mapNotNull null
            val id = resolveStr(co["id"])
            val name = resolveStr(co["name"])
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val imgHash = resolveStr(co["img"])
            val dlStr = resolveStr(co["download"])
            val dlNum = parseShortCount(dlStr)
            OnlineItem(
                id = id,
                sourceId = BuiltinServer.RISU.id,
                sourceLabel = BuiltinServer.RISU.badge,
                fullPath = "risu:$id",
                name = cleanText(name),
                creator = resolveStr(co["authorname"]),
                tagline = "",
                description = cleanText(resolveStr(co["desc"])),
                avatarUrl = if (imgHash.isNotBlank()) "https://sv.risuai.xyz/resource/$imgHash" else "",
                topics = resolveStrList(co["tags"]),
                starCount = dlNum,
                tokens = 0,
                rating = 0.0,
                namespace = OnlineNamespace.CHARACTERS,
            )
        }
    }

    private fun parseShortCount(s: String): Int {
        val clean = s.trim().lowercase()
        return when {
            clean.endsWith("k") -> ((clean.dropLast(1).toDoubleOrNull() ?: 0.0) * 1000).toInt()
            clean.endsWith("m") -> ((clean.dropLast(1).toDoubleOrNull() ?: 0.0) * 1_000_000).toInt()
            else -> clean.toIntOrNull() ?: 0
        }
    }

    /* ------------------------------------------------------------------ SillyTavern Official Presets */

    private suspend fun searchSillyTavernOfficialPresets(options: OnlineSearchOptions): List<OnlineItem> = withContext(Dispatchers.IO) {
        val q = options.query.trim().lowercase()
        val body = getJsonText("https://api.github.com/repos/SillyTavern/SillyTavern/contents/default/content/presets/openai")
        val arr = AppJson.parseToJsonElement(body) as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val fileName = o.str("name") ?: return@mapNotNull null
            if (!fileName.endsWith(".json", ignoreCase = true)) return@mapNotNull null
            val title = fileName.removeSuffix(".json").replace('_', ' ')
            if (q.isNotEmpty() && !title.lowercase().contains(q)) return@mapNotNull null
            val dl = o.str("download_url") ?: return@mapNotNull null
            OnlineItem(
                id = fileName,
                sourceId = BuiltinServer.ST_OFFICIAL.id,
                sourceLabel = BuiltinServer.ST_OFFICIAL.badge,
                fullPath = "st_official:preset:$fileName",
                name = "$title (SillyTavern Official)",
                creator = "SillyTavern",
                tagline = "Official OpenAI / Chat Completion preset",
                description = "Directly fetched from the official SillyTavern GitHub repository.",
                avatarUrl = "",
                topics = listOf("official", "preset", "sillytavern"),
                starCount = 0,
                tokens = 0,
                rating = 0.0,
                namespace = OnlineNamespace.PRESETS,
                downloadUrl = dl,
            )
        }
    }

    /* ------------------------------------------------------------------ Custom Catalog Server */

    private suspend fun searchCustomServer(
        server: CustomCatalogServer,
        options: OnlineSearchOptions,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val url = normalizeGithubUrl(server.url.trim())
        if (url.endsWith(".json", ignoreCase = true)) {
            val body = getJsonText(url)
            val el = AppJson.parseToJsonElement(body)
            val arr = when (el) {
                is JsonArray -> el
                is JsonObject -> el.arr("items") ?: el.arr("results") ?: el.arr("nodes") ?: el.obj("data")?.arr("nodes")
                    ?: JsonArray(listOf(el))
                else -> JsonArray(emptyList())
            }
            val q = options.query.trim().lowercase()
            return@withContext arr.mapIndexedNotNull { idx, item ->
                val o = item as? JsonObject ?: return@mapIndexedNotNull null
                val dataObj = o.obj("data") ?: o
                val name = cleanText(dataObj.str("name") ?: o.str("title") ?: "Item ${idx + 1}")
                val desc = cleanText(dataObj.str("description") ?: o.str("tagline") ?: "")
                if (q.isNotEmpty() && !name.lowercase().contains(q) && !desc.lowercase().contains(q)) return@mapIndexedNotNull null
                OnlineItem(
                    id = o.str("id") ?: "${server.id}_$idx",
                    sourceId = server.id,
                    sourceLabel = server.name.ifBlank { "Custom" },
                    fullPath = "${server.id}:$idx",
                    name = name,
                    creator = dataObj.str("creator") ?: server.name,
                    tagline = cleanText(o.str("tagline") ?: ""),
                    description = desc,
                    avatarUrl = o.str("avatar_url") ?: o.str("avatar") ?: o.str("image") ?: "",
                    topics = dataObj.arr("tags")?.strings() ?: o.arr("topics")?.strings() ?: emptyList(),
                    starCount = o.int("starCount") ?: o.int("likes") ?: 0,
                    tokens = o.int("nTokens") ?: 0,
                    rating = 0.0,
                    namespace = options.namespace,
                    rawPayload = o,
                    downloadUrl = o.str("download_url") ?: o.str("url"),
                )
            }
        }
        runCatching { searchChub(url, server.id, server.name.ifBlank { "Custom" }, options, limit) }
            .recoverCatching { searchWyvern(url, server.id, server.name.ifBlank { "Custom" }, options, limit) }
            .getOrThrow()
    }

    private suspend fun parseInlinePayload(
        o: JsonObject,
        fallbackName: String,
        avatarUrl: String,
        namespace: OnlineNamespace,
    ): OnlineImportResult = withContext(Dispatchers.IO) {
        val raw = AppJson.encodeToString(JsonObject.serializer(), o)
        when {
            CardIO.isPresetJson(o) || namespace == OnlineNamespace.PRESETS -> OnlineImportResult.Preset(CardIO.importPreset(raw, fallbackName))
            CardIO.isLorebookJson(o) || namespace == OnlineNamespace.LOREBOOKS -> OnlineImportResult.Book(CardIO.importLorebook(raw, fallbackName))
            else -> {
                val (c, book) = CardIO.parseCardJson(raw)
                val avatarPng = avatarUrl.takeIf { it.startsWith("http") }?.let { url ->
                    runCatching { getBytes(url) }.getOrNull()?.let { if (Png.isPng(it)) it else Images.toPng(it) }
                }
                OnlineImportResult.Card(ImportedCard(c.copy(name = c.name.ifBlank { fallbackName }), avatarPng, book))
            }
        }
    }

    /* ------------------------------------------------------------------ Unified URL import */

    suspend fun importFromUrl(rawInput: String): OnlineImportResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Enter a URL or path" }

        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            val chub = parseChubPath(trimmed)
                ?: throw IllegalArgumentException("Enter a valid https:// URL or Chub path (creator/name)")
            return@withContext when (chub.second) {
                OnlineNamespace.LOREBOOKS -> downloadChubLorebook(chub.first)
                OnlineNamespace.PRESETS -> downloadChubPreset(chub.first)
                OnlineNamespace.CHARACTERS -> downloadChubCharacter(chub.first)
            }
        }

        val normalizedUrl = normalizeGithubUrl(trimmed)
        val host = runCatching { URI(normalizedUrl).host?.lowercase().orEmpty() }.getOrDefault("")

        when {
            host.contains("chub.ai") || host.contains("characterhub.org") -> {
                val parsed = parseChubPath(normalizedUrl) ?: throw IllegalArgumentException("Unrecognized Chub URL")
                when (parsed.second) {
                    OnlineNamespace.LOREBOOKS -> downloadChubLorebook(parsed.first)
                    OnlineNamespace.PRESETS -> downloadChubPreset(parsed.first)
                    OnlineNamespace.CHARACTERS -> downloadChubCharacter(parsed.first)
                }
            }
            host.contains("pygmalion.chat") -> {
                val uuid = extractUuid(normalizedUrl) ?: throw IllegalArgumentException("Could not find character ID in Pygmalion URL")
                downloadPygmalionCharacter(uuid)
            }
            host.contains("realm.risuai.net") -> {
                val uuid = parseRisuUuid(normalizedUrl) ?: throw IllegalArgumentException("Could not find character ID in RisuRealm URL")
                downloadRisuCharacter(uuid)
            }
            host.contains("perchance.org") -> {
                val slug = parsePerchanceSlug(normalizedUrl) ?: throw IllegalArgumentException("Could not find Perchance character slug in URL")
                downloadPerchanceCharacter(slug)
            }
            host.contains("aicharactercards.com") -> {
                val slug = parseAiccSlug(normalizedUrl) ?: throw IllegalArgumentException("Unrecognized AICharacterCards URL")
                downloadAiccCharacter(slug)
            }
            host.contains("janitorai") || host.contains("jannyai") -> {
                val uuid = extractUuid(normalizedUrl) ?: throw IllegalArgumentException("Could not find character UUID in URL")
                downloadJannyCharacter(uuid)
            }
            else -> downloadDirectUrl(normalizedUrl)
        }
    }

    /* ------------------------------------------------------------------ Site download handlers */

    private suspend fun downloadChubCharacter(fullPath: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val clean = fullPath.trim('/').removePrefix("characters/")
        val parts = clean.split('/').filter { it.isNotEmpty() }
        require(parts.size >= 2) { "Invalid Chub character path" }
        val creator = parts[0]
        val project = parts[1]

        val jsonStr = runCatching {
            getJsonText("https://api.chub.ai/api/characters/$creator/$project?full=true")
        }.recoverCatching {
            getJsonText("https://gateway.chub.ai/api/characters/$creator/$project?full=true")
        }.getOrThrow()

        val root = AppJson.parseToJsonElement(jsonStr).jsonObject
        val node = root.obj("node") ?: throw IOException("Character data not found")
        val def = node.obj("definition") ?: throw IOException("Character definition is private or missing")

        val cardObj = buildJsonObject {
            put("spec", "chara_card_v2")
            put("spec_version", "2.0")
            put("data", buildJsonObject {
                put("name", def.str("name") ?: node.str("name") ?: project)
                put("description", def.str("personality") ?: "")
                put("personality", def.str("tavern_personality") ?: "")
                put("scenario", def.str("scenario") ?: "")
                put("first_mes", def.str("first_message") ?: "")
                put("mes_example", def.str("example_dialogs") ?: "")
                put("creator_notes", def.str("description") ?: node.str("description") ?: "")
                put("system_prompt", def.str("system_prompt") ?: "")
                put("post_history_instructions", def.str("post_history_instructions") ?: "")
                def["alternate_greetings"]?.let { put("alternate_greetings", it) }
                node["topics"]?.let { put("tags", it) }
                put("creator", creator)
                put("character_version", "")
                def.obj("embedded_lorebook")?.let { put("character_book", it) }
                def.obj("extensions")?.let { put("extensions", it) }
            })
        }
        val (character, embeddedBook) = CardIO.parseCardJson(AppJson.encodeToString(JsonObject.serializer(), cardObj))

        val avatarUrl = node.str("max_res_url") ?: node.str("avatar_url")
        val avatarPng = avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
            runCatching { getBytes(url) }.getOrNull()?.let { raw ->
                if (Png.isPng(raw)) raw else Images.toPng(raw)
            }
        }
        OnlineImportResult.Card(ImportedCard(character, avatarPng, embeddedBook))
    }

    private suspend fun downloadChubLorebook(fullPath: String): OnlineImportResult.Book = withContext(Dispatchers.IO) {
        val clean = fullPath.trim('/')
        val apiPath = if (clean.startsWith("lorebooks/")) clean else "lorebooks/$clean"
        val metaStr = runCatching {
            getJsonText("https://api.chub.ai/api/$apiPath")
        }.recoverCatching {
            getJsonText("https://gateway.chub.ai/api/$apiPath")
        }.getOrThrow()
        val meta = AppJson.parseToJsonElement(metaStr).jsonObject
        val node = meta.obj("node") ?: throw IOException("Lorebook metadata not found")
        val projectId = (node["id"] as? JsonPrimitive)?.content ?: throw IOException("Lorebook project ID missing")
        val name = node.str("name") ?: clean.substringAfterLast('/')

        val rawJson = runCatching {
            getJsonText("https://api.chub.ai/api/v4/projects/$projectId/repository/files/raw%252Fsillytavern_raw.json/raw")
        }.recoverCatching {
            getJsonText("https://gateway.chub.ai/api/v4/projects/$projectId/repository/files/raw%252Fsillytavern_raw.json/raw")
        }.getOrThrow()
        val book = CardIO.importLorebook(rawJson, name).let {
            if (it.name.isBlank() || it.name == "sillytavern_raw") it.copy(name = name) else it
        }
        OnlineImportResult.Book(book)
    }

    private suspend fun downloadChubPreset(fullPath: String): OnlineImportResult.Preset = withContext(Dispatchers.IO) {
        val clean = fullPath.trim('/').removePrefix("presets/")
        val parts = clean.split('/').filter { it.isNotEmpty() }
        require(parts.size >= 2) { "Invalid Chub preset path" }
        val creator = parts[0]
        val project = parts[1]

        val jsonStr = runCatching {
            getJsonText("https://api.chub.ai/api/presets/$creator/$project?full=true")
        }.recoverCatching {
            getJsonText("https://gateway.chub.ai/api/presets/$creator/$project?full=true")
        }.getOrThrow()

        val root = AppJson.parseToJsonElement(jsonStr).jsonObject
        val node = root.obj("node") ?: throw IOException("Preset data not found")
        val name = node.str("name") ?: project
        val defOuter = node.obj("definition")
        val defInner = defOuter?.obj("definition") ?: defOuter ?: throw IOException("Preset definition is missing")

        // If already SillyTavern OpenAI preset format
        if (CardIO.isPresetJson(defInner)) {
            val raw = AppJson.encodeToString(JsonObject.serializer(), defInner)
            return@withContext OnlineImportResult.Preset(CardIO.importPreset(raw, name).copy(name = name))
        }

        // Otherwise map Chub preset config structure ({config: {generation_settings: {...}, system_prompt: {value: ...}}})
        val cfg = defInner.obj("config") ?: defInner
        val gs = cfg.obj("generation_settings") ?: cfg

        fun cfgNum(obj: JsonObject, key: String): Double? =
            obj.obj(key)?.num("value") ?: obj.num(key)
        fun cfgInt(obj: JsonObject, key: String): Int? =
            obj.obj(key)?.int("value") ?: obj.int(key)
        fun cfgStr(obj: JsonObject, key: String): String? =
            obj.obj(key)?.str("value") ?: obj.str(key)

        val temp = cfgNum(gs, "temperature")
        val topP = cfgNum(gs, "top_p")
        val topK = cfgInt(gs, "top_k")
        val minP = cfgNum(gs, "min_p")
        val freqPen = cfgNum(gs, "frequency_penalty") ?: 0.0
        val presPen = cfgNum(gs, "presence_penalty") ?: 0.0
        val repPen = cfgNum(gs, "repetition_penalty") ?: 1.0
        val maxTok = cfgInt(gs, "max_new_token") ?: cfgInt(gs, "max_tokens") ?: 400
        val ctxLen = cfgInt(gs, "context_length")

        val mainPrompt = cfgStr(cfg, "system_prompt") ?: cfgStr(cfg, "main_prompt")
        val jailbreak = cfgStr(cfg, "jailbreak_prompt") ?: cfgStr(cfg, "post_history_instructions")
        val prefill = cfgStr(cfg, "assistant_prefill") ?: ""

        val prompts = defaultPromptOrder().map { item ->
            when {
                item.identifier == PromptIds.MAIN && !mainPrompt.isNullOrBlank() -> item.copy(content = mainPrompt)
                item.identifier == PromptIds.JAILBREAK && !jailbreak.isNullOrBlank() -> item.copy(content = jailbreak)
                else -> item
            }
        }

        val preset = GenerationPreset(
            name = name,
            settings = GenerationSettings(
                temperature = (temp ?: 1.0).toFloat(),
                topP = (topP ?: 1.0).toFloat(),
                topK = topK ?: 0,
                minP = (minP ?: 0.0).toFloat(),
                overrideTemperature = temp != null,
                overrideTopP = topP != null && topP < 0.999,
                overrideTopK = topK != null && topK > 0,
                overrideMinP = minP != null && minP > 0.001,
                frequencyPenalty = freqPen.toFloat(),
                presencePenalty = presPen.toFloat(),
                repetitionPenalty = repPen.toFloat(),
                maxTokens = maxTok.coerceIn(64, 16384),
                contextSize = ctxLen ?: 16384,
                autoContextSize = ctxLen == null,
                assistantPrefill = prefill,
                prompts = prompts,
            ),
        )
        OnlineImportResult.Preset(preset)
    }

    private suspend fun downloadPygmalionCharacter(uuid: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val jsonStr = getJsonText("https://server.pygmalion.chat/api/export/character/$uuid/v2")
        val root = AppJson.parseToJsonElement(jsonStr).jsonObject
        val charObj = root.obj("character") ?: root
        val (character, book) = CardIO.parseCardJson(AppJson.encodeToString(JsonObject.serializer(), charObj))
        val avatarUrl = charObj.obj("data")?.str("avatar")
        val avatarPng = avatarUrl?.takeIf { it.startsWith("http") }?.let { url ->
            runCatching { getBytes(url) }.getOrNull()?.let { if (Png.isPng(it)) it else Images.toPng(it) }
        }
        OnlineImportResult.Card(ImportedCard(character, avatarPng, book))
    }

    /**
     * Downloads a RisuRealm card using the modern `/api/v1/download/dynamic/{uuid}` endpoint first
     * (which serves CharX V3 archives or PNGs without the HTTP 403 restriction on legacy `png-v3`),
     * streaming directly to a temp file so even 50MB+ CharX cards never exhaust RAM.
     */
    private suspend fun downloadRisuCharacter(uuid: String, fallbackAvatarUrl: String = ""): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://realm.risuai.net/api/v1/download/dynamic/$uuid?non_commercial=true",
            "https://realm.risuai.net/api/v1/download/png-v3/$uuid?non_commercial=true",
            "https://realm.risuai.net/api/v1/download/png-v2/$uuid?non_commercial=true",
            "https://realm.risuai.net/api/v1/download/json-v3/$uuid?non_commercial=true",
        )

        var lastError: Throwable? = null
        for (url in endpoints) {
            val attempt = runCatching {
                val tmp = downloadToTempFile(url, "risu_$uuid")
                try {
                    val header = ByteArray(8)
                    val read = tmp.inputStream().use { it.read(header) }
                    val card = when {
                        read >= 4 && CardIO.isZip(header) -> CardIO.importCharxFile(tmp, "$uuid.charx")
                        read >= 8 && Png.isPng(header) -> CardIO.importAny(tmp.readBytes(), "$uuid.png")
                        else -> CardIO.importAny(tmp.readBytes(), "$uuid.json")
                    }
                    val finalAvatar = card.avatarPng ?: fallbackAvatarUrl.takeIf { it.startsWith("http") }?.let { avUrl ->
                        runCatching { getBytes(avUrl) }.getOrNull()?.let { if (Png.isPng(it)) it else Images.toPng(it) }
                    }
                    OnlineImportResult.Card(card.copy(avatarPng = finalAvatar))
                } finally {
                    tmp.delete()
                }
            }
            if (attempt.isSuccess) return@withContext attempt.getOrThrow()
            lastError = attempt.exceptionOrNull()
        }

        throw IOException("RisuRealm download failed: ${lastError?.message ?: "Card may be restricted by its creator."}")
    }

    private suspend fun downloadPerchanceCharacter(slug: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val gzBytes = getBytes("https://user.uploads.dev/file/$slug")
        val jsonText = GZIPInputStream(gzBytes.inputStream()).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = AppJson.parseToJsonElement(jsonText).jsonObject
        val ch = Character(
            name = root.str("name") ?: slug.substringBefore('.'),
            description = root.str("roleInstruction") ?: root.str("description") ?: "",
            firstMes = root.str("initialMessages")?.ifBlank { null }
                ?: root.arr("initialMessages")?.firstOrNull()?.let { (it as? JsonObject)?.str("content") }
                ?: "",
            scenario = root.str("reminderMessage") ?: "",
            creatorNotes = root.str("comment") ?: "",
        )
        val avatarUrl = root.obj("avatar")?.str("url")
        val avatarPng = avatarUrl?.takeIf { it.startsWith("http") }?.let { u ->
            runCatching { getBytes(u) }.getOrNull()?.let { if (Png.isPng(it)) it else Images.toPng(it) }
        }
        OnlineImportResult.Card(ImportedCard(ch, avatarPng, null))
    }

    private suspend fun downloadAiccCharacter(slug: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val bytes = getBytes("https://aicharactercards.com/wp-json/pngapi/v1/image/$slug")
        OnlineImportResult.Card(CardIO.importAny(bytes, "${slug.substringAfterLast('/')}.png"))
    }

    private suspend fun downloadJannyCharacter(uuid: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("characterId", uuid) }
        val req = Request.Builder()
            .url("https://api.jannyai.com/api/v1/download")
            .header("User-Agent", browserUa)
            .post(AppJson.encodeToString(JsonObject.serializer(), payload).toRequestBody(jsonType))
            .build()
        val dlUrl = http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("JannyAI failed (HTTP ${resp.code})")
            val o = AppJson.parseToJsonElement(body).jsonObject
            if (o.str("status") != "ok") throw IOException("Character unavailable on JannyAI")
            o.str("downloadUrl") ?: throw IOException("Missing download URL")
        }
        val bytes = getBytes(dlUrl)
        OnlineImportResult.Card(CardIO.importAny(bytes, "$uuid.png"))
    }

    private suspend fun downloadDirectUrl(url: String): OnlineImportResult = withContext(Dispatchers.IO) {
        val fileName = url.substringBefore('?').substringAfterLast('/').ifBlank { "download" }
        val tmp = downloadToTempFile(url, "direct")
        try {
            val header = ByteArray(8)
            val read = tmp.inputStream().use { it.read(header) }
            if (read >= 4 && CardIO.isZip(header)) {
                return@withContext OnlineImportResult.Card(CardIO.importCharxFile(tmp, fileName))
            }
            val bytes = tmp.readBytes()
            if (Png.isPng(bytes)) {
                return@withContext OnlineImportResult.Card(CardIO.importAny(bytes, fileName))
            }
            val text = String(bytes, Charsets.UTF_8).trim().removePrefix("\uFEFF")
            if (!text.startsWith("{")) {
                throw IOException("URL did not return a PNG/CharX character card or JSON file")
            }
            val root = AppJson.parseToJsonElement(text).jsonObject
            when {
                CardIO.isPresetJson(root) -> OnlineImportResult.Preset(CardIO.importPreset(text, fileName))
                CardIO.isLorebookJson(root) -> OnlineImportResult.Book(CardIO.importLorebook(text, fileName))
                CardIO.isCharacterJson(root) -> {
                    val (c, book) = CardIO.parseCardJson(text)
                    OnlineImportResult.Card(ImportedCard(c.copy(name = c.name.ifBlank { fileName.substringBeforeLast('.') }), null, book))
                }
                else -> throw IOException("Unrecognized JSON file (expected character card, lorebook, or preset)")
            }
        } finally {
            tmp.delete()
        }
    }

    /* ------------------------------------------------------------------ HTTP & URL helpers */

    private fun getJsonText(url: String): String {
        val text = String(getBytes(url), Charsets.UTF_8)
        if (!text.trimStart().let { it.startsWith("{") || it.startsWith("[") }) {
            throw IOException("Server returned a non-JSON response (may be temporarily unavailable or blocked on this network).")
        }
        return text
    }

    private fun getBytes(url: String): ByteArray {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", browserUa)
            .header("Accept", "*/*")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Download failed (HTTP ${resp.code})")
            return resp.body?.bytes() ?: throw IOException("Empty response")
        }
    }

    private fun downloadToTempFile(url: String, prefix: String): File {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", browserUa)
            .header("Accept", "*/*")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Empty response")
            val dir = cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
            dir.mkdirs()
            val file = File.createTempFile("${prefix}_", ".tmp", dir)
            body.byteStream().use { input ->
                file.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
            }
            return file
        }
    }

    companion object {
        private val uuidRegex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        private val risuRegex = Regex("realm\\.risuai\\.net/character/([a-fA-F0-9-]+)", RegexOption.IGNORE_CASE)
        private val perchanceRegex = Regex("~([a-fA-F0-9]{32}\\.gz)")
        private val htmlTagRegex = Regex("<[^>]+>")
        private val whitespaceRegex = Regex("\\s+")

        fun cleanText(raw: String): String {
            if (raw.isBlank()) return ""
            return raw
                .replace(htmlTagRegex, " ")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .replace(whitespaceRegex, " ")
                .trim()
        }

        fun normalizeGithubUrl(url: String): String {
            val m = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$").find(url)
            return if (m != null) "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3]}" else url
        }

        fun extractUuid(url: String): String? = uuidRegex.find(url)?.value

        fun parseRisuUuid(url: String): String? = risuRegex.find(url)?.groupValues?.get(1)

        fun parsePerchanceSlug(url: String): String? = perchanceRegex.find(url)?.groupValues?.get(1)

        fun parseAiccSlug(url: String): String? {
            val parts = runCatching { URI(url).path }.getOrDefault(url).split('/').filter { it.isNotBlank() }
            return if (parts.size >= 2) "${parts[parts.size - 2]}/${parts[parts.size - 1]}" else null
        }

        fun parseChubPath(input: String): Pair<String, OnlineNamespace>? {
            val cleaned = input.substringBefore('?').substringBefore('#').trim().trim('/')
            val pathParts = if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
                runCatching { URI(cleaned).path }.getOrDefault("").split('/').filter { it.isNotBlank() }
            } else {
                cleaned.split('/').filter { it.isNotBlank() }
            }
            if (pathParts.size < 2) return null
            return when (pathParts[0].lowercase()) {
                "characters" -> if (pathParts.size >= 3) "${pathParts[1]}/${pathParts[2]}" to OnlineNamespace.CHARACTERS else null
                "lorebooks" -> if (pathParts.size >= 3) "lorebooks/${pathParts[1]}/${pathParts[2]}" to OnlineNamespace.LOREBOOKS else null
                "presets" -> if (pathParts.size >= 3) "presets/${pathParts[1]}/${pathParts[2]}" to OnlineNamespace.PRESETS else null
                else -> if (pathParts.size == 2) "${pathParts[0]}/${pathParts[1]}" to OnlineNamespace.CHARACTERS else null
            }
        }
    }
}
