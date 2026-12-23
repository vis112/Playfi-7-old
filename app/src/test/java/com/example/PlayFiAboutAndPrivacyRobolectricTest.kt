package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.feature.settings.resolveInstalledAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiAboutAndPrivacyRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        DynamicMediaStoreProvider.resetToDefaults()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    private fun launchToHome(): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        return scenario
    }

    private fun openDrawerAndNavigate(drawerItemTag: String) {
        composeRule.onNodeWithTag("home_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(drawerItemTag).performScrollTo()
        composeRule.onNodeWithTag(drawerItemTag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `resolveInstalledAppInfo retrieves dynamic version and build from PackageManager`() {
        val shadowPm = shadowOf(app.packageManager)
        val customInfo = PackageInfo().apply {
            packageName = app.packageName
            versionName = "2.4.1"
            longVersionCode = 42L
        }
        shadowPm.installPackage(customInfo)

        val resolved = resolveInstalledAppInfo(app)
        assertEquals(app.packageName, resolved.packageName)
        assertEquals("2.4.1", resolved.versionName)
        assertEquals(42L, resolved.buildNumber)
    }

    @Test
    fun `about screen displays dynamic version info, features, copyright, and working system and privacy links`() {
        launchToHome().use { scenario ->
            openDrawerAndNavigate("drawer_item_about")

            composeRule.onNodeWithTag("about_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("about_brand_logo").assertIsDisplayed()
            composeRule.onNodeWithTag("about_app_name").assertIsDisplayed()
            composeRule.onNodeWithTag("about_version_text").assertIsDisplayed()
            composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                .assertIsDisplayed()

            composeRule.onNodeWithTag("about_content_list")
                .performScrollToNode(hasTestTag("about_detail_version"))
            composeRule.onNodeWithTag("about_detail_version").assertIsDisplayed()
            composeRule.onNodeWithTag("about_detail_build").assertIsDisplayed()
            composeRule.onNodeWithTag("about_detail_package").assertIsDisplayed()
            composeRule.onNodeWithText(app.packageName).assertIsDisplayed()

            // Verify external Android system links launch real intents
            composeRule.onNodeWithTag("about_content_list")
                .performScrollToNode(hasTestTag("about_app_settings_link"))
            composeRule.onNodeWithTag("about_app_settings_link").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val launched = shadowOf(activity).nextStartedActivity
                assertNotNull(launched)
                assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launched.action)
                assertEquals("package:${app.packageName}", launched.dataString)
            }

            composeRule.onNodeWithTag("about_content_list")
                .performScrollToNode(hasTestTag("about_notification_settings_link"))
            composeRule.onNodeWithTag("about_notification_settings_link").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val launched = shadowOf(activity).nextStartedActivity
                assertNotNull(launched)
                assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, launched.action)
                assertEquals(app.packageName, launched.getStringExtra(Settings.EXTRA_APP_PACKAGE))
            }

            composeRule.onNodeWithTag("about_content_list")
                .performScrollToNode(hasTestTag("about_copyright_text"))
            composeRule.onNodeWithTag("about_copyright_text").assertIsDisplayed()

            // Navigate from About -> Privacy Policy using existing navigation system
            composeRule.onNodeWithTag("about_content_list")
                .performScrollToNode(hasTestTag("about_privacy_link"))
            composeRule.onNodeWithTag("about_privacy_link").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("privacy_back_button").assertIsDisplayed()

            // Back pops to About, then Back pops to Home
            composeRule.onNodeWithTag("privacy_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("about_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("about_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
        }
    }

    @Test
    fun `privacy policy renders all 12 verified sections, scrolls smoothly, and opens system links`() {
        launchToHome().use { scenario ->
            openDrawerAndNavigate("drawer_item_privacy")

            composeRule.onNodeWithTag("privacy_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("privacy_meta_header").assertIsDisplayed()

            // Verify all 12 numbered sections are present and scrollable
            for (sectionIndex in 1..12) {
                val tag = "privacy_section_$sectionIndex"
                composeRule.onNodeWithTag("privacy_policy_list")
                    .performScrollToNode(hasTestTag(tag))
                composeRule.onNodeWithTag(tag).assertIsDisplayed()
                if (sectionIndex == 1) {
                    composeRule.onNodeWithText("1. Introduction").assertIsDisplayed()
                }
            }

            composeRule.onNodeWithText("12. Contact Information").assertIsDisplayed()

            // Verify external links at the bottom of Privacy Policy
            composeRule.onNodeWithTag("privacy_policy_list")
                .performScrollToNode(hasTestTag("privacy_app_settings_link"))
            composeRule.onNodeWithTag("privacy_app_settings_link").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val launched: Intent? = shadowOf(activity).nextStartedActivity
                assertNotNull(launched)
                assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, launched?.action)
                assertEquals("package:${app.packageName}", launched?.dataString)
            }

            composeRule.onNodeWithTag("privacy_policy_list")
                .performScrollToNode(hasTestTag("privacy_notification_settings_link"))
            composeRule.onNodeWithTag("privacy_notification_settings_link").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val launched: Intent? = shadowOf(activity).nextStartedActivity
                assertNotNull(launched)
                assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, launched?.action)
            }

            composeRule.onNodeWithTag("privacy_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `about and privacy screens adapt cleanly in landscape mode`() {
        launchToHome().use {
            openDrawerAndNavigate("drawer_item_about")
            composeRule.onNodeWithTag("about_brand_logo").assertIsDisplayed()
            composeRule.onNodeWithTag("about_version_text").assertIsDisplayed()
            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val listBounds = composeRule.onNodeWithTag("about_content_list").getUnclippedBoundsInRoot()
            assertTrue((listBounds.right - listBounds.left) <= 725.dp)
            assertTrue(listBounds.right <= rootBounds.right)

            composeRule.onNodeWithTag("about_back_button").performClick()
            composeRule.waitForIdle()

            openDrawerAndNavigate("drawer_item_privacy")
            composeRule.onNodeWithTag("privacy_meta_header").assertIsDisplayed()
            composeRule.onNodeWithTag("privacy_policy_list")
                .performScrollToNode(hasTestTag("privacy_section_6"))
            composeRule.onNodeWithTag("privacy_section_6").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w900dp-h1200dp")
    fun `about and privacy screens constrain reading width cleanly on tablet display`() {
        launchToHome().use {
            openDrawerAndNavigate("drawer_item_about")
            val aboutBounds = composeRule.onNodeWithTag("about_content_list").getUnclippedBoundsInRoot()
            assertTrue((aboutBounds.right - aboutBounds.left) <= 725.dp)
            composeRule.onNodeWithTag("about_back_button").performClick()
            composeRule.waitForIdle()

            openDrawerAndNavigate("drawer_item_privacy")
            val privacyBounds = composeRule.onNodeWithTag("privacy_policy_list").getUnclippedBoundsInRoot()
            assertTrue((privacyBounds.right - privacyBounds.left) <= 725.dp)
            composeRule.onNodeWithTag("privacy_section_1").assertIsDisplayed()
        }
    }
}
