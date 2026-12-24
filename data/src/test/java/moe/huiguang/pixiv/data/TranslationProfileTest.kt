package moe.huiguang.pixiv.data

import moe.huiguang.pixiv.data.store.InMemoryKeyValueStore
import moe.huiguang.pixiv.data.store.SettingsStore
import moe.huiguang.pixiv.data.store.TranslationProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TranslationProfileTest {
    @Test fun globalPromptMigratesOnceAndSurvivesProfileChanges() {
        val kv = InMemoryKeyValueStore()
        kv.putString("translation_profiles_v1", """{"active":"b","items":[
            {"id":"a","name":"A","url":"https://a.invalid","model":"A","prompt":"old","key":"a"},
            {"id":"b","name":"B","url":"https://b.invalid","model":"B","prompt":"current","key":"b"}
        ]}""")
        val store = SettingsStore(kv)
        assertEquals("current", store.current.translationLlmPrompt)
        assertTrue(store.selectProfile("a"))
        assertEquals("current", store.current.translationLlmPrompt)
        assertFalse(store.saveProfile(store.current.translationProfiles.first().copy(name = "  ")))
        store.setTranslationLlmPrompt("global")
        assertTrue(store.deleteProfile("b"))
        assertEquals("a", store.current.activeProfileId)
        assertEquals("global", SettingsStore(kv).current.translationLlmPrompt)
        store.setTranslationLlmPrompt("")
        assertEquals("", SettingsStore(kv).current.translationLlmPrompt)
        val onlyPrompt = InMemoryKeyValueStore()
        SettingsStore(onlyPrompt).setTranslationLlmPrompt("no profile")
        assertTrue(SettingsStore(onlyPrompt).current.translationProfiles.isEmpty())
    }

    @Test fun migrateSwitchAndDelete() {
        val kv = InMemoryKeyValueStore()
        SettingsStore(kv).apply {
            setTranslationLlmBaseUrl("https://a.invalid")
            setTranslationLlmApiKey("secret-a")
            setTranslationLlmModel("model-a")
        }
        val store = SettingsStore(kv)
        val first = store.current.translationProfiles.single()
        assertTrue(store.saveProfile(TranslationProfile("", "B", "https://b.invalid", "model-b", "secret-b")))
        val second = store.current.activeProfileId
        assertFalse(store.saveProfile(first.copy(name = " b ")))
        assertFalse(store.exportSyncSettingsJson().toString().contains("secret-"))
        assertFalse(store.exportSyncSecretsJson().toString().contains("secret-a"))
        assertTrue(store.selectProfile(first.id))
        val restored = SettingsStore(kv)
        restored.applySyncSettingsJson(JSONObject().put("translationLlmBaseUrl", "https://other.invalid"))
        assertEquals("https://a.invalid", restored.current.translationLlmBaseUrl)
        assertEquals("secret-a", restored.current.translationLlmApiKey)
        assertTrue(restored.selectProfile(second))
        assertEquals("secret-b", restored.current.translationLlmApiKey)
        assertTrue(restored.deleteProfile(restored.current.activeProfileId))
        assertEquals(first.id, restored.current.activeProfileId)
        assertTrue(restored.deleteProfile(restored.current.activeProfileId))
        assertTrue(SettingsStore(kv).current.translationProfiles.isEmpty())
        assertEquals("", SettingsStore(kv).current.translationLlmApiKey)
    }
}
