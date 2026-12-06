package com.sillyandroid.tavern.domain

import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.data.Group
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.data.Repository
import com.sillyandroid.tavern.data.newId
import com.sillyandroid.tavern.engine.MacroContext
import com.sillyandroid.tavern.engine.Macros
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Chat-level operations shared by several screens. */
class ChatService(private val repo: Repository) {

    fun personaFor(chat: ChatMeta?): Persona =
        repo.persona(chat?.personaId) ?: repo.persona(repo.settings.value.defaultPersonaId) ?: repo.personas.value.firstOrNull() ?: Persona()

    fun defaultTitle(name: String): String =
        "$name - " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

    private fun greetingMessage(c: Character, persona: Persona): Message? {
        val greetings = (listOf(c.firstMes) + c.alternateGreetings).filter { it.isNotBlank() }
        if (greetings.isEmpty()) return null
        val ctx = MacroContext(user = persona.name, char = c.name, description = c.description, personality = c.personality, scenario = c.scenario, persona = persona.description)
        return Message(
            name = c.name,
            characterId = c.id,
            swipes = greetings.map { Macros.substitute(it.trim(), ctx) },
            swipeId = 0,
        )
    }

    /** Creates a fresh chat with the character's greeting (+ alternate greetings as swipes). */
    suspend fun newCharacterChat(characterId: String): String {
        val c = repo.character(characterId) ?: error("Character not found")
        val persona = personaFor(null)
        val meta = ChatMeta(title = defaultTitle(c.name), characterId = c.id)
        val messages = listOfNotNull(greetingMessage(c, persona))
        repo.saveChat(meta, messages)
        return meta.id
    }

    suspend fun newGroupChat(groupId: String): String {
        val g = repo.group(groupId) ?: error("Group not found")
        val persona = personaFor(null)
        val meta = ChatMeta(title = defaultTitle(g.name), groupId = g.id)
        val messages = g.memberIds.filterNot { it in g.disabledMemberIds }
            .mapNotNull { repo.character(it) }
            .mapNotNull { greetingMessage(it, persona) }
        repo.saveChat(meta, messages)
        return meta.id
    }

    /** Opens the most recent chat (SillyTavern behaviour) or starts a new one. */
    suspend fun openCharacter(characterId: String): String =
        repo.chatsFor(characterId, null).firstOrNull()?.id ?: newCharacterChat(characterId)

    suspend fun openGroup(groupId: String): String =
        repo.chatsFor(null, groupId).firstOrNull()?.id ?: newGroupChat(groupId)

    /** Creates a new chat containing messages up to and including [upToIndex]. */
    suspend fun branch(chatId: String, upToIndex: Int): String {
        val meta = repo.chatMeta(chatId) ?: error("Chat not found")
        val msgs = repo.loadMessages(chatId)
        val newMeta = meta.copy(id = newId(), title = "Branch of ${meta.title}".take(80), createdAt = System.currentTimeMillis())
        repo.saveChat(newMeta, msgs.take(upToIndex + 1).map { it.copy(id = newId()) })
        return newMeta.id
    }

    suspend fun duplicateCharacter(c: Character): Character {
        val copy = c.copy(id = newId(), name = c.name + " (copy)", createdAt = System.currentTimeMillis(), fav = false)
        repo.saveCharacter(copy)
        val av = repo.avatarFile(c.id)
        if (av.exists()) repo.saveCharacterAvatar(copy.id, av.readBytes())
        return copy
    }

    /** Saves an imported card, creating its embedded lorebook if present. */
    suspend fun saveImported(c: Character, avatar: ByteArray?, book: Lorebook?): Character {
        var ch = c
        if (book != null && book.entries.isNotEmpty()) {
            val lb = book.copy(id = newId())
            repo.saveLorebook(lb)
            ch = ch.copy(lorebookIds = ch.lorebookIds + lb.id)
        }
        repo.saveCharacter(ch)
        if (avatar != null) repo.saveCharacterAvatar(ch.id, avatar)
        return ch
    }

    fun groupMembers(g: Group): List<Character> = g.memberIds.mapNotNull { repo.character(it) }
}
