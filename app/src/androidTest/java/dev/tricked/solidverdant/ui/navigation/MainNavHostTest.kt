/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import dev.tricked.solidverdant.R
import dev.tricked.solidverdant.sync.SyncStatus
import dev.tricked.solidverdant.ui.components.AppStatusBanner
import dev.tricked.solidverdant.ui.theme.Dimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainNavHostTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun tappingCalendarTabShowsCalendarContent() {
        composeRule.setContent {
            val nav = rememberNavController()
            MainNavHost(
                navController = nav,
                trackContent = { Text("TRACK_CONTENT") },
                calendarContent = { Text("CALENDAR_CONTENT") },
                statsContent = { Text("STATS_CONTENT") },
            )
        }
        composeRule.onNodeWithText("TRACK_CONTENT").assertIsDisplayed()
        composeRule.onNodeWithText("Calendar").performClick()
        composeRule.onNodeWithText("CALENDAR_CONTENT").assertIsDisplayed()
    }

    @Test
    fun statusMessagesLeaveAllTabsReachableAndRetryAvailableOnlyOnline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var online by mutableStateOf(true)
        var syncStatus by mutableStateOf<SyncStatus>(SyncStatus.Error("offline edit"))
        var retries = 0
        composeRule.setContent {
            MainNavHost(
                navController = rememberNavController(),
                trackContent = { Text("TRACK_CONTENT") },
                calendarContent = { Text("CALENDAR_CONTENT") },
                statsContent = { Text("STATS_CONTENT") },
                reviewContent = { Text("REVIEW_CONTENT") },
                statusBanner = {
                    AppStatusBanner(syncStatus, onRetrySync = { retries++ }, isOnline = online)
                },
            )
        }

        fun checkTabs(message: Int) {
            val banner = composeRule.onNodeWithText(context.getString(message)).assertIsDisplayed()
            for (screen in listOf(Screen.Calendar, Screen.Stats, Screen.Review, Screen.Track)) {
                val tab = composeRule.onNode(hasTestTag("main_nav_${screen.route}"))
                    .assertIsDisplayed()
                    .assertHeightIsAtLeast(Dimens.MinTouchTarget)
                    .assertWidthIsAtLeast(Dimens.MinTouchTarget)
                assertTrue(banner.fetchSemanticsNode().boundsInRoot.bottom <= tab.fetchSemanticsNode().boundsInRoot.top)
                tab.performClick().assertIsSelected()
            }
        }

        checkTabs(R.string.sync_error)
        val retry = composeRule.onNodeWithText(context.getString(R.string.retry))
        retry.assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, retries)
            online = false
        }
        checkTabs(R.string.network_unavailable)
        retry.assertDoesNotExist()

        composeRule.runOnIdle {
            syncStatus = SyncStatus.Idle
            online = true
        }
        checkTabs(R.string.network_restored)
        composeRule.mainClock.advanceTimeBy(3_500)
        composeRule.onNodeWithText(context.getString(R.string.network_restored)).assertDoesNotExist()
        composeRule.onNode(hasTestTag("main_nav_track")).assertIsSelected()
    }

    @Test
    fun tappingTrackFromSyncCenterShowsTrackContent() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            MainNavHost(
                navController = navController,
                trackContent = { Text("TRACK_CONTENT") },
                calendarContent = { Text("CALENDAR_CONTENT") },
                statsContent = { Text("STATS_CONTENT") },
                syncCenterContent = { Text("SYNC_CENTER_CONTENT") },
            )
        }
        composeRule.runOnIdle {
            navController.navigate(SyncRoutes.SYNC_CENTER)
        }
        composeRule.onNodeWithText("SYNC_CENTER_CONTENT").assertIsDisplayed()
        composeRule.onNode(hasTestTag("main_nav_track")).assertIsNotSelected()

        composeRule.onNode(hasTestTag("main_nav_track")).performClick()

        composeRule.onNodeWithText("TRACK_CONTENT").assertIsDisplayed()
        composeRule.onNodeWithText("SYNC_CENTER_CONTENT").assertDoesNotExist()
    }
}
