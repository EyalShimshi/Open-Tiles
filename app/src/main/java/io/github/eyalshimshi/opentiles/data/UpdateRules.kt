package io.github.eyalshimshi.opentiles.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Open Tiles' own updates while it's shared as an APK (D-51): which GitHub release is newer than the app. Pure, so it's
 * unit-tested. They rely on the names `build.yml` gives releases:
 * - every push to `main`: a pre-release tagged `build-N` with `open-tiles-N.apk`, whose notes name the version
 *   ("Development build N (version 0.5.N) of commit …");
 * - an official release: tagged `vX.Y.Z`, with `open-tiles-vX.Y.Z.apk` and `mapping-N.zip`.
 *
 * N is the CI run number, which is the app's `versionCode`: a release is newer when its N is bigger.
 */
object UpdateRules {
    /**
     * False for a Google Play build: Play updates apps itself, and its policy doesn't let an app update itself any
     * other way (MAINTAINING.md). False turns off the checks, the Home card and the Settings rows.
     */
    const val SELF_UPDATE = true

    /** The newest releases, pre-releases included (GitHub's "latest" leaves them out). GitHub allows 60 calls an hour. */
    const val RELEASES_URL = "https://api.github.com/repos/EyalShimshi/Open-Tiles/releases?per_page=20"

    /** Where the releases' files are: *Update* opens nothing else. */
    const val DOWNLOAD_PREFIX = "https://github.com/EyalShimshi/Open-Tiles/releases/download/"

    /** The releases page, for a release whose own page GitHub didn't give. */
    const val RELEASES_PAGE = "https://github.com/EyalShimshi/Open-Tiles/releases"

    /** How often Open Tiles asks GitHub by itself. */
    const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000

    /** After a check that got no answer, how long Open Tiles waits before asking again by itself. */
    const val RETRY_AFTER_FAILURE_MS = 60L * 60 * 1000

    /** The APK is about 42 MB; anything far bigger isn't one of ours. */
    const val MAX_APK_BYTES = 150L * 1024 * 1024

    /** GitHub's list of 20 releases is a few hundred KB at most; more isn't read. */
    const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024

    data class Release(
        /** N: the version code of the app it installs. */
        val build: Int,
        /** As the app shows its own, like "0.5.123"; null when the release doesn't say. */
        val versionName: String?,
        val apkUrl: String,
        val apkBytes: Long,
        /** The release's page, with what's new. */
        val pageUrl: String,
    )

    private val buildTag = Regex("""^build-(\d{1,9})$""")
    private val versionTag = Regex("""^v(\d{1,4}(?:\.\d{1,9}){1,3}(?:-[0-9A-Za-z.]{1,20})?)$""")
    private val mappingAsset = Regex("""^mapping-(\d{1,9})\.zip$""")
    private val bodyVersion = Regex("""\(version (\d{1,4}(?:\.\d{1,9}){1,3})\)""")

    /** N from `build-N`, or null for any other tag. */
    fun buildNumber(tag: String?): Int? = tag?.trim()?.let { buildTag.find(it) }?.groupValues?.get(1)?.toIntOrNull()

    /**
     * The newest release with its APK in GitHub's list of releases ([json]), or null when there's none or the list
     * can't be read. Drafts, releases without their APK and files that aren't on our releases are skipped.
     */
    fun newest(json: String?): Release? = parse(json).maxByOrNull { it.build }

    /** Every usable release in GitHub's list of releases ([json]); empty when it can't be read. */
    fun parse(json: String?): List<Release> {
        if (json.isNullOrBlank()) return emptyList()
        val list = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonArray ?: return emptyList()
        return list.mapNotNull { (it as? JsonObject)?.let(::release) }
    }

    private fun release(release: JsonObject): Release? {
        if (release.bool("draft") == true) return null
        val tag = release.str("tag_name")?.trim() ?: return null
        val assets = (release["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val build: Int
        val versionName: String?
        val apkName: String
        val development = buildNumber(tag)
        if (development != null) {
            build = development
            apkName = "open-tiles-$build.apk"
            // Development versions are 0.<minor>.<N>: a version that doesn't end in N isn't this build's.
            versionName = release.str("body")?.let { bodyVersion.find(it) }?.groupValues?.get(1)
                ?.takeIf { it.substringAfterLast('.') == build.toString() }
        } else {
            val version = versionTag.find(tag)?.groupValues?.get(1) ?: return null
            // An official release's run number is in its mapping file's name.
            build = assets.firstNotNullOfOrNull { asset -> asset.str("name")?.let { mappingAsset.find(it) } }
                ?.groupValues?.get(1)?.toIntOrNull() ?: return null
            apkName = "open-tiles-$tag.apk"
            versionName = version
        }
        val apk = assets.firstOrNull { it.str("name") == apkName } ?: return null
        if (apk.str("state").let { it != null && it != "uploaded" }) return null
        val url = apk.str("browser_download_url")?.takeIf { isOurDownload(it) && it.endsWith("/$apkName") } ?: return null
        val bytes = apk.long("size")?.takeIf { it in 1..MAX_APK_BYTES } ?: return null
        return Release(
            build = build,
            versionName = versionName,
            apkUrl = url,
            apkBytes = bytes,
            pageUrl = release.str("html_url")?.takeIf { isOurPage(it) } ?: "$RELEASES_PAGE/tag/$tag",
        )
    }

    /** [release] is newer than the app at [versionCode]. */
    fun isNewer(release: Release?, versionCode: Long): Boolean = release != null && release.build > versionCode

    /**
     * A day went by since GitHub last answered (or the clock went back), and an hour since a check that got no answer
     * ([lastFailureMs]; 0 when there was none).
     */
    fun dueForCheck(lastCheckMs: Long, nowMs: Long, lastFailureMs: Long = 0L): Boolean =
        nowMs - lastCheckMs !in 0 until CHECK_EVERY_MS &&
            (lastFailureMs <= 0L || nowMs - lastFailureMs !in 0 until RETRY_AFTER_FAILURE_MS)

    /** A file of our releases on GitHub: the only place updates come from. */
    fun isOurDownload(url: String): Boolean = url.startsWith(DOWNLOAD_PREFIX) && isPlainUrl(url)

    private fun isOurPage(url: String): Boolean = url.startsWith("$RELEASES_PAGE/") && isPlainUrl(url)

    private fun isPlainUrl(url: String): Boolean =
        url.length <= 300 && !url.contains("..") && url.none { it.isWhitespace() || it == '?' || it == '#' || it == '@' || it == '\\' }

    /**
     * What *Update* opens in the browser: the release's APK, which the browser downloads; or, should that link not be
     * one of ours, the release's page, where the APK is too.
     */
    fun downloadUrl(release: Release): String = release.apkUrl.takeIf { isOurDownload(it) } ?: release.pageUrl

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
}
