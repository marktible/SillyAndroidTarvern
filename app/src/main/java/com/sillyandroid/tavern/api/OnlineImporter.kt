package com.sillyandroid.tavern.api

import com.sillyandroid.tavern.data.AppJson
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.CustomCatalogServer
import com.sillyandroid.tavern.data.GenerationPreset
import com.sillyandroid.tavern.data.Images
import com.sillyandroid.tavern.data.ImportedCard
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Png
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.arr
import com.sillyandroid.tavern.data.bool
import com.sillyandroid.tavern.data.int
import com.sillyandroid.tavern.data.num
import com.sillyandroid.tavern.data.obj
import com.sillyandroid.tavern.data.str
import com.sillyandroid.tavern.data.strings
import kotlinx.coroutines.Dispatchers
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
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

enum class OnlineNamespace(val apiValue: String, val label: String) {
    CHARACTERS("characters", "Characters"),
    LOREBOOKS("lorebooks", "Lorebooks"),
}

enum class OnlineSort(val apiValue: String, val label: String) {
    TRENDING("trending", "Trending"),
    DOWNLOADS("download_count", "Popular"),
    NEWEST("created_at", "Newest"),
    RATING("rating", "Top Rated"),
}

enum class BuiltinServer(val id: String, val label: String, val supportsLorebooks: Boolean) {
    CHUB("chub", "Chub.ai", true),
    WYVERN("wyvern", "WyvernChat", true),
    RISU("risu", "RisuRealm", false),
}

data class OnlineItem(
    val id: String,
    val sourceId: String,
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
    /** Direct download URL for custom server manifests. */
    val downloadUrl: String? = null,
)

sealed class OnlineImportResult {
    data class Card(val imported: ImportedCard) : OnlineImportResult()
    data class Book(val lorebook: Lorebook) : OnlineImportResult()
    data class Preset(val preset: GenerationPreset) : OnlineImportResult()
}

/**
 * Multi-server online browser & URL importer:
 * - Built-in servers: Chub.ai (characters & lorebooks), WyvernChat (characters & lorebooks), RisuRealm (characters)
 * - Custom user-added servers (Chub-compatible /search, Wyvern-compatible /exploreSearch, or JSON index feeds)
 * - Direct URL imports: Chub, Wyvern, Pygmalion, RisuRealm, AICharacterCards, JanitorAI/JannyAI, GitHub, and any direct .png/.json
 */
class OnlineImporter {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val browserUa = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private val jsonType = "application/json".toMediaType()

    /* ------------------------------------------------------------------ Multi-server search */

    suspend fun search(
        serverId: String,
        customServers: List<CustomCatalogServer>,
        query: String,
        namespace: OnlineNamespace,
        sort: OnlineSort = OnlineSort.TRENDING,
        nsfw: Boolean = false,
        page: Int = 1,
    ): List<OnlineItem> = when (serverId) {
        BuiltinServer.CHUB.id -> searchChub("https://api.chub.ai", serverId, query, namespace, sort, nsfw, page)
        BuiltinServer.WYVERN.id -> searchWyvern("https://api.wyvern.chat", serverId, query, namespace, sort, nsfw, page)
        BuiltinServer.RISU.id -> {
            if (namespace == OnlineNamespace.LOREBOOKS) emptyList()
            else searchRisu(query, sort, nsfw, page)
        }
        else -> {
            val custom = customServers.firstOrNull { it.id == serverId }
                ?: throw IOException("Server not found")
            searchCustomServer(custom, query, namespace, sort, nsfw, page)
        }
    }

    suspend fun downloadItem(item: OnlineItem): OnlineImportResult = when (item.sourceId) {
        BuiltinServer.CHUB.id -> if (item.namespace == OnlineNamespace.LOREBOOKS) downloadChubLorebook(item.fullPath) else downloadChubCharacter(item.fullPath)
        BuiltinServer.WYVERN.id -> downloadWyvernItem(item)
        BuiltinServer.RISU.id -> downloadRisuCharacter(item.id)
        else -> {
            when {
                !item.downloadUrl.isNullOrBlank() -> importFromUrl(item.downloadUrl)
                item.rawPayload != null -> parseInlinePayload(item.rawPayload, item.name, item.avatarUrl, item.namespace)
                else -> if (item.namespace == OnlineNamespace.LOREBOOKS) downloadChubLorebook(item.fullPath) else downloadChubCharacter(item.fullPath)
            }
        }
    }

    /* ------------------------------------------------------------------ Chub.ai */

    private suspend fun searchChub(
        apiBase: String,
        sourceId: String,
        query: String,
        namespace: OnlineNamespace,
        sort: OnlineSort,
        nsfw: Boolean,
        page: Int,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val base = apiBase.trimEnd('/')
        val url = "$base/search".toHttpUrl().newBuilder()
            .addQueryParameter("search", query.trim())
            .addQueryParameter("first", limit.toString())
            .addQueryParameter("page", page.toString())
            .addQueryParameter("namespace", namespace.apiValue)
            .addQueryParameter("sort", sort.apiValue)
            .addQueryParameter("nsfw", nsfw.toString())
            .addQueryParameter("nsfl", "false")
            .build()

        val body = getJsonText(url.toString())
        val root = AppJson.parseToJsonElement(body).jsonObject
        val nodes = root.obj("data")?.arr("nodes") ?: root.arr("nodes") ?: return@withContext emptyList()
        nodes.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val fullPath = o.str("fullPath") ?: return@mapNotNull null
            val creator = fullPath.removePrefix("lorebooks/").substringBefore('/', "")
            OnlineItem(
                id = (o["id"] as? JsonPrimitive)?.content ?: fullPath,
                sourceId = sourceId,
                fullPath = fullPath,
                name = o.str("name") ?: fullPath.substringAfterLast('/'),
                creator = creator,
                tagline = o.str("tagline") ?: "",
                description = o.str("description") ?: "",
                avatarUrl = o.str("avatar_url") ?: o.str("max_res_url") ?: "",
                topics = o.arr("topics")?.strings() ?: emptyList(),
                starCount = o.int("starCount") ?: 0,
                tokens = o.int("nTokens") ?: 0,
                rating = o.num("rating") ?: 0.0,
                namespace = namespace,
            )
        }
    }

    /* ------------------------------------------------------------------ WyvernChat */

    private suspend fun searchWyvern(
        apiBase: String,
        sourceId: String,
        query: String,
        namespace: OnlineNamespace,
        sort: OnlineSort,
        nsfw: Boolean,
        page: Int,
        limit: Int = 24,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val base = apiBase.trimEnd('/')
        val endpoint = if (namespace == OnlineNamespace.LOREBOOKS) "lorebooks" else "characters"
        val wyvernSort = when (sort) {
            OnlineSort.NEWEST -> "created_at"
            OnlineSort.DOWNLOADS, OnlineSort.RATING -> "votes"
            OnlineSort.TRENDING -> "votes"
        }
        val b = "$base/exploreSearch/$endpoint".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("sort", wyvernSort)
        if (query.isNotBlank()) b.addQueryParameter("search", query.trim())
        if (!nsfw) b.addQueryParameter("rating", "none")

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
            val likes = o.int("likes") ?: stats?.int("likes") ?: 0
            val tokens = o.int("token_count") ?: o.arr("entries")?.size ?: 0
            OnlineItem(
                id = id,
                sourceId = sourceId,
                fullPath = "wyvern:$endpoint:$id",
                name = o.str("name") ?: "Untitled",
                creator = creatorName,
                tagline = o.str("tagline") ?: "",
                description = o.str("description") ?: o.str("creator_notes") ?: "",
                avatarUrl = avatar,
                topics = o.arr("tags")?.strings() ?: emptyList(),
                starCount = likes,
                tokens = tokens,
                rating = 0.0,
                namespace = namespace,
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

    /* ------------------------------------------------------------------ RisuRealm */

    private suspend fun searchRisu(
        query: String,
        sort: OnlineSort,
        nsfw: Boolean,
        page: Int,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val sortParam = when (sort) {
            OnlineSort.NEWEST -> "latest"
            OnlineSort.DOWNLOADS -> "download"
            OnlineSort.TRENDING, OnlineSort.RATING -> ""
        }
        val b = "https://realm.risuai.net/__data.json".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
        if (query.isNotBlank()) b.addQueryParameter("q", query.trim())
        if (sortParam.isNotEmpty()) b.addQueryParameter("sort", sortParam)
        if (nsfw) b.addQueryParameter("nsfw", "true")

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
                fullPath = "risu:$id",
                name = name,
                creator = resolveStr(co["authorname"]),
                tagline = "",
                description = resolveStr(co["desc"]),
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

    /* ------------------------------------------------------------------ Custom Catalog Server */

    private suspend fun searchCustomServer(
        server: CustomCatalogServer,
        query: String,
        namespace: OnlineNamespace,
        sort: OnlineSort,
        nsfw: Boolean,
        page: Int,
    ): List<OnlineItem> = withContext(Dispatchers.IO) {
        val url = normalizeGithubUrl(server.url.trim())
        // 1. If the custom URL points directly to a JSON index/array or feed
        if (url.endsWith(".json", ignoreCase = true)) {
            val body = getJsonText(url)
            val el = AppJson.parseToJsonElement(body)
            val arr = when (el) {
                is JsonArray -> el
                is JsonObject -> el.arr("items") ?: el.arr("results") ?: el.arr("nodes") ?: el.obj("data")?.arr("nodes")
                    ?: JsonArray(listOf(el))
                else -> JsonArray(emptyList())
            }
            val q = query.trim().lowercase()
            return@withContext arr.mapIndexedNotNull { idx, item ->
                val o = item as? JsonObject ?: return@mapIndexedNotNull null
                val dataObj = o.obj("data") ?: o
                val name = dataObj.str("name") ?: o.str("title") ?: "Item ${idx + 1}"
                val desc = dataObj.str("description") ?: o.str("tagline") ?: ""
                if (q.isNotEmpty() && !name.lowercase().contains(q) && !desc.lowercase().contains(q)) return@mapIndexedNotNull null
                OnlineItem(
                    id = o.str("id") ?: "${server.id}_$idx",
                    sourceId = server.id,
                    fullPath = "${server.id}:$idx",
                    name = name,
                    creator = dataObj.str("creator") ?: server.name,
                    tagline = o.str("tagline") ?: "",
                    description = desc,
                    avatarUrl = o.str("avatar_url") ?: o.str("avatar") ?: o.str("image") ?: "",
                    topics = dataObj.arr("tags")?.strings() ?: o.arr("topics")?.strings() ?: emptyList(),
                    starCount = o.int("starCount") ?: o.int("likes") ?: 0,
                    tokens = o.int("nTokens") ?: 0,
                    rating = 0.0,
                    namespace = namespace,
                    rawPayload = o,
                    downloadUrl = o.str("download_url") ?: o.str("url"),
                )
            }
        }
        // 2. Otherwise try Chub-style /search, falling back to Wyvern-style /exploreSearch
        runCatching { searchChub(url, server.id, query, namespace, sort, nsfw, page) }
            .recoverCatching { searchWyvern(url, server.id, query, namespace, sort, nsfw, page) }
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
            CardIO.isPresetJson(o) -> OnlineImportResult.Preset(CardIO.importPreset(raw, fallbackName))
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
            return@withContext if (chub.second == OnlineNamespace.LOREBOOKS) downloadChubLorebook(chub.first) else downloadChubCharacter(chub.first)
        }

        val normalizedUrl = normalizeGithubUrl(trimmed)
        val host = runCatching { URI(normalizedUrl).host?.lowercase().orEmpty() }.getOrDefault("")

        when {
            host.contains("chub.ai") || host.contains("characterhub.org") -> {
                val parsed = parseChubPath(normalizedUrl) ?: throw IllegalArgumentException("Unrecognized Chub URL")
                if (parsed.second == OnlineNamespace.LOREBOOKS) downloadChubLorebook(parsed.first)
                else downloadChubCharacter(parsed.first)
            }
            host.contains("pygmalion.chat") -> {
                val uuid = extractUuid(normalizedUrl) ?: throw IllegalArgumentException("Could not find character ID in Pygmalion URL")
                downloadPygmalionCharacter(uuid)
            }
            host.contains("realm.risuai.net") -> {
                val uuid = parseRisuUuid(normalizedUrl) ?: throw IllegalArgumentException("Could not find character ID in RisuRealm URL")
                downloadRisuCharacter(uuid)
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

        val jsonStr = getJsonText("https://api.chub.ai/api/characters/$creator/$project?full=true")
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
        val metaStr = getJsonText("https://api.chub.ai/api/$apiPath")
        val meta = AppJson.parseToJsonElement(metaStr).jsonObject
        val node = meta.obj("node") ?: throw IOException("Lorebook metadata not found")
        val projectId = (node["id"] as? JsonPrimitive)?.content ?: throw IOException("Lorebook project ID missing")
        val name = node.str("name") ?: clean.substringAfterLast('/')

        val rawJson = getJsonText("https://api.chub.ai/api/v4/projects/$projectId/repository/files/raw%252Fsillytavern_raw.json/raw")
        val book = CardIO.importLorebook(rawJson, name).let {
            if (it.name.isBlank() || it.name == "sillytavern_raw") it.copy(name = name) else it
        }
        OnlineImportResult.Book(book)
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

    private suspend fun downloadRisuCharacter(uuid: String): OnlineImportResult.Card = withContext(Dispatchers.IO) {
        val bytes = getBytes("https://realm.risuai.net/api/v1/download/png-v3/$uuid?non_commercial=true")
        OnlineImportResult.Card(CardIO.importAny(bytes, "$uuid.png"))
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
        val bytes = getBytes(url)
        val fileName = url.substringBefore('?').substringAfterLast('/').ifBlank { "download" }
        if (Png.isPng(bytes)) {
            return@withContext OnlineImportResult.Card(CardIO.importAny(bytes, fileName))
        }
        val text = String(bytes, Charsets.UTF_8).trim().removePrefix("\uFEFF")
        if (!text.startsWith("{")) {
            throw IOException("URL did not return a PNG character card or JSON file")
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

    companion object {
        private val uuidRegex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        private val risuRegex = Regex("realm\\.risuai\\.net/character/([a-fA-F0-9-]+)", RegexOption.IGNORE_CASE)

        fun normalizeGithubUrl(url: String): String {
            val m = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$").find(url)
            return if (m != null) "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3]}" else url
        }

        fun extractUuid(url: String): String? = uuidRegex.find(url)?.value

        fun parseRisuUuid(url: String): String? = risuRegex.find(url)?.groupValues?.get(1)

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
                else -> if (pathParts.size == 2) "${pathParts[0]}/${pathParts[1]}" to OnlineNamespace.CHARACTERS else null
            }
        }
    }
}
