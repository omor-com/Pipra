package com.pipra.browser

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.pipra.browser.ui.home.PipraHomeScreen
import com.pipra.browser.ui.home.PipraHomeState
import com.pipra.browser.ui.theme.PipraTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

class PipraV5JvmTest {

    @Test
    fun `amo store urls normalize to direct latest xpi downloads`() {
        assertEquals(
            "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi",
            PipraExtensionManager.normalizeExtensionInputUrl(
                "https://addons.mozilla.org/en-US/android/addon/ublock-origin/"
            )
        )
        assertEquals(
            "https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi",
            PipraExtensionManager.normalizeExtensionInputUrl(
                "https://addons.mozilla.org/en-US/firefox/addon/darkreader/?src=search"
            )
        )
        assertEquals(
            "https://addons.mozilla.org/firefox/downloads/latest/sponsorblock/latest.xpi",
            PipraExtensionManager.normalizeExtensionInputUrl(
                "https://addons.mozilla.org/firefox/downloads/latest/sponsorblock/latest.xpi"
            )
        )
        assertEquals(
            "file:///data/user/0/com.pipra.browser.app/cache/ext.xpi",
            PipraExtensionManager.normalizeExtensionInputUrl(
                "file:///data/user/0/com.pipra.browser.app/cache/ext.xpi"
            )
        )
        assertNull(PipraExtensionManager.normalizeExtensionInputUrl("http://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"))
        assertNull(PipraExtensionManager.normalizeExtensionInputUrl("https://example.com/not-an-extension.html"))
        assertNull(PipraExtensionManager.normalizeExtensionInputUrl("javascript:alert(1)"))
    }

    @Test
    fun `amo download detector and zip magic byte validation guard bad responses`() {
        assertTrue(
            PipraExtensionManager.isAmoDownloadUrl(
                "https://addons.mozilla.org/firefox/downloads/file/4321000/ublock_origin-1.59.0.xpi"
            )
        )
        assertTrue(
            PipraExtensionManager.isAmoDownloadUrl(
                "https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi?src=dp-btn-primary"
            )
        )
        assertFalse(
            PipraExtensionManager.isAmoDownloadUrl(
                "https://addons.mozilla.org/en-US/android/addon/ublock-origin/"
            )
        )
        assertFalse(PipraExtensionManager.isAmoDownloadUrl("http://example.com/test.xpi"))

        assertTrue(PipraExtensionManager.isValidXpiMagicBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertFalse(PipraExtensionManager.isValidXpiMagicBytes("<!DOCTYPE html>".toByteArray()))
        assertFalse(PipraExtensionManager.isValidXpiMagicBytes(byteArrayOf(0x50)))

        assertEquals(
            "https://addons.cdn.mozilla.net/user-media/addons/607454/ublock_origin-1.60.0.xpi",
            PipraExtensionManager.normalizeExtensionInputUrl(
                "https://addons.cdn.mozilla.net/user-media/addons/607454/ublock_origin-1.60.0.xpi"
            )
        )
        assertTrue(PipraExtensionManager.isXpiContentDisposition("attachment; filename=\"darkreader-4.9.92.xpi\""))
        assertFalse(PipraExtensionManager.isXpiContentDisposition("attachment; filename=\"document.pdf\""))
        assertFalse(PipraExtensionManager.openExtensionActionOrOptions("missing@id"))
    }

    @Test
    fun `chrome inspired offline page renders tap the ant and retry controls`() {
        val html = BlockedPageHtml.networkErrorHtml(
            failedUrl = "https://example.org",
            errorDescription = "ERR_INTERNET_DISCONNECTED",
            isOffline = true,
            isDark = false
        )
        assertTrue(html.contains("You're Offline"))
        assertTrue(html.contains("Tap the ant to play"))
        assertTrue(html.contains("ERR_INTERNET_DISCONNECTED"))
        assertTrue(html.contains("pipra://game"))
        assertTrue(html.contains("pipra://retry"))
        assertTrue(html.contains("Play Ant Dash"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PipraV5HomeAndDownloadRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    @After
    fun reset() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pipra", Context.MODE_PRIVATE).edit().clear().commit()
        listOf("pipra_downloads.json", "pipra_privacy_stats.json").forEach {
            File(context.filesDir, it).delete()
        }
    }

    @Test
    fun `native pipra home renders normal mode, shield stats, engine picker, and submits search`() {
        var submitted = ""
        var pickedEngine = ""
        var toggledPrivate = false

        composeRule.setContent {
            PipraTheme {
                PipraHomeScreen(
                    state = PipraHomeState(
                        isPrivate = false,
                        activeEngine = "Google",
                        privacyStats = PrivacyStatsSnapshot(adsBlocked = 11L, trackersBlocked = 8L, httpsUpgrades = 4L)
                    ),
                    onSearchSubmit = { submitted = it },
                    onSelectEngine = { pickedEngine = it },
                    onAddCustomEngine = {},
                    onOpenUrl = {},
                    onOpenOfflineBookmark = {},
                    onOpenBookmarks = {},
                    onOpenHistory = {},
                    onOpenDownloads = {},
                    onOpenExtensions = {},
                    onTriggerExtension = {},
                    onOpenFocusMode = {},
                    onOpenPrivacyStats = {},
                    onOpenGame = {},
                    onOpenSettings = {},
                    onTogglePrivateWindow = { toggledPrivate = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pipra_home_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("home_shield_pill").assertIsDisplayed()
        composeRule.onNodeWithText("19 trackers & ads blocked · 4 HTTPS upgrades").assertIsDisplayed()

        // Switch search engine via picker
        composeRule.onNodeWithTag("home_engine_picker_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Brave Search").performClick()
        composeRule.waitForIdle()
        assertEquals("Brave Search", pickedEngine)

        // Submit search query
        composeRule.onNodeWithTag("home_search_input").performTextReplacement("mozilla addons")
        composeRule.onNodeWithTag("home_search_go_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("mozilla addons", submitted)

        // Private switch button callback
        composeRule.onNodeWithTag("home_private_toggle_btn").performClick()
        assertTrue(toggledPrivate)
    }

    @Test
    fun `native pipra home renders isolated private mode cleanly`() {
        composeRule.setContent {
            PipraTheme {
                PipraHomeScreen(
                    state = PipraHomeState(isPrivate = true, activeEngine = "DuckDuckGo"),
                    onSearchSubmit = {},
                    onSelectEngine = {},
                    onAddCustomEngine = {},
                    onOpenUrl = {},
                    onOpenOfflineBookmark = {},
                    onOpenBookmarks = {},
                    onOpenHistory = {},
                    onOpenDownloads = {},
                    onOpenExtensions = {},
                    onTriggerExtension = {},
                    onOpenFocusMode = {},
                    onOpenPrivacyStats = {},
                    onOpenGame = {},
                    onOpenSettings = {},
                    onTogglePrivateWindow = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Private Browsing").assertIsDisplayed()
        composeRule.onNodeWithText("ISOLATED").assertIsDisplayed()
        composeRule.onNodeWithText("Exit").assertIsDisplayed()
    }

    @Test
    fun `download file center activity launches without layout crashes`() {
        val controller = Robolectric.buildActivity(DownloadFileCenterActivity::class.java).setup()
        val activity = controller.get()
        assertFalse(activity.isFinishing)
        controller.pause().stop().destroy()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PipraV5ExtensionsUiRobolectricTest {

    @get:Rule(order = 0)
    val cleanPrefsRule = object : ExternalResource() {
        private fun wipe() {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("pipra", Context.MODE_PRIVATE).edit().clear().commit()
        }

        override fun before() = wipe()
        override fun after() = wipe()
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun `extensions settings shows amo store launcher, url installer, local xpi, and catalog`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub_list").performScrollToNode(hasTestTag("settings_item_extensions"))
        composeRule.onNodeWithTag("settings_item_extensions").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("extension_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("extension_install_url_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("extension_pick_file_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("extension_browse_amo_btn").assertIsDisplayed()
        composeRule.onNodeWithText("Browse Mozilla Add-ons Store (AMO)").assertIsDisplayed()

        composeRule.onNodeWithTag("extensions_list").performScrollToNode(hasTestTag("catalog_ext_uBlock0@raymondhill.net"))
        composeRule.onNodeWithText("uBlock Origin").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PipraV5OfflineGameUiRobolectricTest {

    @get:Rule(order = 0)
    val cleanPrefsRule = object : ExternalResource() {
        private fun wipe() {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("pipra", Context.MODE_PRIVATE).edit().clear().commit()
        }

        override fun before() = wipe()
        override fun after() = wipe()
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<OfflineGameActivity>()

    @Test
    fun `offline game displays chrome inspired tap to play screen without blocking modal`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pipra Ant").assertIsDisplayed()
        composeRule.onNodeWithText("Tap the ant to play").assertIsDisplayed()
        composeRule.onNodeWithTag("game_score_text").assertIsDisplayed()
        composeRule.onNodeWithTag("game_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("game_jump_button").assertIsDisplayed()
        composeRule.onNodeWithTag("game_dive_button").assertIsDisplayed()
        composeRule.onNodeWithTag("game_skin_button").assertIsDisplayed()
    }
}
