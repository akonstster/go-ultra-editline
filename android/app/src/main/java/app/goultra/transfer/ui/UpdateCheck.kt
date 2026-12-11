package app.goultra.transfer.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** One release of this project on GitHub, as the update check sees it. */
data class UpdateInfo(
    val tag: String,
    val name: String,
    val pageUrl: String,
    val apkUrl: String?,
    val prerelease: Boolean,
)

/**
 * The in-app update check: the app asks its own repository on GitHub and offers a newer build of its channel.
 *
 * The branch matters. A version with a dash (`0.17-alpha3`) is a build of the `universal` branch, and GitHub keeps
 * those as **pre-releases**; a version without one (`0.16`) is the stable line. So an alpha build looks at
 * pre-releases *and* at a newer stable, while a stable build only ever sees stable ones. A stable release of the
 * same 0.x line beats its alphas (0.17 > 0.17-alpha3).
 */
object UpdateCheck {
    private const val API = "https://api.github.com/repos/akonstster/go-ultra-editline/releases?per_page=30"
    private val versionPattern = Regex("""v?(\d+)\.(\d+)(?:\.(\d+))?(?:-([A-Za-z]+)(\d+)?)?""")

    private data class Version(
        val major: Int = 0,
        val minor: Int = 0,
        val patch: Int = 0,
        val stable: Boolean = false,
        val prereleaseNumber: Int = 0,
    ) : Comparable<Version> {
        override fun compareTo(other: Version): Int =
            compareValuesBy(this, other, Version::major, Version::minor, Version::patch, Version::stable, Version::prereleaseNumber)
    }

    /** An alpha (any dash-carrying) build: the `universal` channel. */
    fun isAlpha(version: String): Boolean = version.contains('-')

    // Older releases used two components, so their patch component defaults to zero.
    private fun versionOf(version: String): Version {
        val match = versionPattern.matchEntire(version) ?: return Version()
        val (major, minor, patch, channel, number) = match.destructured
        return Version(
            major = major.toIntOrNull() ?: 0,
            minor = minor.toIntOrNull() ?: 0,
            patch = patch.toIntOrNull() ?: 0,
            stable = channel.isEmpty(),
            prereleaseNumber = number.toIntOrNull() ?: 0,
        )
    }

    fun isNewer(current: String, candidate: String): Boolean = versionOf(candidate) > versionOf(current)

    /** Each check waits for the foreground. Only the startup check has a retry sequence. */
    internal suspend fun runAutomaticChecks(
        wait: suspend (Long) -> Unit = { delay(it) },
        checkWhenForeground: suspend () -> Boolean,
    ) {
        for (pause in listOf(3_000L, 5_000L, 15_000L)) {
            wait(pause)
            if (checkWhenForeground()) break
        }
        while (true) {
            wait(3_600_000L)
            checkWhenForeground()
        }
    }

    fun shouldOfferAutomatically(
        tag: String,
        skippedTag: String?,
        deferredTag: String?,
        deferredUntil: Long,
        now: Long,
    ): Boolean = tag != skippedTag && (tag != deferredTag || now >= deferredUntil)

    /** The release worth offering to [current], or null when nothing of its channel is newer. */
    fun best(releases: List<UpdateInfo>, current: String, alpha: Boolean): UpdateInfo? =
        releases.filter { alpha || !it.prerelease }
            .maxByOrNull { versionOf(it.tag) }
            ?.takeIf { isNewer(current, it.tag) }

    /** `GET /releases` — the releases of the repository (no token needed: the repo is public). Null when offline. */
    suspend fun fetch(): List<UpdateInfo>? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "go-ultra-editline-update-check")
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                parse(conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /** The releases of a `GET /releases` body (an unexpected shape gives an empty list). */
    fun parse(json: String): List<UpdateInfo> {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val tag = o.optString("tag_name").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val assets = o.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0))
                .mapNotNull { assets?.optJSONObject(it)?.optString("browser_download_url")?.takeIf { u -> u.endsWith(".apk") } }
                .firstOrNull()
            UpdateInfo(
                tag = tag,
                name = o.optString("name"),
                pageUrl = o.optString("html_url"),
                apkUrl = apk,
                prerelease = o.optBoolean("prerelease"),
            )
        }
    }
}
