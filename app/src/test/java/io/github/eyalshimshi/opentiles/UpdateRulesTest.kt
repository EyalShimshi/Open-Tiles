package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.data.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateRulesTest {

    private val download = "https://github.com/EyalShimshi/Open-Tiles/releases/download"

    private fun asset(name: String, url: String = "$download/TAG/$name", size: Long = 42_000_000, state: String = "uploaded") =
        """{"name":"$name","state":"$state","size":$size,"browser_download_url":"$url","download_count":3}"""

    private fun release(tag: String, assets: List<String>, body: String = "", draft: Boolean = false, prerelease: Boolean = true) =
        """{"tag_name":"$tag","name":"Open Tiles $tag","draft":$draft,"prerelease":$prerelease,
            "html_url":"https://github.com/EyalShimshi/Open-Tiles/releases/tag/$tag","body":"$body",
            "assets":[${assets.joinToString(",") { it.replace("TAG", tag) }}]}"""

    private fun build(n: Int, body: String = "Development build $n (version 0.5.$n) of commit abc.") =
        release("build-$n", listOf(asset("open-tiles-$n.apk"), asset("mapping-$n.zip", size = 900_000)), body)

    private fun list(vararg releases: String) = "[${releases.joinToString(",")}]"

    @Test
    fun newestDevelopmentBuildWithItsVersionFromTheNotes() {
        val newest = UpdateRules.newest(list(build(120), build(123), build(121)))!!
        assertEquals(123, newest.build)
        assertEquals("0.5.123", newest.versionName)
        assertEquals("$download/build-123/open-tiles-123.apk", newest.apkUrl)
        assertEquals(42_000_000L, newest.apkBytes)
        assertEquals("https://github.com/EyalShimshi/Open-Tiles/releases/tag/build-123", newest.pageUrl)
        assertEquals(newest.apkUrl, UpdateRules.downloadUrl(newest))
    }

    @Test
    fun buildsBeforeTheVersionWasInTheNotesHaveNoVersionName() {
        val old = UpdateRules.newest(list(build(119, body = "Development build 119 of commit abc.")))!!
        assertEquals(119, old.build)
        assertNull(old.versionName)
        // A version that isn't this build's (0.x.N) is ignored.
        assertNull(UpdateRules.newest(list(build(119, body = "Development build 119 (version 0.5.118)")))!!.versionName)
    }

    @Test
    fun officialReleaseTakesItsBuildFromTheMappingFile() {
        val tagged = release(
            "v0.5.0",
            listOf(asset("open-tiles-v0.5.0.apk"), asset("mapping-130.zip", size = 900_000)),
            body = "Install it. What's new: version 9.9.9 of something",
            prerelease = false,
        )
        val newest = UpdateRules.newest(list(build(129), tagged))!!
        assertEquals(130, newest.build)
        assertEquals("0.5.0", newest.versionName)
        assertEquals("$download/v0.5.0/open-tiles-v0.5.0.apk", newest.apkUrl)
        // Without its mapping file, an official release's build is unknown: skipped.
        val noMapping = release("v0.6.0", listOf(asset("open-tiles-v0.6.0.apk")))
        assertEquals(129, UpdateRules.newest(list(build(129), noMapping))!!.build)
    }

    @Test
    fun realGitHubAnswerIsRead() {
        // Trimmed from GitHub's answer, with the fields it has that we don't use.
        val json = """
            [{"url":"https://api.github.com/repos/EyalShimshi/Open-Tiles/releases/1","id":1,
              "author":{"login":"github-actions[bot]","id":41898282},
              "html_url":"https://github.com/EyalShimshi/Open-Tiles/releases/tag/build-57",
              "tag_name":"build-57","target_commitish":"0123abcd","name":"Open Tiles build 57",
              "draft":false,"immutable":false,"prerelease":true,"created_at":"2026-12-12T10:00:00Z",
              "published_at":"2026-12-12T10:05:00Z",
              "assets":[
                {"url":"https://api.github.com/repos/EyalShimshi/Open-Tiles/releases/assets/2","id":2,
                 "name":"mapping-57.zip","label":"","content_type":"application/zip","state":"uploaded",
                 "size":912345,"digest":"sha256:00","download_count":1,
                 "browser_download_url":"https://github.com/EyalShimshi/Open-Tiles/releases/download/build-57/mapping-57.zip"},
                {"url":"https://api.github.com/repos/EyalShimshi/Open-Tiles/releases/assets/3","id":3,
                 "name":"open-tiles-57.apk","label":"","content_type":"application/vnd.android.package-archive",
                 "state":"uploaded","size":43871234,"digest":"sha256:11","download_count":4,
                 "browser_download_url":"https://github.com/EyalShimshi/Open-Tiles/releases/download/build-57/open-tiles-57.apk"}],
              "tarball_url":"https://api.github.com/repos/EyalShimshi/Open-Tiles/tarball/build-57",
              "body":"Development build 57 (version 0.5.57) of commit 0123abcd.\nInstall: open this page on your phone and tap `open-tiles-57.apk`, or run\n`adb install -r open-tiles-57.apk` on a computer.\n`mapping-57.zip` decodes crash reports from this build.\n"}]
        """.trimIndent()
        val newest = UpdateRules.newest(json)!!
        assertEquals(57, newest.build)
        assertEquals("0.5.57", newest.versionName)
        assertEquals(43_871_234L, newest.apkBytes)
    }

    @Test
    fun wrongFilesAndUrlsAreRejected() {
        fun only(release: String) = UpdateRules.newest(list(release))
        // Another repository, a lookalike host, plain http, a path trick, a query: never offered.
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "https://github.com/someone/Open-Tiles/releases/download/build-200/open-tiles-200.apk")))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "https://github.com.evil.example/EyalShimshi/Open-Tiles/releases/download/build-200/open-tiles-200.apk")))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "http://github.com/EyalShimshi/Open-Tiles/releases/download/build-200/open-tiles-200.apk")))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "$download/build-200/../../../x/open-tiles-200.apk")))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "$download/build-200/open-tiles-200.apk?x=1")))))
        // The link must be the APK it names.
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", url = "$download/build-200/other.apk")))))
        // An APK of another build, or a file that isn't the APK.
        assertNull(only(release("build-200", listOf(asset("open-tiles-199.apk")))))
        assertNull(only(release("build-200", listOf(asset("mapping-200.zip")))))
        // Too big, empty, or not fully uploaded.
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", size = 400L * 1024 * 1024)))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", size = 0)))))
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk", state = "starter")))))
        // Drafts and other tags.
        assertNull(only(release("build-200", listOf(asset("open-tiles-200.apk")), draft = true)))
        assertNull(only(release("nightly-200", listOf(asset("open-tiles-200.apk")))))
        // Answers that aren't a list of releases.
        assertNull(UpdateRules.newest(null))
        assertNull(UpdateRules.newest(""))
        assertNull(UpdateRules.newest("""{"message":"API rate limit exceeded"}"""))
        assertNull(UpdateRules.newest("<html>"))
        // A bad release doesn't hide a good one.
        assertEquals(150, UpdateRules.newest(list(build(150), release("build-200", listOf(asset("open-tiles-200.apk", size = 0)))))!!.build)
    }

    @Test
    fun aPageThatIsNotOursFallsBackToTheReleasesPage() {
        val json = list(build(150).replace("https://github.com/EyalShimshi/Open-Tiles/releases/tag/build-150", "https://example.com/x"))
        assertEquals("https://github.com/EyalShimshi/Open-Tiles/releases/tag/build-150", UpdateRules.newest(json)!!.pageUrl)
    }

    @Test
    fun newerOnlyWhenTheBuildIsBigger() {
        val release = UpdateRules.newest(list(build(123)))
        assertTrue(UpdateRules.isNewer(release, 122))
        assertFalse(UpdateRules.isNewer(release, 123))
        assertFalse(UpdateRules.isNewer(release, 124))
        assertFalse(UpdateRules.isNewer(null, 1))
    }

    @Test
    fun checksAtMostDailyAndAnHourAfterAFailure() {
        val day = UpdateRules.CHECK_EVERY_MS
        val hour = UpdateRules.RETRY_AFTER_FAILURE_MS
        val now = 1_800_000_000_000L
        assertTrue(UpdateRules.dueForCheck(0L, now))
        assertFalse(UpdateRules.dueForCheck(now - day + 1, now))
        assertTrue(UpdateRules.dueForCheck(now - day, now))
        // The clock went back: check again.
        assertTrue(UpdateRules.dueForCheck(now + 5_000, now))
        // A failed check waits an hour.
        assertFalse(UpdateRules.dueForCheck(0L, now, lastFailureMs = now - hour + 1))
        assertTrue(UpdateRules.dueForCheck(0L, now, lastFailureMs = now - hour))
    }

    @Test
    fun theAppNeverAsksToInstallApps() {
        // Play Protect flags apps that download and install APKs themselves (MAINTAINING.md, D-51).
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission\s+[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toList()
        assertTrue(permissions.toString(), "android.permission.INTERNET" in permissions)
        assertFalse(permissions.toString(), permissions.any { it.endsWith("INSTALL_PACKAGES") || it.endsWith("DELETE_PACKAGES") })
        val code = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        listOf("PackageInstaller", "ACTION_INSTALL_PACKAGE", "application/vnd.android.package-archive", "DownloadManager").forEach {
            assertFalse("The app's code mentions $it", code.contains(it))
        }
    }
}
