/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.data.store

import org.json.JSONArray
import org.json.JSONObject

/** One encrypted record makes selection and credentials a single atomic preference. */
const val PROFILE_STORE_KEY = "translation_profiles_v1"

data class TranslationProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val apiKey: String,
) {
    override fun toString() = "TranslationProfile(id=$id)"
}

internal fun SettingsState.withProfiles(profiles: List<TranslationProfile>, selected: String): SettingsState {
    val active = profiles.singleOrNull { it.id == selected }
    require(active != null || profiles.isEmpty())
    return copy(
        translationProfiles = profiles, activeProfileId = active?.id.orEmpty(),
        translationLlmBaseUrl = active?.baseUrl.orEmpty(), translationLlmModel = active?.model.orEmpty(),
        translationLlmApiKey = active?.apiKey.orEmpty(),
    )
}

internal fun SettingsState.encodeProfiles(): String {
    val items = JSONArray()
    for (p in translationProfiles) {
        items.put(JSONObject().put("id", p.id).put("name", p.name).put("url", p.baseUrl)
            .put("model", p.model).put("key", p.apiKey))
    }
    return JSONObject().put("active", activeProfileId).put("items", items).toString()
}

internal fun SettingsState.restoreProfiles(raw: String, migrate: (SettingsState) -> Unit): SettingsState {
    val json = JSONObject(raw)
    val items = json.getJSONArray("items")
    // The former per-profile prompt is read once, only from the active legacy item.
    val active = json.getString("active")
    val oldPrompt = (0 until items.length()).asSequence().map { items.getJSONObject(it) }
        .firstOrNull { it.getString("id") == active && it.has("prompt") }?.getString("prompt")
    val restored = copy(translationLlmPrompt = oldPrompt ?: translationLlmPrompt).withProfiles(List(items.length()) {
        val p = items.getJSONObject(it)
        TranslationProfile(p.getString("id"), p.getString("name"), p.getString("url"),
            p.getString("model"), p.getString("key"))
    }, active)
    if (oldPrompt != null) migrate(restored)
    return restored
}
