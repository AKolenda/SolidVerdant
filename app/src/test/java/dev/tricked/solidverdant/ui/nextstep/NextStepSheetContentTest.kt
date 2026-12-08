/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.ui.nextstep

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.tricked.solidverdant.nextstep.CalendarPart
import dev.tricked.solidverdant.nextstep.NextStepChoice
import dev.tricked.solidverdant.nextstep.NextStepPrompt
import dev.tricked.solidverdant.nextstep.PartStage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NextStepSheetContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val part = CalendarPart(
        eventId = 485,
        itemId = 9001,
        partNumber = "M5753",
        customer = "Acme Oilfield",
        purchaseOrder = "4410",
        labels = emptySet(),
        isShipping = false,
        stages = emptyList(),
        stageCompleted = emptyList(),
        turningHours = 2.0,
        millingHours = 1.0,
        nextOutsideProcess = "Phosphate",
    )

    private fun show(prompt: NextStepPrompt, onChoose: (NextStepChoice) -> Unit = {}, onDismiss: () -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme { NextStepSheetContent(prompt = prompt, onChoose = onChoose, onDismiss = onDismiss) }
        }
    }

    @Test
    fun `names the part and job, and sends the tapped choice`() {
        val chosen = mutableListOf<NextStepChoice>()
        val choices = listOf(NextStepChoice.TurningDone, NextStepChoice.SendOut("Phosphate"), NextStepChoice.PartComplete)
        show(NextStepPrompt("entry-1", part, choices), onChoose = { chosen += it })

        composeRule.onNodeWithText("What's next for M5753?").assertExists()
        composeRule.onNodeWithText("Acme Oilfield · PO 4410").assertExists()
        composeRule.onNodeWithTag(NextStepTestTags.choice(0)).assertTextEquals("Turning done → milling")
        composeRule.onNodeWithTag(NextStepTestTags.choice(1)).assertTextEquals("Off to Phosphate")
        composeRule.onNodeWithTag(NextStepTestTags.choice(2)).assertTextEquals("Part complete")

        composeRule.onNodeWithTag(NextStepTestTags.choice(1)).performClick()

        assertEquals(listOf<NextStepChoice>(NextStepChoice.SendOut("Phosphate")), chosen)
    }

    @Test
    fun `not yet changes nothing`() {
        var dismissed = 0
        val chosen = mutableListOf<NextStepChoice>()
        show(NextStepPrompt("entry-1", part, listOf(NextStepChoice.PartComplete)), onChoose = { chosen += it }, onDismiss = { dismissed++ })

        composeRule.onNodeWithTag(NextStepTestTags.NOT_YET).performClick()

        assertEquals(1, dismissed)
        assertEquals(emptyList<NextStepChoice>(), chosen)
    }

    @Test
    fun `a staged part reads as its current stage and the next`() {
        val stage = NextStepChoice.StageDone(1, PartStage("s2", "milling", null), PartStage("s3", "external", "Anodize"))
        val unnamedPart = part.copy(partNumber = "", customer = null, purchaseOrder = null)
        show(NextStepPrompt("entry-1", unnamedPart, listOf(stage)))

        composeRule.onNodeWithText("What's next for this part?").assertExists()
        composeRule.onNodeWithTag(NextStepTestTags.choice(0)).assertTextEquals("Milling done → Anodize")
    }
}
