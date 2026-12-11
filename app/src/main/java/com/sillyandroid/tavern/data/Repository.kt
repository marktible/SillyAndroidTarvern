package com.sillyandroid.tavern.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/**
 * File-backed storage. Everything lives under filesDir/tavern as small JSON files so that
 * data is easy to back up and to convert to / from SillyTavern formats.
 */
class Repository(context: Context) {
    val root = File(context.filesDir, "tavern").apply { mkdirs() }
    private val charDir = File(root, "characters").apply { mkdirs() }
    private val avatarDir = File(root, "avatars").apply { mkdirs() }
    private val personaAvatarDir = File(root, "persona_avatars").apply { mkdirs() }
    private val groupDir = File(root, "groups").apply { mkdirs() }
    private val chatDir = File(root, "chats").apply { mkdirs() }
    private val loreDir = File(root, "lorebooks").apply { mkdirs() }
    val generatedImagesDir = File(root, "generated_images").apply { mkdirs() }
    private val settingsFile = File(root, "settings.json")
    private val personasFile = File(root, "personas.json")
    private val connectionsFile = File(root, "connections.json")
    private val presetsFile = File(root, "presets.json")

    private val ioLock = Mutex()

    private val _characters = MutableStateFlow<List<Character>>(emptyList())
    val characters: StateFlow<List<Character>> = _characters.asStateFlow()

    private val _groups = MutableStateFlow<List<Group>>(emptyList())
    val groups: StateFlow<List<Group>> = _groups.asStateFlow()

    private val _chats = MutableStateFlow<List<ChatMeta>>(emptyList())
    val chats: StateFlow<List<ChatMeta>> = _chats.asStateFlow()

    private val _personas = MutableStateFlow<List<Persona>>(emptyList())
    val personas: StateFlow<List<Persona>> = _personas.asStateFlow()

    private val _connections = MutableStateFlow<List<ConnectionProfile>>(emptyList())
    val connections: StateFlow<List<ConnectionProfile>> = _connections.asStateFlow()

    private val _presets = MutableStateFlow<List<GenerationPreset>>(emptyList())
    val presets: StateFlow<List<GenerationPreset>> = _presets.asStateFlow()

    private val _lorebooks = MutableStateFlow<List<Lorebook>>(emptyList())
    val lorebooks: StateFlow<List<Lorebook>> = _lorebooks.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        loadAll()
    }

    /* ------------------------------------------------------------------ loading */

    fun loadAll() {
        _characters.value = charDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { AppJson.decodeFromString(Character.serializer(), it.readText()) }.getOrNull() }
        _groups.value = groupDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { AppJson.decodeFromString(Group.serializer(), it.readText()) }.getOrNull() }
        _chats.value = chatDir.listFiles { f -> f.name.endsWith(".meta.json") }.orEmpty()
            .mapNotNull { runCatching { AppJson.decodeFromString(ChatMeta.serializer(), it.readText()) }.getOrNull() }
        _lorebooks.value = loreDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { AppJson.decodeFromString(Lorebook.serializer(), it.readText()) }.getOrNull() }
            .sortedBy { it.name.lowercase() }
        _personas.value = readList(personasFile, Persona.serializer()) ?: emptyList()
        _connections.value = readList(connectionsFile, ConnectionProfile.serializer()) ?: emptyList()
        _presets.value = readList(presetsFile, GenerationPreset.serializer()) ?: emptyList()
        _settings.value = runCatching {
            AppJson.decodeFromString(AppSettings.serializer(), settingsFile.readText())
        }.getOrDefault(AppSettings())

        // First run defaults
        if (_personas.value.isEmpty()) {
            val p = Persona(name = "User")
            _personas.value = listOf(p)
            writeListSync(personasFile, Persona.serializer(), _personas.value)
            _settings.update { it.copy(defaultPersonaId = p.id) }
            writeSettingsSync()
        }
        if (_presets.value.isEmpty()) {
            val p = GenerationPreset(name = "Default")
            _presets.value = listOf(p)
            writeListSync(presetsFile, GenerationPreset.serializer(), _presets.value)
            _settings.update { it.copy(activePresetId = p.id) }
            writeSettingsSync()
        }
    }

    private fun <T> readList(file: File, ser: kotlinx.serialization.KSerializer<T>): List<T>? =
        if (!file.exists()) null else runCatching {
            AppJson.decodeFromString(ListSerializer(ser), file.readText())
        }.getOrNull()

    private fun <T> writeListSync(file: File, ser: kotlinx.serialization.KSerializer<T>, list: List<T>) =
        atomicWrite(file, AppJson.encodeToString(ListSerializer(ser), list))

    private fun writeSettingsSync() = atomicWrite(settingsFile, AppJson.encodeToString(AppSettings.serializer(), _settings.value))

    private fun atomicWrite(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    private suspend fun io(block: () -> Unit) = withContext(Dispatchers.IO) { ioLock.withLock { block() } }

    /* ------------------------------------------------------------------ settings */

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update(transform)
        io { writeSettingsSync() }
    }

    /* ------------------------------------------------------------------ characters */

    fun character(id: String?): Character? = _characters.value.firstOrNull { it.id == id }
    fun avatarFile(characterId: String): File = File(avatarDir, "$characterId.png")
    fun personaAvatarFile(personaId: String): File = File(personaAvatarDir, "$personaId.png")
    fun generatedImageFile(fileName: String): File = File(generatedImagesDir, fileName)

    suspend fun saveGeneratedImage(png: ByteArray): String {
        val name = "img_${System.currentTimeMillis()}_${newId().take(6)}.png"
        io { generatedImageFile(name).writeBytes(png) }
        return name
    }

    suspend fun saveCharacter(c: Character) {
        _characters.update { list -> if (list.any { it.id == c.id }) list.map { if (it.id == c.id) c else it } else list + c }
        io { atomicWrite(File(charDir, "${c.id}.json"), AppJson.encodeToString(Character.serializer(), c)) }
    }

    suspend fun saveCharacterAvatar(characterId: String, png: ByteArray) {
        io { avatarFile(characterId).writeBytes(png) }
        character(characterId)?.let { saveCharacter(it.copy(avatarVersion = System.currentTimeMillis())) }
    }

    suspend fun deleteCharacter(id: String, deleteChats: Boolean = true) {
        _characters.update { list -> list.filterNot { it.id == id } }
        io {
            File(charDir, "$id.json").delete()
            avatarFile(id).delete()
        }
        if (deleteChats) _chats.value.filter { it.characterId == id }.forEach { deleteChat(it.id) }
        // Remove from groups
        _groups.value.filter { id in it.memberIds }.forEach { g -> saveGroup(g.copy(memberIds = g.memberIds - id)) }
    }

    /* ------------------------------------------------------------------ groups */

    fun group(id: String?): Group? = _groups.value.firstOrNull { it.id == id }

    suspend fun saveGroup(g: Group) {
        _groups.update { list -> if (list.any { it.id == g.id }) list.map { if (it.id == g.id) g else it } else list + g }
        io { atomicWrite(File(groupDir, "${g.id}.json"), AppJson.encodeToString(Group.serializer(), g)) }
    }

    suspend fun deleteGroup(id: String) {
        _groups.update { list -> list.filterNot { it.id == id } }
        io { File(groupDir, "$id.json").delete() }
        _chats.value.filter { it.groupId == id }.forEach { deleteChat(it.id) }
    }

    /* ------------------------------------------------------------------ chats */

    fun chatMeta(id: String?): ChatMeta? = _chats.value.firstOrNull { it.id == id }

    fun chatsFor(characterId: String?, groupId: String?): List<ChatMeta> = _chats.value
        .filter { (characterId != null && it.characterId == characterId) || (groupId != null && it.groupId == groupId) }
        .sortedByDescending { it.updatedAt }

    suspend fun loadMessages(chatId: String): List<Message> = withContext(Dispatchers.IO) {
        val f = File(chatDir, "$chatId.messages.json")
        if (!f.exists()) emptyList() else runCatching {
            AppJson.decodeFromString(ListSerializer(Message.serializer()), f.readText())
        }.getOrDefault(emptyList())
    }

    suspend fun saveChat(meta: ChatMeta, messages: List<Message>, touch: Boolean = true) {
        val last = messages.lastOrNull { !it.isNarrator }
        val updated = meta.copy(
            updatedAt = if (touch) System.currentTimeMillis() else meta.updatedAt,
            messageCount = messages.size,
            lastMessage = last?.text?.take(160)?.replace('\n', ' ') ?: "",
        )
        _chats.update { list -> if (list.any { it.id == updated.id }) list.map { if (it.id == updated.id) updated else it } else list + updated }
        io {
            atomicWrite(File(chatDir, "${updated.id}.messages.json"), AppJson.encodeToString(ListSerializer(Message.serializer()), messages))
            atomicWrite(File(chatDir, "${updated.id}.meta.json"), AppJson.encodeToString(ChatMeta.serializer(), updated))
        }
    }

    suspend fun saveChatMeta(meta: ChatMeta) {
        _chats.update { list -> if (list.any { it.id == meta.id }) list.map { if (it.id == meta.id) meta else it } else list + meta }
        io { atomicWrite(File(chatDir, "${meta.id}.meta.json"), AppJson.encodeToString(ChatMeta.serializer(), meta)) }
    }

    suspend fun deleteChat(id: String) {
        _chats.update { list -> list.filterNot { it.id == id } }
        io {
            File(chatDir, "$id.meta.json").delete()
            File(chatDir, "$id.messages.json").delete()
        }
    }

    /* ------------------------------------------------------------------ personas */

    fun persona(id: String?): Persona? = _personas.value.firstOrNull { it.id == id }

    suspend fun savePersona(p: Persona) {
        _personas.update { list -> if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p }
        io { writeListSync(personasFile, Persona.serializer(), _personas.value) }
    }

    suspend fun savePersonaAvatar(personaId: String, png: ByteArray) {
        io { personaAvatarFile(personaId).writeBytes(png) }
        persona(personaId)?.let { savePersona(it.copy(avatarVersion = System.currentTimeMillis())) }
    }

    suspend fun deletePersona(id: String) {
        _personas.update { list -> list.filterNot { it.id == id } }
        io {
            writeListSync(personasFile, Persona.serializer(), _personas.value)
            personaAvatarFile(id).delete()
        }
    }

    /* ------------------------------------------------------------------ connections */

    suspend fun saveConnection(c: ConnectionProfile) {
        _connections.update { list -> if (list.any { it.id == c.id }) list.map { if (it.id == c.id) c else it } else list + c }
        io { writeListSync(connectionsFile, ConnectionProfile.serializer(), _connections.value) }
        if (_settings.value.activeConnectionId == null || connection(_settings.value.activeConnectionId) == null) {
            updateSettings { it.copy(activeConnectionId = c.id) }
        }
    }

    fun connection(id: String?): ConnectionProfile? = _connections.value.firstOrNull { it.id == id }

    suspend fun deleteConnection(id: String) {
        _connections.update { list -> list.filterNot { it.id == id } }
        io { writeListSync(connectionsFile, ConnectionProfile.serializer(), _connections.value) }
        if (_settings.value.activeConnectionId == id) {
            updateSettings { it.copy(activeConnectionId = _connections.value.firstOrNull()?.id) }
        }
    }

    /* ------------------------------------------------------------------ presets */

    fun activePreset(): GenerationPreset =
        _presets.value.firstOrNull { it.id == _settings.value.activePresetId } ?: _presets.value.firstOrNull() ?: GenerationPreset()

    suspend fun savePreset(p: GenerationPreset) {
        _presets.update { list -> if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p }
        io { writeListSync(presetsFile, GenerationPreset.serializer(), _presets.value) }
    }

    suspend fun deletePreset(id: String) {
        if (_presets.value.size <= 1) return
        _presets.update { list -> list.filterNot { it.id == id } }
        io { writeListSync(presetsFile, GenerationPreset.serializer(), _presets.value) }
        if (_settings.value.activePresetId == id) updateSettings { it.copy(activePresetId = _presets.value.first().id) }
    }

    /* ------------------------------------------------------------------ lorebooks */

    fun lorebook(id: String?): Lorebook? = _lorebooks.value.firstOrNull { it.id == id }

    suspend fun saveLorebook(l: Lorebook) {
        _lorebooks.update { list ->
            (if (list.any { it.id == l.id }) list.map { if (it.id == l.id) l else it } else list + l).sortedBy { it.name.lowercase() }
        }
        io { atomicWrite(File(loreDir, "${l.id}.json"), AppJson.encodeToString(Lorebook.serializer(), l)) }
    }

    suspend fun deleteLorebook(id: String) {
        _lorebooks.update { list -> list.filterNot { it.id == id } }
        io { File(loreDir, "$id.json").delete() }
        _characters.value.filter { id in it.lorebookIds }.forEach { saveCharacter(it.copy(lorebookIds = it.lorebookIds - id)) }
        if (id in _settings.value.worldInfo.activeGlobalIds) {
            updateSettings { s -> s.copy(worldInfo = s.worldInfo.copy(activeGlobalIds = s.worldInfo.activeGlobalIds - id)) }
        }
    }
}
