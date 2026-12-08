/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.ui.nextstep

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tricked.solidverdant.R
import dev.tricked.solidverdant.nextstep.NextStepChoice
import dev.tricked.solidverdant.nextstep.NextStepPrompt
import dev.tricked.solidverdant.nextstep.NextStepText
import dev.tricked.solidverdant.ui.theme.Dimens

object NextStepTestTags {
    const val SHEET = "next_step_sheet"
    const val NOT_YET = "next_step_not_yet"
    const val SWITCH = "next_step_switch"
    const val URL_FIELD = "next_step_url"
    fun choice(index: Int) = "next_step_choice_$index"
}

/**
 * Hosts the "what's next" sheet for the whole app, and tells the prompter whether the app is on
 * screen, so a stop made while it is away asks by notification instead.
 */
@Composable
fun NextStepHost(viewModel: NextStepViewModel = hiltViewModel()) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setUiVisible(true)
                Lifecycle.Event.ON_STOP -> viewModel.setUiVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setUiVisible(false)
        }
    }

    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val current = prompt ?: return
    val context = LocalContext.current
    val resources = LocalResources.current
    NextStepSheet(
        prompt = current,
        onChoose = { choice ->
            viewModel.choose(current, choice)
            val message = resources.getString(R.string.next_step_sending, current.part.partNumber.ifBlank { "…" })
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
        onDismiss = { viewModel.dismiss(current) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextStepSheet(prompt: NextStepPrompt, onChoose: (NextStepChoice) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(NextStepTestTags.SHEET),
    ) {
        NextStepSheetContent(prompt = prompt, onChoose = onChoose, onDismiss = onDismiss)
    }
}

/** The sheet's body: the part, one button per choice with the likeliest first, and "Not yet". */
@Composable
fun NextStepSheetContent(prompt: NextStepPrompt, onChoose: (NextStepChoice) -> Unit, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val title = remember(prompt) { NextStepText.title(resources, prompt.part) }
    val jobLine = remember(prompt) { NextStepText.jobLine(resources, prompt.part) }
    val labels = remember(prompt) { prompt.choices.map { NextStepText.choice(resources, it) } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = Dimens.Space24)
            .padding(bottom = Dimens.Space24),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space4)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            jobLine?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        prompt.choices.forEachIndexed { index, choice ->
            val modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag(NextStepTestTags.choice(index))
            if (index == 0) {
                Button(onClick = { onChoose(choice) }, modifier = modifier) { Text(labels[index]) }
            } else {
                OutlinedButton(onClick = { onChoose(choice) }, modifier = modifier) { Text(labels[index]) }
            }
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag(NextStepTestTags.NOT_YET),
        ) {
            Text(stringResource(R.string.next_step_not_yet))
        }
    }
}
