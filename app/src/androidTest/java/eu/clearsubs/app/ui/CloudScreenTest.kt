package eu.clearsubs.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import eu.clearsubs.app.R
import eu.clearsubs.app.cloud.CloudBackup
import eu.clearsubs.app.cloud.CloudConfig
import eu.clearsubs.app.cloud.CloudService
import eu.clearsubs.app.cloud.FakeCloud
import eu.clearsubs.app.cloud.FakeData
import eu.clearsubs.app.cloud.LinkStore
import eu.clearsubs.app.cloud.MemoryBlob
import eu.clearsubs.app.cloud.NoGoogle
import eu.clearsubs.app.cloud.OAuth
import eu.clearsubs.app.cloud.PlainSealer
import eu.clearsubs.app.cloud.SaveResult
import eu.clearsubs.app.ui.cloud.CloudScreen
import eu.clearsubs.app.ui.theme.ClearSubsTheme
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** The screen against a cloud in memory; the data of the app is not touched. */
class CloudScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val cloud = FakeCloud()
    private val data = FakeData()
    private val config = CloudConfig(dropboxAppKey = "k", googleRegistered = true)
    private val store = LinkStore(MemoryBlob(), PlainSealer)
    private val backup = CloudBackup(
        config = config,
        store = store,
        oauth = OAuth(config, "eu.test", cloud, System::currentTimeMillis),
        google = NoGoogle,
        transport = cloud,
        deviceId = { "7f3a9c21" },
        prefix = "clearsubs",
        data = data,
        clock = Instant::now,
        schedule = {},
        cancelScheduled = {},
        log = { _, _ -> },
    )

    @After fun forget() {
        CloudBackup.instance = null
    }

    private fun text(id: Int) = rule.activity.getString(id)

    private fun connect() = runBlocking {
        val state = backup.signInPage(CloudService.DROPBOX).substringAfter("state=").substringBefore('&')
        backup.finishSignIn("eu.test://oauth/dropbox?code=c&state=$state")
    }

    private fun show() {
        CloudBackup.instance = backup
        rule.setContent { ClearSubsTheme { CloudScreen(onBack = {}) } }
    }

    private fun await(text: String) =
        rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** A connection with a backup, then connected anew, as on another phone. */
    private fun backupFromBefore() = runBlocking {
        connect()
        assertEquals(SaveResult.SAVED, backup.startWith("first-password"))
        backup.disconnect()
        connect()
    }

    @Test fun aShortOrDifferentPasswordCannotBeConfirmed() {
        connect()
        show()
        await(text(R.string.cloud_set_password))
        rule.onNodeWithText(text(R.string.cloud_set_password)).performClick()
        rule.onNodeWithTag("password").performTextInput("short")
        rule.onNodeWithTag("repeat").performTextInput("short")
        rule.onNodeWithTag("confirm").assertIsNotEnabled()
        rule.onNodeWithTag("password").performTextInput("-but-longer")
        rule.onNodeWithTag("confirm").assertIsNotEnabled()
        rule.onNodeWithTag("repeat").performTextInput("-but-longer")
        rule.onNodeWithTag("confirm").assertIsEnabled()
    }

    @Test fun withBackupsFoundTheChoiceComesBeforeAnyPassword() {
        backupFromBefore()
        show()
        await(text(R.string.cloud_found_title))
        rule.onNodeWithText(text(R.string.cloud_continue)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.cloud_set_password)).assertDoesNotExist()
        assertEquals(1, cloud.files.size)
    }

    @Test fun aBackupIsRestoredOnlyAfterConfirming() {
        backupFromBefore()
        show()
        await(text(R.string.cloud_restore))
        rule.onNodeWithText(text(R.string.cloud_restore)).performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("backup").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("backup").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("password").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("password").performTextInput("first-password")
        rule.onNodeWithTag("confirm").performClick()
        await(text(R.string.import_replace))
        assertNull(data.imported)
        val question = rule.activity.resources.getQuantityString(R.plurals.import_question, 1, 1)
        rule.onNodeWithText(question).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.import_replace)).performClick()
        rule.waitUntil(20_000) { data.imported != null }
        assertEquals(data.text, data.imported)
    }

    @Test fun rotationKeepsThePasswordDialogOpenButClearsTheEntry() {
        connect()
        CloudBackup.instance = backup
        val tester = StateRestorationTester(rule)
        tester.setContent { ClearSubsTheme { CloudScreen(onBack = {}) } }
        await(text(R.string.cloud_set_password))
        rule.onNodeWithText(text(R.string.cloud_set_password)).performClick()
        rule.onNodeWithTag("password").performTextInput("long-enough-password")
        rule.onNodeWithTag("repeat").performTextInput("long-enough-password")
        rule.onNodeWithTag("confirm").assertIsEnabled()

        tester.emulateSavedInstanceStateRestore()

        rule.onNodeWithTag("password").assertIsDisplayed()
        rule.onNodeWithTag("confirm").assertIsNotEnabled()
    }

    @Test fun aListThatCannotBeReadOffersNoNewPassword() {
        backupFromBefore()
        cloud.failList = true
        show()
        await(text(R.string.cloud_retry))
        rule.onNodeWithText(text(R.string.cloud_set_password)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.cloud_disconnect)).assertIsDisplayed()
        cloud.failList = false
        rule.onNodeWithText(text(R.string.cloud_retry)).performClick()
        await(text(R.string.cloud_found_title))
    }

    @Test fun whileStillLookingTheConnectionCanBeDropped() {
        connect()
        cloud.slowList = 6_000
        show()
        rule.onNodeWithText(text(R.string.cloud_disconnect)).performClick()
        rule.onNodeWithTag("confirm").performClick()
        rule.waitUntil(3_000) { backup.link.value == null }
    }

    @Test fun aServiceWithoutRegistrationAndGoogleWithoutPlayServicesAreNotShown() {
        show()
        rule.onNodeWithText("Dropbox").assertIsDisplayed()
        rule.onNodeWithText("Koofr").assertDoesNotExist()
        rule.onNodeWithText("Google Drive").assertDoesNotExist()
    }
}
