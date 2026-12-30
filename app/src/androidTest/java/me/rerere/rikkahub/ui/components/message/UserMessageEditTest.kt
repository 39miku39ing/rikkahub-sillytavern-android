package me.rerere.rikkahub.ui.components.message

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.ui.toast.rememberToasterState
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UserMessageEditTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val body = "Editable message"
    private var edits = 0

    private fun showMessage(
        mode: DisplayMaterialMode = DisplayMaterialMode.GLASS,
        display: DisplaySetting = DisplaySetting(),
        lastMessage: Boolean = false,
    ) {
        val node = MessageNode(messages = listOf(UIMessage.user(body)))
        val settings = Settings(displaySetting = display)
        val navigator = Navigator(mutableListOf())
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalMaterialMode provides mode,
                    LocalSettings provides settings,
                    LocalToaster provides rememberToasterState(),
                    LocalNavController provides navigator,
                ) {
                    ChatMessage(
                        node = node,
                        lastMessage = lastMessage,
                        onEdit = { edits++ },
                        onFork = {},
                        onRegenerate = {},
                        onDelete = {},
                        onShare = {},
                        onUpdate = {},
                        renderCards = false,
                    )
                }
            }
        }
    }

    @Test fun glassTapEditsAndToggleIndependentlyOpensAndClosesActions() {
        showMessage()
        val toggle = compose.onNode(isToggleable())
        val more = compose.onNodeWithContentDescription(context.getString(R.string.more_options))
        compose.onNodeWithText(body).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, edits) }
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
        more.assertIsDisplayed().assertHasClickAction()
        toggle.performClick()
        more.assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, edits) }
    }

    @Test fun glassLongPressOnTextDoesNotEditOrToggleActions() {
        showMessage()
        compose.onNodeWithText(body, useUnmergedTree = true).performTouchInput { longClick() }
        compose.onNode(isToggleable()).assertIsOff()
        compose.runOnIdle { assertEquals(0, edits) }
    }

    @Test fun hiddenMoreStillAllowsAccessibleEdit() {
        showMessage(display = DisplaySetting(hideMessageMoreButton = true))
        val edit = context.getString(R.string.edit)
        compose.onNode(SemanticsMatcher("Edit action") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == edit
        }).performClick()
        compose.runOnIdle { assertEquals(1, edits) }
    }

    @Test fun hiddenBarLeavesOnlyDirectEditOnLatestMessage() {
        showMessage(display = DisplaySetting(hideAllMessageActionBar = true), lastMessage = true)
        compose.onNode(isToggleable()).assertDoesNotExist()
        compose.onNodeWithText(body).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, edits) }
    }

    @Test fun translucentKeepsDirectEditAndVisibleActions() {
        showMessage(mode = DisplayMaterialMode.TRANSLUCENT)
        compose.onNode(isToggleable()).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.more_options)).assertIsDisplayed()
        compose.onNodeWithText(body).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, edits) }
    }
}
