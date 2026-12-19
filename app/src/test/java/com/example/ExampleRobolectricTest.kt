package com.example

import android.content.Context
import android.webkit.JavascriptInterface
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.credentials.CredentialManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.CloudChatMessage
import com.example.data.CloudChatRoom
import com.example.data.DeveloperPasscodeGate
import com.example.data.DirectoryUser
import com.example.data.LiveConfig
import com.example.data.ModerationReportHelper
import com.example.data.UserProfile
import com.example.data.buildDirectChatId
import com.example.data.buildDirectPairKey
import com.example.data.computeEmailHash
import com.example.data.computePhoneHashes
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.normalizePhoneToE164
import com.example.ui.developer.DevControlsTab
import com.example.ui.developer.DevTextBroadcastTab
import com.example.ui.developer.DevUsersTab
import com.example.ui.developer.DeveloperBlockingGateScreen
import com.example.ui.developer.DeveloperPasswordDialog
import com.example.ui.developer.LiveTickerBroadcastBar
import com.example.ui.liveconfig.LiveConfigBanners
import com.example.ui.liveconfig.ReinstallVmChatUpgradeDialog
import com.example.ui.liveconfig.SupportVmChatDialog
import com.example.ui.theme.VmChatTheme
import com.example.ui.video.VmVideoLibraryScreen
import com.example.ui.video.VmVideoPlaybackScreen
import com.example.ui.video.findActivity
import com.example.video.VideoSourceType
import com.example.video.VmVideoItem
import com.example.video.VmVideoLibraryRepository
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read string and firebase database id from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("VM Chat", appName)
        val databaseId = context.getString(R.string.firestore_database_id)
        assertTrue(databaseId.isNotBlank())
        assertTrue(context.getString(R.string.default_web_client_id).isNotBlank())
    }

    @Test
    fun `server url and airtel merchant config match repo`() {
        assertEquals("https://vm-chat-sever.onrender.com", BuildConfig.VM_SERVER_BASE_URL)
        assertEquals("https://openapi.airtel.ug", BuildConfig.AIRTEL_BASE_URL)
        assertEquals("ITHIVSD2", BuildConfig.AIRTEL_MERCHANT_CODE)
        assertEquals("0755711754", BuildConfig.AIRTEL_MERCHANT_NUMBER)
    }

    @Test
    fun `webview entry points to VM-Chat html and bundled assets contain merchant config`() {
        assertEquals("https://appassets.androidplatform.net/VM-Chat.html", START_URL)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("<title>VM Chat</title>"))
        assertTrue(vmChatHtml.contains("ITHIVSD2"))
        assertTrue(vmChatHtml.contains("0755711754"))
        assertTrue(vmChatHtml.contains("AndroidBridge"))
    }

    @Test
    fun `phone e164 normalization and bridge helpers work cleanly`() {
        assertEquals("+256755711754", normalizePhoneToE164("0755711754", "+256"))
        assertEquals("+256755711754", normalizePhoneToE164("+256 755 711 754", "+256"))
        assertNull(normalizePhoneToE164("123", "+256"))

        assertEquals("text/html", guessMimeType("VM-Chat.html"))
        assertEquals("audio/mp4", guessMimeType("voice-note.m4a?v=1"))
        assertArrayEquals(
            arrayOf("image/*", "application/pdf"),
            normalizeChooserAcceptTypes(arrayOf("image/*,.pdf"))
        )
    }

    @Test
    fun `live config json serialization and update prompt detection work`() {
        val config = LiveConfig(
            latestVersionCode = 5L,
            latestVersionName = "1.5",
            updateUrl = "https://vm-chat-sever.onrender.com/vmchat.apk",
            announcementTitle = "Live Promo",
            announcementText = "Payments active now",
            airtelLiveEnabled = true,
            merchantCode = "ITHIVSD2",
            merchantNumber = "0755711754",
            serverBaseUrl = "https://vm-chat-sever.onrender.com",
            maintenanceMode = true,
            maintenanceMessage = "Upgrading nodes",
            forceUpdate = true,
            callsEnabled = false,
            shopEnabled = true,
        )
        assertTrue(config.hasAvailableUpdate(installedVersionCode = 1))
        assertTrue(config.isForceUpdateRequired(installedVersionCode = 1))
        assertFalse(config.hasAvailableUpdate(installedVersionCode = 5))

        val parsed = LiveConfig.fromJsonString(config.toJsonString())
        assertEquals(5L, parsed?.latestVersionCode)
        assertEquals("Live Promo", parsed?.announcementTitle)
        assertEquals("ITHIVSD2", parsed?.merchantCode)
        assertEquals(true, parsed?.maintenanceMode)
        assertEquals("Upgrading nodes", parsed?.maintenanceMessage)
        assertEquals(false, parsed?.callsEnabled)
    }

    @Test
    fun `developer permanent password verifies only exact passcode`() {
        assertTrue(DeveloperPasscodeGate.verifyPassword("shakirah014"))
        assertFalse(DeveloperPasscodeGate.verifyPassword(""))
        assertFalse(DeveloperPasscodeGate.verifyPassword("shakirah015"))
        assertFalse(DeveloperPasscodeGate.verifyPassword("SHAKIRAH014"))
    }

    @Test
    fun `live config banners show update alert announcement admin and developer buttons`() {
        val config = LiveConfig(
            latestVersionCode = 9L,
            latestVersionName = "2.0",
            updateUrl = "https://vm-chat-sever.onrender.com/update",
            announcementTitle = "Live Update",
            announcementText = "Airtel Money Uganda is live.",
        )
        composeTestRule.setContent {
            VmChatTheme {
                LiveConfigBanners(
                    config = config,
                    dismissedAnnouncementText = "",
                    isAdmin = true,
                    onDismissAnnouncement = {},
                    onOpenAdminEditor = {},
                    onOpenDeveloperConsole = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_update_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_update_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_announcement_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_live_push_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_developer_button").assertIsDisplayed()
    }

    @Test
    fun `developer password dialog and maintenance gate render cleanly`() {
        composeTestRule.setContent {
            VmChatTheme {
                DeveloperPasswordDialog(
                    unlockError = "Incorrect developer password (4 tries left).",
                    lockoutSecondsRemaining = 0,
                    onSubmitPassword = {},
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("developer_password_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("developer_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("developer_unlock_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("developer_password_error").assertIsDisplayed()
    }

    @Test
    fun `maintenance gate renders blocking notice`() {
        composeTestRule.setContent {
            VmChatTheme {
                DeveloperBlockingGateScreen(
                    isMaintenance = true,
                    liveConfig = LiveConfig(maintenanceMode = true, maintenanceMessage = "Back soon"),
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("maintenance_blocking_gate").assertIsDisplayed()
    }

    @Test
    fun `auth screen renders logo and google sign in button without exception`() {
        composeTestRule.setContent {
            VmChatTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auth_gate_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_sign_in_toggle_button").assertIsDisplayed()
    }

    @Test
    fun `profile photo upload fixes avoid unauthorized failure and preserve html integrity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("<script type=\"module\""))
        assertTrue(vmChatHtml.contains("</html>"))
        assertTrue(vmChatHtml.contains("refreshFirebaseIdToken"))
        assertTrue(vmChatHtml.contains("localFallback:!0,user:"))
        assertTrue(vmChatHtml.contains("nh[e]=r"))
    }

    @Test
    fun `bridge exposes token refresh javascript interface and persists device profile store`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val bridge = VmChatAndroidBridge(
            activity = activity,
            credentialManager = CredentialManager.create(activity),
            authScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            userJsonProvider = { "{\"uid\":\"u_test\"}" },
            idTokenProvider = { "cached-test-token" },
        )

        val getTokenMethod = VmChatAndroidBridge::class.java.getDeclaredMethod("getFirebaseIdToken")
        val refreshTokenMethod = VmChatAndroidBridge::class.java.getDeclaredMethod("refreshFirebaseIdToken")
        assertTrue(getTokenMethod.isAnnotationPresent(JavascriptInterface::class.java))
        assertTrue(refreshTokenMethod.isAnnotationPresent(JavascriptInterface::class.java))

        val payload = "{\"uid\":\"u_test\",\"photoData\":\"data:image/jpeg;base64,AAAA\"}"
        assertTrue(bridge.putDeviceStore("vm_pub_u_test", payload))
        assertEquals(payload, bridge.getDeviceStore("vm_pub_u_test"))
        assertEquals("cached-test-token", bridge.getFirebaseIdToken())

        val expectedJsMethods = listOf(
            "playBackgroundMusic",
            "playBackgroundPlaylist",
            "updateBackgroundMusicQueueOptions",
            "nextBackgroundMusic",
            "prevBackgroundMusic",
            "pauseBackgroundMusic",
            "resumeBackgroundMusic",
            "seekBackgroundMusic",
            "setBackgroundMusicVolume",
            "stopBackgroundMusic",
            "getBackgroundMusicStateJson",
            "notifyImportantEvent",
            "setActiveOpenChat",
            "reportUserActivity",
            "getDirectoryUsersJson",
            "createDirectChatJson",
            "resolveYouTubeVideoJson",
            "openVideoPlayer",
        )
        val declaredNames = VmChatAndroidBridge::class.java.declaredMethods
            .filter { it.isAnnotationPresent(JavascriptInterface::class.java) }
            .map { it.name }
            .toSet()
        for (name in expectedJsMethods) {
            assertTrue("Missing @JavascriptInterface $name", declaredNames.contains(name))
        }
        val invalidYt = bridge.resolveYouTubeVideoJson("bad id!")
        assertTrue(invalidYt.contains("\"ok\":false"))

        var videoOpened = false
        val bridgeWithVideo = VmChatAndroidBridge(
            activity = activity,
            credentialManager = CredentialManager.create(activity),
            authScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            userJsonProvider = { "{\"uid\":\"u_test\"}" },
            idTokenProvider = { "" },
            onOpenVideoPlayer = { videoOpened = true },
        )
        bridgeWithVideo.openVideoPlayer()
        assertTrue(videoOpened)
    }

    @Test
    fun `support button appears in header row and support dialog renders payment card and contacts`() {
        composeTestRule.setContent {
            VmChatTheme {
                LiveConfigBanners(
                    config = LiveConfig(),
                    dismissedAnnouncementText = "",
                    isAdmin = false,
                    onDismissAnnouncement = {},
                    onOpenAdminEditor = {},
                    onOpenDeveloperConsole = {},
                    onOpenSupportDialog = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("support_vm_chat_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_developer_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("admin_live_push_button").assertDoesNotExist()
    }

    @Test
    fun `support vm chat dialog displays airtel card email and phone numbers`() {
        composeTestRule.setContent {
            VmChatTheme {
                SupportVmChatDialog(onDismiss = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("support_vm_chat_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("5316 9226 9166 7920").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("vibahmatic@gmail.com").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("0731231140 (731231140)").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("0701304092 (701304092)").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("0755711754 (755711754)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `important notifications allowlist social key helpers and patched html markers behave properly`() {
        assertTrue(VmNotificationHelper.isImportantCategory("message"))
        assertTrue(VmNotificationHelper.isImportantCategory("call"))
        assertTrue(VmNotificationHelper.isImportantCategory("update"))
        assertTrue(VmNotificationHelper.isImportantCategory("order"))
        assertFalse(VmNotificationHelper.isImportantCategory("promo"))
        assertFalse(VmNotificationHelper.isImportantCategory("noise"))
        assertFalse(VmNotificationHelper.isImportantCategory(""))

        assertEquals("uA_uB", buildDirectPairKey("uB", "uA"))
        assertEquals(buildDirectChatId("uA", "uB"), buildDirectChatId("uB", "uA"))
        assertTrue(computeEmailHash("VibahMatic@gmail.com").length == 64)
        assertTrue(computePhoneHashes("0731231140").size >= 2)

        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.getString(R.string.loading_vm_chat).isNotBlank())
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("VmIngestDirectoryList"))
        assertTrue(vmChatHtml.contains("max-h-[92vh] sm:max-h-[90vh]"))
        assertTrue(vmChatHtml.contains("playBackgroundMusic"))
        assertTrue(vmChatHtml.contains("reportUserActivity"))
        assertTrue(vmChatHtml.contains("setActiveOpenChat"))
        assertTrue(vmChatHtml.contains("AbortSignal.timeout=function"))
        assertTrue(vmChatHtml.contains("scrollIntoView({behavior:`smooth`,block:`start`}"))
        assertTrue(vmChatHtml.contains("overscroll-behavior:contain"))
        assertTrue(vmChatHtml.contains("strict-origin-when-cross-origin"))
        assertTrue(vmChatHtml.contains("vm-boot-loader"))
        assertTrue(vmChatHtml.contains("flex flex-col gap-4 pb-10 w-full"))
        assertTrue(vmChatHtml.contains("shrink-0 relative w-full"))
        assertTrue(vmChatHtml.contains(".border-emerald-400\\/70"))
        assertTrue(vmChatHtml.contains(".bg-emerald-950\\/35"))
        assertTrue(vmChatHtml.contains(".ring-emerald-400\\/30"))
        assertTrue(vmChatHtml.contains(".sm\\:max-h-\\[90vh\\]"))
        assertTrue(vmChatHtml.contains(".xs\\:block"))
        assertTrue(vmChatHtml.contains("resolveYouTubeVideoJson"))
        assertTrue(vmChatHtml.contains("youtube-nocookie.com/embed/"))
        assertFalse(vmChatHtml.lowercase().contains("blocked by youtube"))
        val modTag = "<script type=\"module\">"
        val modStart = vmChatHtml.indexOf(modTag) + modTag.length
        val firstClose = vmChatHtml.indexOf("</script", modStart)
        val lastClose = vmChatHtml.lastIndexOf("</script")
        assertEquals(lastClose, firstClose)
        assertTrue(vmChatHtml.contains(";let[g,_]=(0,N.useState)"))
    }

    @Test
    fun `iphone ringtones and live ticker broadcast config and ui work end to end`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        val expectedRingtones = listOf(
            "iphone_marimba",
            "iphone_opening",
            "iphone_reflection",
            "iphone_sencha",
            "iphone_silk",
            "iphone_tri_tone",
        )
        for (ringtoneId in expectedRingtones) {
            assertTrue("Missing ringtone $ringtoneId in VM-Chat.html", vmChatHtml.contains(ringtoneId))
        }

        val tickerConfig = LiveConfig(
            tickerVisible = true,
            tickerText = "DEEJAY HUSSEIN PRO UG..Vibah Entertainment DJs Academy call.. 0757082580",
            tickerFont = "Kalam",
            tickerTextColor = "green",
            tickerOutline = true,
            tickerOutlineColor = "black",
            tickerScroll = true,
            tickerSpeed = 65L,
        )
        val parsed = LiveConfig.fromJsonString(tickerConfig.toJsonString())
        assertEquals(true, parsed?.tickerVisible)
        assertEquals(tickerConfig.tickerText, parsed?.tickerText)
        assertEquals("Kalam", parsed?.tickerFont)
        assertEquals("green", parsed?.tickerTextColor)
        assertEquals(true, parsed?.tickerOutline)
        assertEquals("black", parsed?.tickerOutlineColor)
        assertEquals(true, parsed?.tickerScroll)
        assertEquals(65L, parsed?.tickerSpeed)

        val sanitized = LiveConfig.fromJsonString(
            """{"tickerFont":"BadFont","tickerTextColor":"neon","tickerOutlineColor":"purple","tickerSpeed":999}"""
        )
        assertEquals("Kalam", sanitized?.tickerFont)
        assertEquals("green", sanitized?.tickerTextColor)
        assertEquals("black", sanitized?.tickerOutlineColor)
        assertEquals(150L, sanitized?.tickerSpeed)

        composeTestRule.setContent {
            VmChatTheme {
                LiveTickerBroadcastBar(config = tickerConfig)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_ticker_broadcast_bar").assertIsDisplayed()
        composeTestRule.onAllNodesWithText(tickerConfig.tickerText).onFirst().assertIsDisplayed()
    }

    @Test
    fun `dev text broadcast tab renders virtualdj studio controls and hidden ticker hides bar`() {
        val hiddenConfig = LiveConfig(tickerVisible = false, tickerText = "Hidden text")
        var savedVisible: Boolean? = null
        composeTestRule.setContent {
            VmChatTheme {
                androidx.compose.foundation.layout.Column {
                    LiveTickerBroadcastBar(config = hiddenConfig)
                    DevTextBroadcastTab(
                        liveConfig = LiveConfig(
                            tickerVisible = false,
                            tickerText = "DEEJAY HUSSEIN PRO UG",
                            tickerFont = "Kalam",
                            tickerTextColor = "green",
                            tickerOutline = true,
                            tickerOutlineColor = "black",
                            tickerScroll = true,
                            tickerSpeed = 50L,
                        ),
                        isSaving = false,
                        controlsMessage = null,
                        onSaveLiveTicker = { visible, _, _, _, _, _, _, _ ->
                            savedVisible = visible
                        },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_ticker_broadcast_bar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("dev_ticker_save_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_text_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_visible_checkbox").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_font_dropdown").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_color_dropdown").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_outline_checkbox").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_preview_box").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_scroll_checkbox").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_presets_dropdown").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_ticker_visible_checkbox").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, savedVisible)
    }

    @Test
    fun `dev users tab displays user contacts dossier media filter and copy actions`() {
        val u1 = UserProfile(id = "u1", userId = "u1", displayName = "Alice", email = "alice@example.com")
        val u2 = UserProfile(id = "u2", userId = "u2", displayName = "Bob", phoneNumber = "+256755711754")
        val dm = CloudChatRoom(
            id = "dm_u1_u2",
            chatId = "dm_u1_u2",
            type = "direct",
            memberIds = listOf("u1", "u2"),
            lastSenderName = "Bob",
            lastMessageText = "Check photo",
            lastMessageAt = Timestamp(1700000100, 0),
        )
        val msg1 = CloudChatMessage(
            id = "m1",
            messageId = "m1",
            chatId = "dm_u1_u2",
            senderId = "u1",
            senderName = "Alice",
            type = "text",
            body = """{"text":"Hi Bob"}""",
            createdAt = Timestamp(1700000050, 0),
        )
        val msg2 = CloudChatMessage(
            id = "m2",
            messageId = "m2",
            chatId = "dm_u1_u2",
            senderId = "u2",
            senderName = "Bob",
            type = "image",
            body = """{"caption":"Proof image"}""",
            mediaUrl = "https://example.com/photo.jpg",
            createdAt = Timestamp(1700000100, 0),
        )

        var exportedReport: String? = null
        composeTestRule.setContent {
            VmChatTheme {
                DevUsersTab(
                    users = listOf(u1, u2),
                    selectedUserId = "u1",
                    selectedUserChats = listOf(dm),
                    selectedChatId = "dm_u1_u2",
                    inspectedMessages = listOf(msg1, msg2),
                    isLoading = false,
                    error = null,
                    onRefresh = {},
                    onCopyUid = {},
                    onExportDossier = { _, onReady ->
                        exportedReport = "EXPORTED_OK"
                        onReady("EXPORTED_OK")
                    },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("user_dossier_back_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("user_copy_all_chats_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("user_share_dossier_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("chat_filter_media_dm_u1_u2").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("copy_full_chat_dm_u1_u2").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Hi Bob").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Proof image").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("chat_filter_media_dm_u1_u2").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hi Bob").assertDoesNotExist()
        composeTestRule.onNodeWithText("Proof image").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("user_copy_all_chats_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals("EXPORTED_OK", exportedReport)
    }

    @Test
    fun `moderation report helper extracts partners media and formats safety dossier`() {
        val u1 = UserProfile(id = "u1", userId = "u1", displayName = "Alice", email = "alice@example.com", phoneNumber = "+256700000001")
        val u2 = UserProfile(id = "u2", userId = "u2", displayName = "Bob", email = "bob@example.com", phoneNumber = "+256700000002")
        val u3 = UserProfile(id = "u3", userId = "u3", displayName = "Carol")
        val usersById = mapOf("u1" to u1, "u2" to u2, "u3" to u3)
        val dirById = mapOf(
            "u1" to DirectoryUser(userId = "u1", displayName = "Alice", username = "alice_ug"),
            "u2" to DirectoryUser(userId = "u2", displayName = "Bob", username = "bob_ug"),
        )

        val dmRoom = CloudChatRoom(
            id = "dm_u1_u2",
            chatId = "dm_u1_u2",
            type = "direct",
            memberIds = listOf("u1", "u2"),
            lastSenderName = "Bob",
            lastMessageText = "Sent a photo",
            lastMessageAt = Timestamp(1700000200, 0),
        )
        val grpRoom = CloudChatRoom(
            id = "grp_1",
            chatId = "grp_1",
            type = "group",
            title = "Traders Group",
            memberIds = listOf("u1", "u2", "u3"),
            lastSenderName = "Carol",
            lastMessageText = "Meeting at 5",
            lastMessageAt = Timestamp(1700000100, 0),
        )

        val partners = ModerationReportHelper.buildUserPartners(
            targetUserId = "u1",
            chats = listOf(grpRoom, dmRoom),
            usersById = usersById,
            directoryById = dirById,
        )
        assertEquals(2, partners.size)
        assertEquals("dm_u1_u2", partners[0].chatId)
        assertEquals("Bob", partners[0].partnerTitle)
        assertTrue(partners[0].partnerSubtitle.contains("bob@example.com"))
        assertTrue(partners[1].partnerTitle.contains("Traders Group"))
        assertTrue(partners[1].partnerSubtitle.contains("Carol"))

        val textMsg = CloudChatMessage(
            id = "m1",
            messageId = "m1",
            chatId = "dm_u1_u2",
            senderId = "u1",
            senderName = "Alice",
            type = "text",
            body = """{"text":"Hello Bob"}""",
            createdAt = Timestamp(1700000050, 0),
        )
        val photoMsg = CloudChatMessage(
            id = "m2",
            messageId = "m2",
            chatId = "dm_u1_u2",
            senderId = "u2",
            senderName = "Bob",
            type = "image",
            body = """{"caption":"Evidence pic"}""",
            mediaUrl = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
            viewOnce = true,
            createdAt = Timestamp(1700000200, 0),
        )
        val linkMsg = CloudChatMessage(
            id = "m3",
            messageId = "m3",
            chatId = "dm_u1_u2",
            senderId = "u2",
            senderName = "Bob",
            type = "video",
            body = "",
            mediaUrl = "https://cdn.example.com/clip.mp4",
            deletedForAll = true,
            createdAt = Timestamp(1700000250, 0),
        )

        val textMedia = ModerationReportHelper.extractMediaInfo(textMsg)
        assertFalse(textMedia.hasMedia)

        val photoMedia = ModerationReportHelper.extractMediaInfo(photoMsg)
        assertTrue(photoMedia.hasMedia)
        assertTrue(photoMedia.isInlineImageDataUri)

        val linkMedia = ModerationReportHelper.extractMediaInfo(linkMsg)
        assertTrue(linkMedia.hasMedia)
        assertTrue(linkMedia.isRemoteUrl)

        val transcript = ModerationReportHelper.formatChatTranscriptForExport(
            room = dmRoom,
            chatId = "dm_u1_u2",
            messages = listOf(photoMsg, textMsg, linkMsg),
            usersById = usersById,
            directoryById = dirById,
        )
        assertTrue(transcript.contains("Alice (UID:u1):"))
        assertTrue(transcript.contains("Hello Bob"))
        assertTrue(transcript.contains("VIEW-ONCE"))
        assertTrue(transcript.contains("DELETED-FOR-ALL"))
        assertTrue(transcript.contains("https://cdn.example.com/clip.mp4"))
        assertTrue(transcript.contains("MEDIA INVENTORY (2):"))

        val dossier = ModerationReportHelper.formatUserDossierForExport(
            targetUserId = "u1",
            userProfile = u1,
            directoryUser = dirById["u1"],
            partners = partners,
            messagesByChatId = mapOf("dm_u1_u2" to listOf(textMsg, photoMsg)),
            usersById = usersById,
            directoryById = dirById,
        )
        assertTrue(dossier.contains("SAFETY DOSSIER"))
        assertTrue(dossier.contains("@alice_ug"))
        assertTrue(dossier.contains("PEOPLE & CONVERSATIONS (2):"))
        assertTrue(dossier.contains("Evidence pic"))
    }

    @Test
    fun `vm chat html places vm video player pro card right below contact support card`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        val supportIdx = vmChatHtml.indexOf("vibahmatic@gmail.com · 0755711754 · 0701304092")
        val playerIdx = vmChatHtml.indexOf("VM Video Player Pro")
        assertTrue("Contact support card missing", supportIdx > 0)
        assertTrue("VM Video Player Pro card missing", playerIdx > supportIdx)
        assertTrue(vmChatHtml.contains("AndroidBridge?.openVideoPlayer"))
    }

    @Test
    fun `vm video library repository validates extensions streams and playback resume threshold`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertTrue(VmVideoLibraryRepository.isVideoFileName("movie.MKV"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("clip.mp4"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("stream.ts"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("legacy.AVI"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("flash.flv"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("windows.wmv"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("dvd.VOB"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("hd.m2ts"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("real.rmvb"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("web.ogv"))
        assertTrue(VmVideoLibraryRepository.isVideoFileName("divx_sample.divx"))
        assertFalse(VmVideoLibraryRepository.isVideoFileName("song.mp3"))

        assertEquals("application/x-mpegURL", VmVideoLibraryRepository.guessStreamManifestMimeType("https://cdn.example.com/live.m3u8?token=1"))
        assertEquals("application/dash+xml", VmVideoLibraryRepository.guessStreamManifestMimeType("https://cdn.example.com/stream.mpd"))
        assertEquals("application/vnd.ms-sstr+xml", VmVideoLibraryRepository.guessStreamManifestMimeType("https://cdn.example.com/video.ism/Manifest"))
        assertNull(VmVideoLibraryRepository.guessStreamManifestMimeType("https://cdn.example.com/movie.mkv"))

        assertEquals("00:00", VmVideoLibraryRepository.formatDuration(0L))
        assertEquals("01:05", VmVideoLibraryRepository.formatDuration(65_000L))
        assertEquals("1:01:01", VmVideoLibraryRepository.formatDuration(3_661_000L))

        assertEquals("512 KB", VmVideoLibraryRepository.formatFileSize(512 * 1024L))
        assertEquals("2.0 MB", VmVideoLibraryRepository.formatFileSize(2 * 1024 * 1024L))

        val invalidResult = VmVideoLibraryRepository.addStreamUrl(context, "Bad", "ftp://example.com/v.mp4")
        assertTrue(invalidResult.isFailure)

        val validResult = VmVideoLibraryRepository.addStreamUrl(context, "Live Clip", "https://cdn.example.com/live.m3u8")
        assertTrue(validResult.isSuccess)
        val rtspResult = VmVideoLibraryRepository.addStreamUrl(context, "Camera RTSP", "rtsp://example.com:554/stream")
        assertTrue(rtspResult.isSuccess)

        val videoId = "test_video_resume_id"
        VmVideoLibraryRepository.savePlaybackPosition(context, videoId, 45_000L, 100_000L)
        val prefs = context.getSharedPreferences("vm_video_player_prefs", Context.MODE_PRIVATE)
        val savedJson = org.json.JSONObject(prefs.getString("playback_positions_json", "{}") ?: "{}")
        assertEquals(45_000L, savedJson.optLong(videoId))

        // Near end (>= 96%) resets resume position to 0
        VmVideoLibraryRepository.savePlaybackPosition(context, videoId, 97_000L, 100_000L)
        val resetJson = org.json.JSONObject(prefs.getString("playback_positions_json", "{}") ?: "{}")
        assertEquals(0L, resetJson.optLong(videoId))

        val scanned = kotlinx.coroutines.runBlocking {
            VmVideoLibraryRepository.scanAllVideosAutomatically(context)
        }
        assertTrue(scanned.videos.any { it.title == "VM Chat Official Intro (Test Video)" && it.mimeType == "video/mp4" })
    }

    @Test
    fun `vm video library screen renders auto scan header actions and search bar`() {
        composeTestRule.setContent {
            VmChatTheme {
                VmVideoLibraryScreen(
                    onPlayVideo = { _, _ -> },
                    onClose = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vm_video_player_library_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_rescan_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_add_folder_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_pick_videos_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_add_stream_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_search_input").assertIsDisplayed()
    }

    @Test
    fun `vm video playback screen upper features box displays expand bg play and decoder controls`() {
        val sampleVideo = VmVideoItem(
            id = "https://cdn.example.com/demo.mkv",
            uriString = "https://cdn.example.com/demo.mkv",
            title = "Demo Movie.mkv",
            folderName = "Network Stream",
            mimeType = "video/x-matroska",
            sourceType = VideoSourceType.STREAM_URL,
        )
        composeTestRule.setContent {
            VmChatTheme {
                VmVideoPlaybackScreen(
                    playlist = listOf(sampleVideo),
                    initialIndex = 0,
                    onBackToLibrary = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vm_video_upper_features_box").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_expand_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("vm_video_bg_play_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("vm_video_aspect_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_speed_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_zoom_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vm_video_decoder_toggle_button").assertIsDisplayed()
    }

    @Test
    fun `google sign in error mapper and coordinator handle no credential and sha1 errors`() {
        val noCredMsg = com.example.ui.auth.mapGoogleSignInException(
            androidx.credentials.exceptions.NoCredentialException("none")
        )
        assertTrue(noCredMsg.contains("Google account", ignoreCase = true))

        val shaMsg = com.example.ui.auth.mapGoogleSignInException(
            RuntimeException("16: [28444] Developer console is not set up correctly.")
        )
        assertTrue(shaMsg.contains("SHA-1", ignoreCase = true))

        val networkMsg = com.example.ui.auth.mapGoogleSignInException(
            RuntimeException("A network error occurred")
        )
        assertTrue(networkMsg.contains("Network error", ignoreCase = true))

        com.example.ui.auth.GoogleAuthCoordinator.markLoading()
        assertTrue(
            com.example.ui.auth.GoogleAuthCoordinator.uiState.value is com.example.ui.auth.GoogleSignInUiState.Loading
        )
        com.example.ui.auth.GoogleAuthCoordinator.markError("Test failure")
        val errState = com.example.ui.auth.GoogleAuthCoordinator.uiState.value as com.example.ui.auth.GoogleSignInUiState.Error
        assertEquals("Test failure", errState.message)
        com.example.ui.auth.GoogleAuthCoordinator.markIdle()
        assertTrue(
            com.example.ui.auth.GoogleAuthCoordinator.uiState.value is com.example.ui.auth.GoogleSignInUiState.Idle
        )
    }

    @Test
    fun `presence receipts async bridge and arcade spinner games are properly wired`() {
        val now = Timestamp.now()
        val peer = DirectoryUser(
            userId = "peer_1",
            displayName = "Alex",
            username = "alex",
            online = true,
            lastSeen = now,
        )
        val peerJson = peer.toJsonObject()
        assertTrue(peerJson.optBoolean("online"))
        assertTrue(peerJson.optLong("lastSeen") > 0L)

        val stalePeer = DirectoryUser(
            userId = "peer_2",
            displayName = "Pat",
            username = "pat",
            online = true,
            lastSeen = Timestamp(1_600_000_000L, 0),
        )
        assertFalse(stalePeer.toJsonObject().optBoolean("online"))

        val room = CloudChatRoom(
            id = "dm_1",
            chatId = "dm_1",
            type = "direct",
            memberIds = listOf("me", "peer_1"),
            deliveredAt = mapOf("peer_1" to now),
            readAt = mapOf("peer_1" to now),
        )
        val roomJson = room.toJsonObject()
        assertTrue(roomJson.getJSONObject("deliveredAt").optLong("peer_1") > 0L)
        assertTrue(roomJson.getJSONObject("readAt").optLong("peer_1") > 0L)

        val declaredNames = VmChatAndroidBridge::class.java.declaredMethods
            .filter { it.isAnnotationPresent(JavascriptInterface::class.java) }
            .map { it.name }
            .toSet()
        assertTrue(declaredNames.contains("sendChatMessageAsync"))
        assertTrue(declaredNames.contains("markChatRead"))
        assertTrue(declaredNames.contains("setReadReceiptsEnabled"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val html = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(html.contains("Royal Tiger Spinner"))
        assertTrue(html.contains("Soccer Grand Prix Spinner"))
        assertTrue(html.contains("sendChatMessageAsync"))
        assertTrue(html.contains("markChatRead"))
    }

    @Test
    fun `developer send upgrade card rejects broken placeholder and wires test clear send`() {
        assertEquals(
            "https://www.dropbox.com/scl/fi/abc/vmchat.apk?dl=1",
            com.example.data.DeveloperDiagnostics.normalizeUpgradeDownloadUrl(
                "https://www.dropbox.com/scl/fi/abc/vmchat.apk?dl=0"
            )
        )

        var sentUrl = ""
        var sentVersion = ""
        var sentMessage = ""
        var sentForce = false
        var testedUrl = ""
        var cleared = false

        val config = LiveConfig(
            latestVersionCode = 5L,
            latestVersionName = "1.4",
            updateUrl = "https://drive.google.com/file/d/abc123/view?usp=sharing",
            serverBaseUrl = "https://vm-chat-sever.onrender.com",
            announcementTitle = "Reinstall VM Chat",
            announcementText = "Tap Reinstall VM Chat to install v1.4.",
            forceUpdate = false,
        )

        composeTestRule.setContent {
            VmChatTheme {
                DevControlsTab(
                    liveConfig = config,
                    isSaving = false,
                    controlsMessage = null,
                    onSaveControls = { _, _, _, _, _ -> },
                    onSendUpgrade = { url, ver, msg, force ->
                        sentUrl = url
                        sentVersion = ver
                        sentMessage = msg
                        sentForce = force
                    },
                    onTestUpgradeUrl = { url -> testedUrl = url },
                    onClearUpgrade = { cleared = true },
                    onOpenLivePush = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dev_send_upgrade_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_upgrade_url_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_upgrade_version_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_upgrade_force_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_upgrade_message_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_test_upgrade_url_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("https://drive.google.com/file/d/abc123/view?usp=sharing", testedUrl)
        composeTestRule.onNodeWithTag("dev_clear_upgrade_button").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(cleared)
        composeTestRule.onNodeWithTag("dev_send_upgrade_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("https://drive.google.com/file/d/abc123/view?usp=sharing", sentUrl)
        assertEquals(BuildConfig.VERSION_NAME, sentVersion)
        assertEquals("Tap Reinstall VM Chat to install v1.4.", sentMessage)
        assertFalse(sentForce)
    }

    @Test
    fun `broken render placeholder url replaces 404 link with public github apk release`() {
        assertEquals(
            com.example.data.DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL,
            com.example.data.DeveloperDiagnostics.normalizeUpgradeDownloadUrl(
                "https://vm-chat-sever.onrender.com/vmchat.apk"
            )
        )

        var sentUrl = ""
        val brokenConfig = LiveConfig(
            latestVersionCode = 5L,
            latestVersionName = "1.4",
            updateUrl = "https://vm-chat-sever.onrender.com/vmchat.apk",
            serverBaseUrl = "https://vm-chat-sever.onrender.com",
        )
        composeTestRule.setContent {
            VmChatTheme {
                DevControlsTab(
                    liveConfig = brokenConfig,
                    isSaving = false,
                    controlsMessage = null,
                    onSaveControls = { _, _, _, _, _ -> },
                    onSendUpgrade = { url, _, _, _ -> sentUrl = url },
                    onOpenLivePush = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dev_paste_upgrade_url_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_use_github_url_button").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("dev_clear_upgrade_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dev_send_upgrade_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(com.example.data.DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL, sentUrl)
    }

    @Test
    fun `reinstall vm chat dialog shows upgrade action and later dismissal`() {
        var dismissed = false
        val upgradeConfig = LiveConfig(
            latestVersionCode = 99L,
            latestVersionName = "2.5",
            updateUrl = "https://github.com/vibahmatic-a11y/matic-88/releases/latest",
            announcementTitle = "Reinstall VM Chat",
            announcementText = "New VM Chat upgrade ready!",
            forceUpdate = false,
        )
        composeTestRule.setContent {
            VmChatTheme {
                ReinstallVmChatUpgradeDialog(
                    config = upgradeConfig,
                    onDismiss = { dismissed = true },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reinstall_vm_chat_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reinstall_vm_chat_confirm_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reinstall_vm_chat_later_button").assertIsDisplayed().performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `exact arcade spinner assets inline responsive layout and fast chat composer are bundled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tigerBgBytes = context.assets.open("www/img_royal_tiger_bg.jpg").use { it.readBytes() }
        val soccerBgBytes = context.assets.open("www/img_soccer_gp_bg.jpg").use { it.readBytes() }
        assertTrue("Royal Tiger background artwork must be non-empty", tigerBgBytes.size > 10_000)
        assertTrue("Soccer GP background artwork must be non-empty", soccerBgBytes.size > 10_000)
        assertEquals("image/jpeg", guessMimeType("img_royal_tiger_bg.jpg"))
        assertEquals("image/jpeg", guessMimeType("img_soccer_gp_bg.jpg"))

        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("./img_royal_tiger_bg.jpg"))
        assertTrue(vmChatHtml.contains("./img_soccer_gp_bg.jpg"))
        assertTrue(vmChatHtml.contains("repeat(8, minmax(0, 1fr))"))
        assertTrue(vmChatHtml.contains("repeat(4, minmax(0, 1fr))"))
        assertTrue(vmChatHtml.contains("ResizeObserver"))
        assertTrue(vmChatHtml.contains("BONUS-WIN"))
        assertTrue(vmChatHtml.contains("Royal Tiger Spinner"))
        assertTrue(vmChatHtml.contains("Soccer Grand Prix Spinner"))
        assertTrue(vmChatHtml.contains("defaultValue:aeRef.current"))
        assertTrue(vmChatHtml.contains("__vmLastBridgeActRef"))
        assertTrue(vmChatHtml.contains("playBackgroundPlaylist"))
        assertTrue(vmChatHtml.contains("vmWarmAllTracks"))
        assertFalse("Heavy looping background video should be removed", vmChatHtml.contains("WhatsApp_Video_2026-11-27"))
        assertFalse("Unused service worker registration should be removed", vmChatHtml.contains("serviceWorker.register"))
        assertFalse("Unused sw.js reference should be removed", vmChatHtml.contains("/sw.js"))
    }

    @Test
    fun `music playback service notification includes back pause next stop and parses playlist queue`() {
        val serviceController = org.robolectric.Robolectric.buildService(VmMusicPlaybackService::class.java)
        val service = serviceController.create().get()
        val notification = service.buildNotification(
            title = "Song 1",
            folder = "Afrobeats",
            isPlaying = true,
        )
        val actionTitles = notification.actions?.map { it.title?.toString().orEmpty() }.orEmpty()
        assertEquals(listOf("Back", "Pause", "Next", "Stop"), actionTitles)

        val pausedNotification = service.buildNotification(
            title = "Song 1",
            folder = "Afrobeats",
            isPlaying = false,
        )
        val pausedTitles = pausedNotification.actions?.map { it.title?.toString().orEmpty() }.orEmpty()
        assertEquals(listOf("Back", "Play", "Next", "Stop"), pausedTitles)

        val queueJson = """
            [
              {"trackKey":"t1","title":"First Song","folder":"Mix","cacheKey":"t1","streamUrl":""},
              {"trackKey":"t2","title":"Second Song","folder":"Mix","cacheKey":"t2","streamUrl":""},
              {"trackKey":"t3","title":"Last Song","folder":"Mix","cacheKey":"t3","streamUrl":""}
            ]
        """.trimIndent()
        val parsed = VmMusicPlaybackService.parseQueueJson(queueJson)
        assertEquals(3, parsed.size)
        assertEquals("First Song", parsed[0].title)
        assertEquals("Last Song", parsed[2].title)
        assertEquals("all", VmMusicPlaybackService.normalizeRepeatMode(null))
        assertEquals("one", VmMusicPlaybackService.normalizeRepeatMode("ONE"))
        assertEquals("off", VmMusicPlaybackService.normalizeRepeatMode("off"))
    }

    @Test
    fun `manifest locks normal app to portrait with configChanges and video orientation bridge toggles`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val activityInfo = pm.getActivityInfo(
            android.content.ComponentName(context, MainActivity::class.java),
            0
        )
        assertEquals(
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            activityInfo.screenOrientation
        )
        val requiredMask = android.content.pm.ActivityInfo.CONFIG_ORIENTATION or
            android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE
        assertEquals(requiredMask, activityInfo.configChanges and requiredMask)

        val actController = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        val act = actController.get()
        applyVideoFullscreenOrientation(act, landscape = true)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            act.requestedOrientation
        )
        applyVideoFullscreenOrientation(act, landscape = false)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            act.requestedOrientation
        )

        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("__VmVideoRotateBtn"))
        assertTrue(vmChatHtml.contains("__VmRotatableVideoBox"))
        assertTrue(vmChatHtml.contains("setVideoFullscreenOrientation"))
        assertTrue(vmChatHtml.contains("__vmArcadeAudio"))
        assertTrue(vmChatHtml.contains("animateWinCountUp"))
        assertTrue(vmChatHtml.contains("spinningRef"))
        assertTrue(vmChatHtml.contains("tabular-nums"))
        assertFalse("Arcade slots should not dynamically scale up/down during spin", vmChatHtml.contains("scale(1.18)"))
        assertFalse("Inner ring nodes should not dynamically scale up/down during spin", vmChatHtml.contains("scale(1.16)"))
    }

    @Test
    fun `admin live config dialog prefills github apk url and findActivity unwraps dialog wrappers`() {
        val baseActivity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val wrapped = android.view.ContextThemeWrapper(baseActivity, android.R.style.Theme_Material)
        val doubleWrapped = android.view.ContextThemeWrapper(wrapped, android.R.style.Theme_DeviceDefault)
        assertEquals(baseActivity, doubleWrapped.findActivity())

        var publishedUrl = ""
        composeTestRule.setContent {
            VmChatTheme {
                com.example.ui.liveconfig.AdminLiveConfigDialog(
                    initialConfig = LiveConfig(
                        latestVersionCode = 8L,
                        latestVersionName = "1.8",
                        updateUrl = "https://vm-chat-sever.onrender.com/vmchat.apk",
                    ),
                    isPublishing = false,
                    publishMessage = null,
                    onPublish = { _, _, url, _, _, _, _, _, _ -> publishedUrl = url },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(
            com.example.data.DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL
        ).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_publish_live_button").performClick()
        assertEquals(
            com.example.data.DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL,
            publishedUrl,
        )
    }

    @Test
    fun `shared shop and business models serialize cleanly and expose bridge javascript methods`() {
        val listing = com.example.data.CloudShopListing(
            id = "mk_101",
            listingId = "mk_101",
            sellerUid = "seller_a",
            sellerName = "Shop Owner",
            title = "Bluetooth Speaker",
            priceUgx = 85_000L,
            district = "Kampala",
            status = "active",
            viewsCount = 12L,
        )
        val listingJson = listing.toJsonObject()
        assertEquals("mk_101", listingJson.optString("id"))
        assertEquals("seller_a", listingJson.optString("sellerUid"))
        assertEquals("Bluetooth Speaker", listingJson.optString("title"))
        assertEquals(85_000L, listingJson.optLong("priceUgx"))
        assertEquals("active", listingJson.optString("status"))
        assertEquals(12L, listingJson.optLong("viewsCount"))

        val profile = com.example.data.CloudBusinessProfile(
            id = "seller_a",
            ownerUid = "seller_a",
            businessName = "Kampala Electronics",
            automatedRepliesEnabled = true,
            quickReplies = listOf("Available in stock", "Free delivery in CBD"),
        )
        val profileJson = profile.toJsonObject()
        assertEquals("seller_a", profileJson.optString("ownerUid"))
        assertEquals("Kampala Electronics", profileJson.optString("businessName"))
        assertTrue(profileJson.optBoolean("automatedRepliesEnabled"))
        assertEquals(2, profileJson.getJSONArray("quickReplies").length())

        val product = com.example.data.CloudBusinessProduct(
            id = "prod_1",
            productId = "prod_1",
            businessId = "seller_a",
            ownerUid = "seller_a",
            title = "Fast Charger",
            priceUgx = 35_000L,
            inStock = true,
        )
        val productJson = product.toJsonObject()
        assertEquals("prod_1", productJson.optString("id"))
        assertEquals("Fast Charger", productJson.optString("title"))
        assertEquals(35_000L, productJson.optLong("priceUgx"))
        assertTrue(productJson.optBoolean("inStock"))

        val declaredNames = VmChatAndroidBridge::class.java.declaredMethods
            .filter { it.isAnnotationPresent(JavascriptInterface::class.java) }
            .map { it.name }
            .toSet()
        val expectedShopMethods = listOf(
            "getShopListingsJson",
            "upsertShopListingJson",
            "updateShopListingStatus",
            "deleteShopListing",
            "incrementShopListingCounter",
            "getBusinessProfilesJson",
            "upsertBusinessProfileJson",
            "getBusinessProductsJson",
            "upsertBusinessProductJson",
            "deleteBusinessProduct",
        )
        for (methodName in expectedShopMethods) {
            assertTrue("Missing @JavascriptInterface $methodName", declaredNames.contains(methodName))
        }
    }

    @Test
    fun `fast chat sync voice note responsiveness and shared shop markers exist in html`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vmChatHtml = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        assertTrue(vmChatHtml.contains("t?.reqId||t?.requestId"))
        assertTrue(vmChatHtml.contains("VmIngestShopListings"))
        assertTrue(vmChatHtml.contains("VmIngestBusinessProfiles"))
        assertTrue(vmChatHtml.contains("VmIngestBusinessProducts"))
        assertTrue(vmChatHtml.contains("__vmRecToken"))
        assertTrue(vmChatHtml.contains("t===_l()?.uid||Al()"))
    }

    @Test
    fun `messaging upgrade serializes reactions editedAt notification prefs and exposes new bridge methods`() {
        val editedTs = Timestamp(1700001234L, 0)
        val msg = CloudChatMessage(
            id = "m_up_1",
            messageId = "m_up_1",
            chatId = "dm_up",
            senderId = "u1",
            senderName = "Alice",
            type = "text",
            body = """{"text":"Updated"}""",
            reactions = mapOf("u2" to "❤️", "u1" to "👍"),
            editedAt = editedTs,
            createdAt = Timestamp(1700001000L, 0),
        )
        val json = msg.toJsonObject()
        assertEquals(editedTs.toDate().time, json.optLong("editedAtMs"))
        val reactionsJson = json.getJSONObject("reactions")
        assertEquals("❤️", reactionsJson.optString("u2"))
        assertEquals("👍", reactionsJson.optString("u1"))

        val prevSound = VmNotificationHelper.soundEnabled
        val prevPreview = VmNotificationHelper.showPreview
        val prevMuted = VmNotificationHelper.mutedChatIds
        try {
            VmNotificationHelper.updateNotificationPrefs(
                sound = false,
                preview = false,
                mutedIds = setOf("dm_muted"),
            )
            assertFalse(VmNotificationHelper.soundEnabled)
            assertFalse(VmNotificationHelper.showPreview)
            assertTrue(VmNotificationHelper.isChatMuted("dm_muted"))
            assertFalse(VmNotificationHelper.isChatMuted("dm_active"))
        } finally {
            VmNotificationHelper.updateNotificationPrefs(prevSound, prevPreview, prevMuted)
        }

        val declaredNames = VmChatAndroidBridge::class.java.declaredMethods
            .filter { it.isAnnotationPresent(JavascriptInterface::class.java) }
            .map { it.name }
            .toSet()
        listOf(
            "editChatMessage",
            "toggleChatMessageReaction",
            "loadOlderChatMessagesAsync",
            "syncNotificationPrefsJson",
        ).forEach { name ->
            assertTrue("Missing @JavascriptInterface $name", declaredNames.contains(name))
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val html = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        listOf(
            "data-vm-chat-scope",
            "vm-bubble-out-lead",
            "vm-bubble-in-lead",
            "vm-edited-label",
            "vm-composer-bar",
            "vm-composer-pill",
            "toggleChatMessageReaction",
            "editChatMessage",
            "loadOlderChatMessagesAsync",
            "syncNotificationPrefsJson",
            "vm-older-messages-result",
            "Dark Chat",
            "VM Green",
            "Profile photo visibility",
            "Status visibility",
            "Message notification sound",
            "Show message previews in notifications",
        ).forEach { marker ->
            assertTrue("Missing VM-Chat.html marker: $marker", html.contains(marker))
        }
    }

    @Test
    fun `background video delete chat messages and photo crop rotate editor are bundled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val videoBytes = context.assets.open("www/vm_bg_video.mp4").use { it.readBytes() }
        assertTrue("Bundled background video must be non-empty", videoBytes.size > 100_000)
        assertEquals("video/mp4", guessMimeType("vm_bg_video.mp4"))

        val html = context.assets.open("www/VM-Chat.html").bufferedReader().use { it.readText() }
        listOf(
            "vm-header-bg-video",
            "./vm_bg_video.mp4",
            "__vmGetDeletedChatIds",
            "__vmAddDeletedChatId",
            "__vmClearChatAll",
            "Clear chat messages?",
            "Clear Chat Messages",
            "Chat options",
            "Delete message",
            "__VmPhotoEditorHost",
            "__vmOpenPhotoEditor",
            "Adjust Profile Photo (DP)",
            "Preview, Rotate & Crop Photo",
            "Save Cropped Photo",
            "Rotate -90°",
            "Rotate +90°",
        ).forEach { marker ->
            assertTrue("Missing VM-Chat.html marker: $marker", html.contains(marker))
        }
    }
}




