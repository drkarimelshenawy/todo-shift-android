package com.exmore.app.v11

class NoteCipherTestApplication : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        // Local persistence/navigation tests must not open real production update dialogs.
        // Policy decoding and update-specific tests exercise their own explicit fixtures.
        com.exmore.app.appcore.AppCoreUpdatePrompt.resolvePolicy = { _, _ ->
            com.exmore.app.appcore.AppCorePolicyV2.Resolution()
        }
        val key=javax.crypto.KeyGenerator.getInstance("AES").apply {init(256)}.generateKey()
        NoteContentCipher.keyProvider={key}
        NeoNoteDraftStore.keyProvider={key}
    }
}
