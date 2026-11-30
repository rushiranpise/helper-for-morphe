package dev.rushi.apkdownloadhelper.ui.shared.contributors

import dev.rushi.apkdownloadhelper.updater.MorpheArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray

internal data class Contributor(
    val login: String,
    val contributions: Int?,
    val avatarUrl: String = "https://github.com/$login.png?size=160",
    val profileUrl: String = "https://github.com/$login"
)

/** Reads a repo's contributors from the public GitHub API; keeps the result for the session. */
internal object ContributorsRepository {

    @Volatile
    var cached: List<Contributor>? = null
        private set

    /** @return the contributors, or null when the request or parsing fails. */
    suspend fun fetch(repoSlug: String): List<Contributor>? = withContext(Dispatchers.IO) {
        val result: List<Contributor>? = try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$repoSlug/contributors?per_page=100")
                .header("Accept", "application/vnd.github+json")
                .build()
            MorpheArchive.http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    null
                } else {
                    parse(response.body.string())
                }
            }
        } catch (e: Exception) {
            null
        }
        if (result != null) cached = result
        result
    }

    private fun parse(json: String): List<Contributor> {
        val array = JSONArray(json)
        val list = ArrayList<Contributor>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            // Skips bots such as dependabot
            if (item.optString("type") != "User") continue
            val login: String = item.optString("login", "")
            if (login.isBlank()) continue

            val count: Int = item.optInt("contributions", 0)
            val apiAvatar: String = item.optString("avatar_url", "")
            val avatar: String = if (apiAvatar.isNotBlank()) {
                "$apiAvatar&s=160"
            } else {
                "https://github.com/$login.png?size=160"
            }

            list.add(
                Contributor(
                    login = login,
                    contributions = if (count > 0) count else null,
                    avatarUrl = avatar
                )
            )
        }
        return list
    }
}