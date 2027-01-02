/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.robolectric.Robolectric
import org.robolectric.android.controller.ServiceController
import org.robolectric.util.ReflectionHelpers

internal class NotificationServices {
    private val controllers = ArrayDeque<ServiceController<TimeTrackingNotificationService>>()

    fun create(): TimeTrackingNotificationService {
        val controller = Robolectric.buildService(TimeTrackingNotificationService::class.java).create()
        controllers.addFirst(controller)
        return controller.get()
    }

    fun destroyAll() {
        val jobs = controllers.map {
            ReflectionHelpers.getField<CoroutineScope>(it.get(), "serviceScope").coroutineContext.job
        }
        while (controllers.isNotEmpty()) controllers.removeFirst().destroy()

        // DataStore work can still resume on Main after onDestroy requests cancellation.
        runBlocking {
            withTimeout(5_000) { jobs.joinAll() }
        }
    }
}
