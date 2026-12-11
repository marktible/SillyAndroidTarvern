package com.sillyandroid.tavern

import android.app.Application
import com.sillyandroid.tavern.api.LlmClient
import com.sillyandroid.tavern.api.OnlineImporter
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Repository
import com.sillyandroid.tavern.domain.ChatService
import com.sillyandroid.tavern.imagegen.ImageModelManager
import com.sillyandroid.tavern.imagegen.LocalImageGenService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TavernApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Services.init(this)
    }
}

/** Tiny service locator – the app is small enough not to need DI. */
object Services {
    lateinit var repo: Repository; private set
    lateinit var llm: LlmClient; private set
    lateinit var online: OnlineImporter; private set
    lateinit var chats: ChatService; private set
    lateinit var imageModels: ImageModelManager; private set
    lateinit var imageGen: LocalImageGenService; private set
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun init(app: Application) {
        repo = Repository(app)
        llm = LlmClient()
        online = OnlineImporter(app.cacheDir)
        chats = ChatService(repo)
        imageModels = ImageModelManager(app)
        imageGen = LocalImageGenService(app, repo, llm, imageModels)
        if (!repo.settings.value.onboarded) appScope.launch { seedDefaults(app) }
    }

    /** First run: ship SillyTavern's default character (Seraphina) and persona avatar. */
    private suspend fun seedDefaults(app: Application) {
        runCatching {
            if (repo.characters.value.isEmpty()) {
                val bytes = app.assets.open("default_Seraphina.png").use { it.readBytes() }
                val card = CardIO.importAny(bytes, "Seraphina.png")
                chats.saveImported(card.character, card.avatarPng, card.embeddedBook)
            }
            repo.personas.value.firstOrNull()?.let { p ->
                if (!repo.personaAvatarFile(p.id).exists()) {
                    repo.savePersonaAvatar(p.id, app.assets.open("user-default.png").use { it.readBytes() })
                }
            }
        }
        repo.updateSettings { it.copy(onboarded = true) }
    }
}
