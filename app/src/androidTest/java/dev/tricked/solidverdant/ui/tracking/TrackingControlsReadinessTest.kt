/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.ui.tracking

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.tricked.solidverdant.e2e.TestTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TrackingControlsReadinessTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun missingIdentityBlocksStartAndResumeButKeepsPausedStopAvailable() {
        var ready by mutableStateOf(false)
        var state by mutableStateOf(TrackingUiState())
        val actions = mutableListOf<String>()
        composeRule.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TrackingControls(
                    uiState = state,
                    timerIdentityReady = ready,
                    onDescriptionChange = {},
                    onProjectChange = {},
                    onTaskChange = {},
                    onTagsChange = {},
                    onBillableChange = {},
                    onStart = { actions.add("start") },
                    onStop = { actions.add("stop") },
                    onPause = {},
                    onResume = { actions.add("resume") },
                    onUpdate = {},
                )
            }
        }

        val start = composeRule.onNodeWithTag(TestTags.TRACK_START_BUTTON)
        val resume = composeRule.onNodeWithTag(TestTags.TRACK_RESUME_BUTTON)
        start.assertIsNotEnabled()
        composeRule.runOnIdle {
            ready = true
            state = TrackingUiState(isRefreshing = true)
        }
        start.assertIsEnabled().performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("start"), actions)
            ready = false
            state = TrackingUiState(isPaused = true)
        }
        resume.assertIsNotEnabled()
        composeRule.onNodeWithTag(TestTags.TRACK_STOP_BUTTON).assertIsEnabled().performScrollTo().performClick()
        composeRule.runOnIdle {
            ready = true
            state = state.copy(isLoading = true)
        }
        resume.assertIsNotEnabled()
        composeRule.runOnIdle { state = state.copy(isLoading = false) }
        resume.assertIsEnabled().performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf("start", "stop", "resume"), actions) }
    }
}
