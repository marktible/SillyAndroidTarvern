package com.sillyandroid.tavern.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/* ==============================================================================================
 * JSON helpers
 * ============================================================================================ */

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() }
internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
internal fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
internal fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

private fun parseJsonObject(text: String): JsonObject =
    AppJson.parseToJsonElement(text.trim().removePrefix("\uFEFF")).jsonObject

/* ==============================================================================================
 * PNG tEXt chunk read / write
 * ============================================================================================ */

object Png {
    private val SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    data class Chunk(val type: String, val data: ByteArray)

    fun isPng(bytes: ByteArray) = bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(SIGNATURE)

    fun readChunks(bytes: ByteArray): List<Chunk> {
        require(isPng(bytes)) { "Not a PNG file" }
        val input = DataInputStream(bytes.inputStream())
        input.skipBytes(8)
        val chunks = mutableListOf<Chunk>()
        while (input.available() > 0) {
            val len = input.readInt()
            val typeBytes = ByteArray(4).also { input.readFully(it) }
            val data = ByteArray(len).also { input.readFully(it) }
            input.readInt() // crc
            val type = String(typeBytes, Charsets.ISO_8859_1)
            chunks += Chunk(type, data)
            if (type == "IEND") break
        }
        return chunks
    }

    fun writeChunks(chunks: List<Chunk>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)
        for (c in chunks) {
            val typeBytes = c.type.toByteArray(Charsets.ISO_8859_1)
            out.write(intBytes(c.data.size))
            out.write(typeBytes)
            out.write(c.data)
            val crc = CRC32().apply { update(typeBytes); update(c.data) }
            out.write(intBytes(crc.value.toInt()))
        }
        return out.toByteArray()
    }

    private fun intBytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    /** Returns map of keyword (lowercase) -> text for every tEXt chunk. */
    fun readText(bytes: ByteArray): Map<String, String> = readChunks(bytes).filter { it.type == "tEXt" }.associate {
        val idx = it.data.indexOf(0)
        val key = String(it.data, 0, idx.coerceAtLeast(0), Charsets.ISO_8859_1)
        val text = String(it.data, idx + 1, it.data.size - idx - 1, Charsets.ISO_8859_1)
        key.lowercase() to text
    }

    fun textChunk(keyword: String, text: String): Chunk =
        Chunk("tEXt", keyword.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0) + text.toByteArray(Charsets.ISO_8859_1))

    /** Embeds character JSON the same way SillyTavern does: 'chara' (v2) + 'ccv3'. */
    fun embedCard(png: ByteArray, v2Json: String, v3Json: String): ByteArray {
        val chunks = readChunks(png).filterNot { c ->
            c.type == "tEXt" && run {
                val key = String(c.data, 0, c.data.indexOf(0).coerceAtLeast(0), Charsets.ISO_8859_1).lowercase()
                key == "chara" || key == "ccv3"
            }
        }.toMutableList()
        val iend = chunks.indexOfLast { it.type == "IEND" }.takeIf { it >= 0 } ?: chunks.size
        chunks.add(iend, textChunk("ccv3", Base64.encodeToString(v3Json.toByteArray(), Base64.NO_WRAP)))
        chunks.add(iend, textChunk("chara", Base64.encodeToString(v2Json.toByteArray(), Base64.NO_WRAP)))
        return writeChunks(chunks)
    }
}

/* ==============================================================================================
 * Image helpers
 * ============================================================================================ */

object Images {
    /** Decodes any image, downsizes and re-encodes to PNG. */
    fun toPng(bytes: ByteArray, maxSide: Int = 1024): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide && bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Generated placeholder card art when a character has no avatar. */
    fun placeholder(name: String, w: Int = 400, h: Int = 600): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val hue = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
        val c1 = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.55f))
        val c2 = android.graphics.Color.HSVToColor(floatArrayOf((hue + 40) % 360, 0.65f, 0.25f))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textSize = w * 0.45f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        c.drawText(name.trim().take(1).uppercase().ifEmpty { "?" }, w / 2f, h / 2f - (p.descent() + p.ascent()) / 2, p)
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}

/* ==============================================================================================
 * Character cards
 * ============================================================================================ */

data class ImportedCard(val character: Character, val avatarPng: ByteArray?, val embeddedBook: Lorebook?)

object CardIO {

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte()) &&
            (bytes[3] == 0x04.toByte() || bytes[3] == 0x06.toByte())

    fun importAny(bytes: ByteArray, fileName: String?): ImportedCard {
        return when {
            Png.isPng(bytes) -> {
                val texts = Png.readText(bytes)
                val b64 = texts["ccv3"] ?: texts["chara"] ?: throw IllegalArgumentException("This PNG has no character data")
                val json = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                val (c, book) = parseCardJson(json)
                ImportedCard(c, bytes, book)
            }
            isZip(bytes) -> importCharxStream(bytes.inputStream(), fileName)
            else -> {
                val text = String(bytes, Charsets.UTF_8)
                val (c, book) = parseCardJson(text)
                ImportedCard(c.copy(name = c.name.ifBlank { fileName?.substringBeforeLast('.') ?: "Unnamed" }), null, book)
            }
        }
    }

    /**
     * Parses a CharX (.charx / ZIP) V3 character archive from a local [file] using random-access [ZipFile]
     * so huge archives with large embedded galleries never exhaust memory.
     */
    fun importCharxFile(file: File, fileName: String?): ImportedCard {
        ZipFile(file).use { zf ->
            val cardEntry = zf.getEntry("card.json")
                ?: zf.entries().asSequence().firstOrNull { !it.isDirectory && it.name.endsWith("/card.json", ignoreCase = true) }
                ?: throw IllegalArgumentException("CharX archive is missing card.json")
            val json = zf.getInputStream(cardEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val (c, book) = parseCardJson(json)
            val preferredAssetPath = findMainIconAssetPath(json)
            val allEntries = zf.entries().asSequence().filter { !it.isDirectory }.toList()
            val iconEntry = pickBestCharxIconEntry(allEntries.map { it.name }, preferredAssetPath)?.let { name ->
                zf.getEntry(name)
            }
            val avatarPng = iconEntry?.takeIf { it.size in 1..(16L * 1024 * 1024) }?.let { entry ->
                val raw = zf.getInputStream(entry).use { it.readBytes() }
                if (Png.isPng(raw)) raw else runCatching { Images.toPng(raw) }.getOrNull()
            }
            return ImportedCard(
                character = c.copy(name = c.name.ifBlank { fileName?.substringBeforeLast('.') ?: "Unnamed" }),
                avatarPng = avatarPng,
                embeddedBook = book,
            )
        }
    }

    /** Streaming CharX (.charx / ZIP) parser for byte arrays and streams. */
    fun importCharxStream(input: InputStream, fileName: String?): ImportedCard {
        var cardJson: String? = null
        val iconCandidates = linkedMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!entry.isDirectory) {
                    val lower = name.lowercase()
                    when {
                        lower == "card.json" || lower.endsWith("/card.json") -> {
                            cardJson = zip.readBytes().toString(Charsets.UTF_8)
                        }
                        isImagePath(lower) && (lower.contains("icon") || iconCandidates.size < 3) -> {
                            val bytes = readBounded(zip, 8 * 1024 * 1024)
                            if (bytes != null) iconCandidates[name] = bytes
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val json = cardJson ?: throw IllegalArgumentException("CharX archive is missing card.json")
        val (c, book) = parseCardJson(json)
        val preferred = findMainIconAssetPath(json)
        val bestName = pickBestCharxIconEntry(iconCandidates.keys.toList(), preferred)
        val avatarPng = bestName?.let { iconCandidates[it] }?.let { raw ->
            if (Png.isPng(raw)) raw else runCatching { Images.toPng(raw) }.getOrNull()
        }
        return ImportedCard(
            character = c.copy(name = c.name.ifBlank { fileName?.substringBeforeLast('.') ?: "Unnamed" }),
            avatarPng = avatarPng,
            embeddedBook = book,
        )
    }

    private fun isImagePath(lowerPath: String): Boolean =
        lowerPath.endsWith(".png") || lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg") || lowerPath.endsWith(".webp")

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun findMainIconAssetPath(cardJson: String): String? = runCatching {
        val root = parseJsonObject(cardJson)
        val assets = (root.obj("data") ?: root).arr("assets") ?: return@runCatching null
        val iconAsset = assets.mapNotNull { it as? JsonObject }.firstOrNull {
            it.str("type").equals("icon", ignoreCase = true) && it.str("name").equals("main", ignoreCase = true)
        } ?: assets.mapNotNull { it as? JsonObject }.firstOrNull {
            it.str("type").equals("icon", ignoreCase = true)
        }
        val uri = iconAsset?.str("uri").orEmpty()
        when {
            uri.startsWith("embeded://", ignoreCase = true) -> uri.removePrefix("embeded://").trimStart('/')
            uri.startsWith("embedded://", ignoreCase = true) -> uri.removePrefix("embedded://").trimStart('/')
            else -> null
        }
    }.getOrNull()

    private fun pickBestCharxIconEntry(entryNames: List<String>, preferredPath: String?): String? {
        if (!preferredPath.isNullOrBlank()) {
            entryNames.firstOrNull { it.equals(preferredPath, ignoreCase = true) }?.let { return it }
        }
        val images = entryNames.filter { isImagePath(it.lowercase()) }
        return images.firstOrNull { it.lowercase().contains("assets/icon/") && it.lowercase().contains("main") }
            ?: images.firstOrNull { it.lowercase().contains("assets/icon/") && it.lowercase().contains("iconx.") }
            ?: images.firstOrNull { it.lowercase().contains("assets/icon/") && it.lowercase().endsWith("/1.png") }
            ?: images.firstOrNull { it.lowercase().contains("assets/icon/") }
            ?: images.firstOrNull { it.lowercase().contains("icon") }
            ?: images.firstOrNull()
    }

    fun parseCardJson(json: String): Pair<Character, Lorebook?> {
        val root = parseJsonObject(json)
        val d = root.obj("data") ?: root
        val ext = d.obj("extensions") ?: JsonObject(emptyMap())
        val depth = ext.obj("depth_prompt")
        val name = d.str("name") ?: root.str("char_name") ?: ""
        val c = Character(
            name = name,
            description = d.str("description") ?: root.str("char_persona") ?: "",
            personality = d.str("personality") ?: "",
            scenario = d.str("scenario") ?: root.str("world_scenario") ?: "",
            firstMes = d.str("first_mes") ?: root.str("char_greeting") ?: "",
            mesExample = d.str("mes_example") ?: root.str("example_dialogue") ?: "",
            alternateGreetings = d.arr("alternate_greetings")?.strings() ?: emptyList(),
            groupOnlyGreetings = d.arr("group_only_greetings")?.strings() ?: emptyList(),
            systemPrompt = d.str("system_prompt") ?: "",
            postHistoryInstructions = d.str("post_history_instructions") ?: "",
            creatorNotes = d.str("creator_notes") ?: root.str("creatorcomment") ?: "",
            creator = d.str("creator") ?: "",
            characterVersion = d.str("character_version") ?: "",
            tags = d.arr("tags")?.strings() ?: root.arr("tags")?.strings() ?: emptyList(),
            talkativeness = (ext.num("talkativeness") ?: ext.str("talkativeness")?.toDoubleOrNull() ?: root.str("talkativeness")?.toDoubleOrNull() ?: 0.5).toFloat(),
            fav = ext.bool("fav") ?: root.bool("fav") ?: false,
            depthPrompt = DepthPrompt(
                prompt = depth?.str("prompt") ?: "",
                depth = depth?.int("depth") ?: 4,
                role = depth?.str("role") ?: "system",
            ),
            extensions = JsonObject(ext.filterKeys { it !in setOf("talkativeness", "fav", "depth_prompt", "world") }),
        )
        val book = d.obj("character_book")?.let { parseCharacterBook(it, ext.str("world")?.ifBlank { null } ?: "$name's Lorebook") }
        return c to book
    }

    private fun roleName(r: Int?): String = when (r) { 1 -> "user"; 2 -> "assistant"; else -> "system" }
    private fun roleNum(r: String): Int = when (r) { "user" -> 1; "assistant" -> 2; else -> 0 }

    fun toV2Json(c: Character, book: Lorebook?, v3: Boolean = false): String {
        val ext = buildJsonObject {
            c.extensions.forEach { (k, v) -> put(k, v) }
            put("talkativeness", c.talkativeness.toString())
            put("fav", c.fav)
            put("world", book?.name ?: "")
            putJsonObject("depth_prompt") {
                put("prompt", c.depthPrompt.prompt); put("depth", c.depthPrompt.depth); put("role", c.depthPrompt.role)
            }
        }
        val data = buildJsonObject {
            put("name", c.name)
            put("description", c.description)
            put("personality", c.personality)
            put("scenario", c.scenario)
            put("first_mes", c.firstMes)
            put("mes_example", c.mesExample)
            put("creator_notes", c.creatorNotes)
            put("system_prompt", c.systemPrompt)
            put("post_history_instructions", c.postHistoryInstructions)
            putJsonArray("alternate_greetings") { c.alternateGreetings.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("group_only_greetings") { c.groupOnlyGreetings.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("tags") { c.tags.forEach { add(JsonPrimitive(it)) } }
            put("creator", c.creator)
            put("character_version", c.characterVersion)
            put("extensions", ext)
            if (book != null) put("character_book", toCharacterBook(book))
        }
        val root = buildJsonObject {
            // V1 fields at top level for compatibility, like SillyTavern does.
            put("name", c.name)
            put("description", c.description)
            put("personality", c.personality)
            put("scenario", c.scenario)
            put("first_mes", c.firstMes)
            put("mes_example", c.mesExample)
            put("creatorcomment", c.creatorNotes)
            put("avatar", "none")
            put("talkativeness", c.talkativeness.toString())
            put("fav", c.fav)
            putJsonArray("tags") { c.tags.forEach { add(JsonPrimitive(it)) } }
            put("spec", if (v3) "chara_card_v3" else "chara_card_v2")
            put("spec_version", if (v3) "3.0" else "2.0")
            put("data", data)
            put("create_date", isoDate(c.createdAt))
        }
        return AppJson.encodeToString(JsonObject.serializer(), root)
    }

    fun exportPng(c: Character, avatar: ByteArray?, book: Lorebook?): ByteArray {
        val base = avatar?.takeIf { Png.isPng(it) } ?: avatar?.let { Images.toPng(it) } ?: Images.placeholder(c.name)
        return Png.embedCard(base, toV2Json(c, book, false), toV2Json(c, book, true))
    }

    /* ---------------------------------------------------------------- lorebooks */

    fun parseCharacterBook(b: JsonObject, name: String): Lorebook {
        val entries = b.arr("entries").orEmpty().mapIndexedNotNull { i, el ->
            val e = el as? JsonObject ?: return@mapIndexedNotNull null
            val ex = e.obj("extensions") ?: JsonObject(emptyMap())
            WorldEntry(
                uid = e.int("id") ?: i,
                key = e.arr("keys")?.strings() ?: emptyList(),
                keysecondary = e.arr("secondary_keys")?.strings() ?: emptyList(),
                comment = e.str("comment") ?: e.str("name") ?: "",
                content = e.str("content") ?: "",
                constant = e.bool("constant") ?: false,
                selective = e.bool("selective") ?: true,
                selectiveLogic = ex.int("selectiveLogic") ?: WiLogic.AND_ANY,
                order = e.int("insertion_order") ?: 100,
                position = ex.int("position") ?: if (e.str("position") == "after_char") WiPosition.AFTER_CHAR else WiPosition.BEFORE_CHAR,
                disable = !(e.bool("enabled") ?: true),
                depth = ex.int("depth") ?: 4,
                role = ex.int("role") ?: 0,
                probability = ex.int("probability") ?: 100,
                useProbability = ex.bool("useProbability") ?: true,
                caseSensitive = e.bool("case_sensitive") ?: ex.bool("case_sensitive"),
                matchWholeWords = ex.bool("match_whole_words"),
                excludeRecursion = ex.bool("exclude_recursion") ?: false,
                preventRecursion = ex.bool("prevent_recursion") ?: false,
                scanDepth = ex.int("scan_depth"),
            )
        }
        return Lorebook(name = b.str("name")?.ifBlank { null } ?: name, description = b.str("description") ?: "", entries = entries)
    }

    fun toCharacterBook(l: Lorebook): JsonObject = buildJsonObject {
        put("name", l.name)
        put("description", l.description)
        put("extensions", JsonObject(emptyMap()))
        putJsonArray("entries") {
            l.entries.forEachIndexed { i, e ->
                add(buildJsonObject {
                    put("id", e.uid)
                    putJsonArray("keys") { e.key.forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("secondary_keys") { e.keysecondary.forEach { add(JsonPrimitive(it)) } }
                    put("comment", e.comment)
                    put("content", e.content)
                    put("constant", e.constant)
                    put("selective", e.selective)
                    put("insertion_order", e.order)
                    put("enabled", !e.disable)
                    put("position", if (e.position == WiPosition.AFTER_CHAR) "after_char" else "before_char")
                    e.caseSensitive?.let { put("case_sensitive", it) }
                    putJsonObject("extensions") {
                        put("position", e.position); put("depth", e.depth); put("role", e.role ?: 0)
                        put("probability", e.probability); put("useProbability", e.useProbability)
                        put("selectiveLogic", e.selectiveLogic)
                        put("exclude_recursion", e.excludeRecursion); put("prevent_recursion", e.preventRecursion)
                        e.matchWholeWords?.let { put("match_whole_words", it) }
                        e.scanDepth?.let { put("scan_depth", it) }
                        put("display_index", i)
                    }
                })
            }
        }
    }

    /** Imports either a SillyTavern world file ({entries:{...}}) or a V2 character_book ({entries:[...]}). */
    fun importLorebook(text: String, fileName: String): Lorebook {
        val root = parseJsonObject(text)
        val fallbackName = root.str("name") ?: fileName.substringBeforeLast('.')
        root.obj("data")?.obj("character_book")?.let { return parseCharacterBook(it, fallbackName) }
        val entriesEl = root["entries"]
        if (entriesEl is JsonArray) return parseCharacterBook(root, fallbackName)
        val entriesObj = entriesEl as? JsonObject ?: throw IllegalArgumentException("Not a lorebook file")
        val entries = entriesObj.values.mapNotNull { runCatching { AppJson.decodeFromJsonElement(WorldEntry.serializer(), normalizeWorldEntry(it.jsonObject)) }.getOrNull() }
        return Lorebook(name = fallbackName, description = root.str("description") ?: "", entries = entries.sortedBy { it.uid })
    }

    /** ST files sometimes store keys as comma strings or role as null; normalize before decoding. */
    private fun normalizeWorldEntry(o: JsonObject): JsonObject = buildJsonObject {
        o.forEach { (k, v) ->
            when {
                (k == "key" || k == "keysecondary") && v is JsonPrimitive ->
                    put(k, buildJsonArray { v.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { add(JsonPrimitive(it)) } })
                k == "role" && v is JsonNull -> put(k, 0)
                else -> put(k, v)
            }
        }
    }

    fun exportLorebook(l: Lorebook): String {
        val root = buildJsonObject {
            put("name", l.name)
            put("description", l.description)
            putJsonObject("entries") {
                l.entries.forEachIndexed { i, e ->
                    val el = AppJson.encodeToJsonElement(WorldEntry.serializer(), e).jsonObject
                    put(e.uid.toString(), JsonObject(el + mapOf("displayIndex" to JsonPrimitive(i), "addMemo" to JsonPrimitive(true))))
                }
            }
        }
        return AppJson.encodeToString(JsonObject.serializer(), root)
    }

    /* ---------------------------------------------------------------- chats (SillyTavern JSONL) */

    private val stDate = SimpleDateFormat("MMMM d, yyyy h:mma", Locale.US)
    fun isoDate(t: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(Date(t))

    fun exportChatJsonl(meta: ChatMeta, messages: List<Message>, userName: String, charName: String): String {
        val sb = StringBuilder()
        val header = buildJsonObject {
            put("user_name", userName)
            put("character_name", charName)
            put("create_date", stDate.format(Date(meta.createdAt)))
            putJsonObject("chat_metadata") {
                put("note_prompt", meta.authorNote.content)
                put("note_interval", meta.authorNote.interval)
                put("note_position", meta.authorNote.position)
                put("note_depth", meta.authorNote.depth)
                put("note_role", roleNum(meta.authorNote.role))
                if (meta.scenarioOverride.isNotBlank()) put("scenario", meta.scenarioOverride)
                if (meta.summary.content.isNotBlank()) {
                    putJsonObject("extensions") {
                        putJsonObject("memory") {
                            put("summary", meta.summary.content)
                        }
                    }
                }
            }
        }
        sb.append(AppJson.encodeToString(JsonObject.serializer(), header)).append('\n')
        for (m in messages) {
            val o = buildJsonObject {
                put("name", m.name)
                put("is_user", m.isUser)
                put("is_system", m.hidden)
                put("send_date", stDate.format(Date(m.sendDate)))
                put("mes", m.text)
                putJsonObject("extra") {
                    if (m.reasoning.isNotEmpty()) put("reasoning", m.reasoning)
                    if (m.isNarrator) put("type", "narrator")
                    if (m.model.isNotEmpty()) put("model", m.model)
                }
                if (m.swipes.size > 1 || !m.isUser) {
                    put("swipe_id", m.swipeId)
                    putJsonArray("swipes") { m.swipes.forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("swipe_info") {
                        m.swipes.indices.forEach { i ->
                            add(buildJsonObject {
                                put("send_date", stDate.format(Date(m.sendDate)))
                                putJsonObject("extra") { m.reasonings.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let { put("reasoning", it) } }
                            })
                        }
                    }
                }
            }
            sb.append(AppJson.encodeToString(JsonObject.serializer(), o)).append('\n')
        }
        return sb.toString()
    }

    data class ImportedChat(
        val authorNote: AuthorNote,
        val scenario: String,
        val summary: String,
        val messages: List<Message>,
        val createdAt: Long,
    )

    fun importChatJsonl(text: String, characterIdForName: (String) -> String?): ImportedChat {
        val lines = text.lines().filter { it.isNotBlank() }.map { parseJsonObject(it) }
        require(lines.isNotEmpty()) { "Empty chat file" }
        var note = AuthorNote()
        var scenario = ""
        var summary = ""
        var created = System.currentTimeMillis()
        val body = if (lines.first().containsKey("user_name") || lines.first().containsKey("chat_metadata")) {
            val h = lines.first()
            h.obj("chat_metadata")?.let { md ->
                note = AuthorNote(
                    content = md.str("note_prompt") ?: "",
                    interval = md.int("note_interval") ?: 1,
                    position = md.int("note_position") ?: 1,
                    depth = md.int("note_depth") ?: 4,
                    role = roleName(md.int("note_role")),
                )
                scenario = md.str("scenario") ?: ""
                summary = md.obj("extensions")?.obj("memory")?.str("summary") ?: ""
            }
            parseDate(h["create_date"])?.let { created = it }
            lines.drop(1)
        } else lines
        val messages = body.mapNotNull { o ->
            val mes = o.str("mes") ?: return@mapNotNull null
            val extra = o.obj("extra")
            val swipes = o.arr("swipes")?.strings()?.takeIf { it.isNotEmpty() } ?: listOf(mes)
            val swipeId = (o.int("swipe_id") ?: 0).coerceIn(0, swipes.lastIndex)
            val reasonings = o.arr("swipe_info")?.map { (it as? JsonObject)?.obj("extra")?.str("reasoning") ?: "" }
                ?: listOf(extra?.str("reasoning") ?: "")
            val name = o.str("name") ?: ""
            val isUser = o.bool("is_user") ?: false
            Message(
                name = name,
                isUser = isUser,
                isNarrator = extra?.str("type") == "narrator",
                hidden = o.bool("is_system") ?: false,
                characterId = if (isUser) null else characterIdForName(name),
                sendDate = parseDate(o["send_date"]) ?: System.currentTimeMillis(),
                swipes = swipes.toMutableList().also { if (swipeId in it.indices) it[swipeId] = mes },
                swipeId = swipeId,
                reasonings = reasonings,
                model = extra?.str("model") ?: "",
            )
        }
        return ImportedChat(note, scenario, summary, messages, created)
    }

    private fun parseDate(el: JsonElement?): Long? {
        val p = el as? JsonPrimitive ?: return null
        p.longOrNull?.let { return it }
        val s = p.contentOrNull ?: return null
        val formats = listOf("MMMM d, yyyy h:mma", "MMMM d, yyyy h:mm a", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd @HH'h' mm'm' ss's' SSS'ms'", "yyyy-M-d @HH'h' mm'm' ss's' SSS'ms'")
        for (f in formats) runCatching { return SimpleDateFormat(f, Locale.US).parse(s)?.time }
        return null
    }

    /* ---------------------------------------------------------------- presets (SillyTavern OpenAI JSON) */

    fun isPresetJson(root: JsonObject): Boolean =
        root.containsKey("prompts") || root.containsKey("prompt_order") ||
            (root.containsKey("temperature") && (root.containsKey("openai_max_tokens") || root.containsKey("maxTokens")))

    fun isLorebookJson(root: JsonObject): Boolean {
        val entries = root["entries"] ?: return false
        return (entries is JsonObject || entries is JsonArray) && !root.containsKey("first_mes") && root.obj("data") == null
    }

    fun isCharacterJson(root: JsonObject): Boolean {
        val d = root.obj("data") ?: root
        return d.str("name") != null || root.str("char_name") != null || d.str("first_mes") != null || d.str("description") != null
    }

    fun importPreset(text: String, fileName: String): GenerationPreset {
        val root = parseJsonObject(text)
        // Native app export format
        if (root.obj("settings") != null) {
            return AppJson.decodeFromJsonElement(GenerationPreset.serializer(), root).copy(id = newId())
        }
        val name = root.str("name")?.ifBlank { null } ?: fileName.substringBeforeLast('.').ifBlank { "Imported Preset" }

        // Parse prompts + prompt_order (SillyTavern format)
        val rawPrompts = root.arr("prompts").orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("identifier") ?: return@mapNotNull null
            val defaultIds = setOf(
                PromptIds.MAIN, PromptIds.WI_BEFORE, PromptIds.PERSONA, PromptIds.CHAR_DESC,
                PromptIds.CHAR_PERSONALITY, PromptIds.SCENARIO, PromptIds.ENHANCE, PromptIds.NSFW,
                PromptIds.WI_AFTER, PromptIds.EXAMPLES, PromptIds.HISTORY, PromptIds.JAILBREAK,
            )
            PromptItem(
                identifier = id,
                name = o.str("name") ?: id,
                role = o.str("role") ?: "system",
                content = o.str("content") ?: "",
                marker = o.bool("marker") ?: false,
                enabled = o.bool("enabled") ?: true,
                custom = id !in defaultIds && !(o.bool("system_prompt") ?: false),
                injectionPosition = o.int("injection_position") ?: 0,
                injectionDepth = o.int("injection_depth") ?: 4,
            )
        }.associateBy { it.identifier }

        val orderArr = root.arr("prompt_order")?.mapNotNull { it as? JsonObject }?.let { orders ->
            orders.firstOrNull { it.int("character_id") == 100001 }
                ?: orders.firstOrNull { it.int("character_id") == 100000 }
                ?: orders.lastOrNull()
        }?.arr("order")

        val orderedPrompts = if (orderArr != null && rawPrompts.isNotEmpty()) {
            val seen = mutableSetOf<String>()
            val list = orderArr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = o.str("identifier") ?: return@mapNotNull null
                val base = rawPrompts[id] ?: return@mapNotNull null
                seen += id
                base.copy(enabled = o.bool("enabled") ?: base.enabled)
            } + rawPrompts.values.filter { it.identifier !in seen }
            list
        } else if (rawPrompts.isNotEmpty()) {
            rawPrompts.values.toList()
        } else {
            defaultPromptOrder()
        }

        val def = GenerationSettings()
        val rawTemp = root.num("temperature")
        val rawTopP = root.num("top_p")
        val rawTopK = root.int("top_k")
        val rawMinP = root.num("min_p")
        val rawCtx = root.int("openai_max_context") ?: root.int("max_context")
        val settings = GenerationSettings(
            temperature = (rawTemp ?: def.temperature.toDouble()).toFloat(),
            topP = (rawTopP ?: def.topP.toDouble()).toFloat(),
            topK = rawTopK ?: def.topK,
            minP = (rawMinP ?: def.minP.toDouble()).toFloat(),
            overrideTemperature = rawTemp != null,
            overrideTopP = rawTopP != null && rawTopP < 0.999,
            overrideTopK = rawTopK != null && rawTopK > 0,
            overrideMinP = rawMinP != null && rawMinP > 0.001,
            frequencyPenalty = (root.num("frequency_penalty") ?: def.frequencyPenalty.toDouble()).toFloat(),
            presencePenalty = (root.num("presence_penalty") ?: def.presencePenalty.toDouble()).toFloat(),
            repetitionPenalty = (root.num("repetition_penalty") ?: def.repetitionPenalty.toDouble()).toFloat(),
            maxTokens = root.int("openai_max_tokens") ?: root.int("max_tokens") ?: def.maxTokens,
            contextSize = rawCtx ?: def.contextSize,
            autoContextSize = rawCtx == null,
            stream = root.bool("stream_openai") ?: root.bool("stream") ?: def.stream,
            seed = root.int("seed") ?: def.seed,
            prompts = orderedPrompts,
            impersonationPrompt = root.str("impersonation_prompt") ?: def.impersonationPrompt,
            newChatPrompt = root.str("new_chat_prompt") ?: def.newChatPrompt,
            newGroupChatPrompt = root.str("new_group_chat_prompt") ?: def.newGroupChatPrompt,
            newExampleChatPrompt = root.str("new_example_chat_prompt") ?: def.newExampleChatPrompt,
            continueNudgePrompt = root.str("continue_nudge_prompt") ?: def.continueNudgePrompt,
            groupNudgePrompt = root.str("group_nudge_prompt") ?: def.groupNudgePrompt,
            sendIfEmpty = root.str("send_if_empty") ?: def.sendIfEmpty,
            assistantPrefill = root.str("assistant_prefill") ?: def.assistantPrefill,
            continuePrefill = root.bool("continue_prefill") ?: def.continuePrefill,
            squashSystemMessages = root.bool("squash_system_messages") ?: def.squashSystemMessages,
        )
        return GenerationPreset(name = name, settings = settings)
    }

    fun exportPreset(preset: GenerationPreset): String {
        val s = preset.settings
        val root = buildJsonObject {
            put("name", preset.name)
            put("temperature", s.temperature)
            put("top_p", s.topP)
            put("top_k", s.topK)
            put("min_p", s.minP)
            put("frequency_penalty", s.frequencyPenalty)
            put("presence_penalty", s.presencePenalty)
            put("repetition_penalty", s.repetitionPenalty)
            put("openai_max_tokens", s.maxTokens)
            put("openai_max_context", s.contextSize)
            put("stream_openai", s.stream)
            put("seed", s.seed)
            put("impersonation_prompt", s.impersonationPrompt)
            put("new_chat_prompt", s.newChatPrompt)
            put("new_group_chat_prompt", s.newGroupChatPrompt)
            put("new_example_chat_prompt", s.newExampleChatPrompt)
            put("continue_nudge_prompt", s.continueNudgePrompt)
            put("group_nudge_prompt", s.groupNudgePrompt)
            put("send_if_empty", s.sendIfEmpty)
            put("assistant_prefill", s.assistantPrefill)
            put("continue_prefill", s.continuePrefill)
            put("squash_system_messages", s.squashSystemMessages)
            putJsonArray("prompts") {
                s.prompts.forEach { p ->
                    add(buildJsonObject {
                        put("identifier", p.identifier)
                        put("name", p.name)
                        put("role", p.role)
                        put("content", p.content)
                        put("marker", p.marker)
                        put("system_prompt", !p.custom)
                        put("injection_position", p.injectionPosition)
                        put("injection_depth", p.injectionDepth)
                    })
                }
            }
            putJsonArray("prompt_order") {
                add(buildJsonObject {
                    put("character_id", 100001)
                    putJsonArray("order") {
                        s.prompts.forEach { p ->
                            add(buildJsonObject {
                                put("identifier", p.identifier)
                                put("enabled", p.enabled)
                            })
                        }
                    }
                })
            }
        }
        return AppJson.encodeToString(JsonObject.serializer(), root)
    }

    /* ---------------------------------------------------------------- backup */

    fun backup(root: File, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            root.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                zip.putNextEntry(ZipEntry(f.relativeTo(root).path))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun restore(root: File, input: InputStream) {
        val staging = File(root.parentFile, "tavern_restore").apply { deleteRecursively(); mkdirs() }
        var count = 0
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val target = File(staging, e.name).canonicalFile
                require(target.path.startsWith(staging.canonicalPath)) { "Bad zip entry" }
                if (e.isDirectory) target.mkdirs() else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                    count++
                }
                e = zip.nextEntry
            }
        }
        require(count > 0 && File(staging, "settings.json").exists()) { "This is not a backup made by this app" }
        root.deleteRecursively()
        staging.renameTo(root)
    }
}
