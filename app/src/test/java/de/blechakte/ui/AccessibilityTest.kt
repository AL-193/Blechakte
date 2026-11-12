package de.blechakte.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import de.blechakte.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Die schwebenden Knöpfe müssen im zusammengeführten Bedienungsbaum (den TalkBack vorliest) ihren Text tragen.
 * Mit der ausklappbaren Material-Variante fehlte er dort; TalkBack las auf dem Galaxy S9 nur „Schaltfläche“.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class AccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    /** Ein anklickbarer Knoten mit genau diesem Text im zusammengeführten Baum. */
    private fun waitForLabeledButton(label: String) {
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `Fahrzeug Kosten Tanken und Termin sind fuer TalkBack beschriftet`() {
        waitForLabeledButton("Fahrzeug")

        rule.onNode(hasText("Fahrzeug") and hasClickAction()).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction() and hasText("Spitzname *")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction() and hasText("Spitzname *")).performTextReplacement("Bulli")
        rule.onNode(hasText("Antrieb *") and hasClickAction()).performClick()
        rule.onNodeWithText("Diesel").performClick()
        rule.onNodeWithText("Speichern").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Noch keine Einträge", substring = true).fetchSemanticsNodes().isNotEmpty() }

        waitForLabeledButton("Kosten")
        waitForLabeledButton("Tanken")

        rule.onNodeWithText("Termine").performClick()
        waitForLabeledButton("Termin")
    }
}
