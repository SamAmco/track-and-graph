/*
 * This file is part of Track & Graph
 *
 * Track & Graph is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Track & Graph is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.samco.trackandgraph.reminders.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.samco.trackandgraph.R
import com.samco.trackandgraph.data.database.dto.Period
import com.samco.trackandgraph.data.database.dto.Reminder
import com.samco.trackandgraph.data.database.dto.ReminderInput
import com.samco.trackandgraph.data.database.dto.ReminderParams
import com.samco.trackandgraph.data.database.dto.supportsTimeOfDay
import com.samco.trackandgraph.selectitemdialog.SelectItemDialog
import com.samco.trackandgraph.selectitemdialog.SelectableItemType
import com.samco.trackandgraph.ui.theming.TnGComposeTheme
import com.samco.trackandgraph.ui.theming.tngColors
import com.samco.trackandgraph.ui.ui.ContinueCancelButtons
import com.samco.trackandgraph.ui.ui.DialogInputSpacing
import com.samco.trackandgraph.ui.ui.InputSpacingLarge
import com.samco.trackandgraph.ui.ui.RowCheckbox
import com.samco.trackandgraph.ui.ui.SelectorButton
import com.samco.trackandgraph.ui.ui.TimeButton
import com.samco.trackandgraph.ui.ui.dateTimeButtonWidth
import org.threeten.bp.LocalTime

@Composable
fun TimeSinceLastReminderConfigurationScreen(
    editReminder: Reminder? = null,
    editParams: ReminderParams.TimeSinceLastParams? = null,
    onUpsertReminder: (ReminderInput) -> Unit,
    onDismiss: () -> Unit,
    viewModel: TimeSinceLastReminderConfigurationViewModel = hiltViewModel<TimeSinceLastReminderConfigurationViewModelImpl>()
) {
    val reminderName by viewModel.reminderName.collectAsState()
    val enabled by viewModel.enabled.collectAsState()
    val firstInterval by viewModel.firstInterval.collectAsState()
    val firstPeriod by viewModel.firstPeriod.collectAsState()
    val secondInterval by viewModel.secondInterval.collectAsState()
    val secondPeriod by viewModel.secondPeriod.collectAsState()
    val hasSecondInterval by viewModel.hasSecondInterval.collectAsState()
    val hasTimeOfDay by viewModel.hasTimeOfDay.collectAsState()
    val selectedTime by viewModel.selectedTime.collectAsState()
    val featureName by viewModel.featureName.collectAsState()
    val continueEnabled by viewModel.continueEnabled.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(editReminder, editParams) {
        viewModel.initializeFromReminder(editReminder, editParams)
    }

    TimeSinceLastReminderConfigurationContent(
        reminderName = reminderName,
        onReminderNameChanged = viewModel::updateReminderName,
        enabled = enabled,
        onEnabledChanged = viewModel::updateEnabled,
        firstInterval = firstInterval,
        onFirstIntervalChanged = viewModel::updateFirstInterval,
        firstPeriod = firstPeriod,
        onFirstPeriodChanged = viewModel::updateFirstPeriod,
        secondInterval = secondInterval,
        onSecondIntervalChanged = viewModel::updateSecondInterval,
        secondPeriod = secondPeriod,
        onSecondPeriodChanged = viewModel::updateSecondPeriod,
        hasSecondInterval = hasSecondInterval,
        onHasSecondIntervalChanged = viewModel::updateHasSecondInterval,
        hasTimeOfDay = hasTimeOfDay,
        onHasTimeOfDayChanged = viewModel::updateHasTimeOfDay,
        selectedTime = selectedTime,
        onTimeSelected = viewModel::updateSelectedTime,
        featureName = featureName,
        onFeatureIdChanged = viewModel::updateFeatureId,
        onInfoClick = { viewModel.onOpenFunctionsRemindersInfo(context) },
        continueEnabled = continueEnabled,
        isEditMode = editReminder != null,
        onConfirm = {
            onUpsertReminder(viewModel.getReminderInput())
        },
        onDismiss = onDismiss
    )
}

@Composable
fun TimeSinceLastReminderConfigurationContent(
    reminderName: String,
    onReminderNameChanged: (String) -> Unit,
    enabled: Boolean,
    onEnabledChanged: (Boolean) -> Unit,
    firstInterval: String,
    onFirstIntervalChanged: (String) -> Unit,
    firstPeriod: Period,
    onFirstPeriodChanged: (Period) -> Unit,
    secondInterval: String,
    onSecondIntervalChanged: (String) -> Unit,
    secondPeriod: Period,
    onSecondPeriodChanged: (Period) -> Unit,
    hasSecondInterval: Boolean,
    onHasSecondIntervalChanged: (Boolean) -> Unit,
    hasTimeOfDay: Boolean,
    onHasTimeOfDayChanged: (Boolean) -> Unit,
    selectedTime: LocalTime,
    onTimeSelected: (LocalTime) -> Unit,
    featureName: String,
    onFeatureIdChanged: (Long?) -> Unit,
    onInfoClick: () -> Unit,
    continueEnabled: Boolean,
    isEditMode: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            focusRequester.requestFocus()
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DialogInputSpacing()

        ReminderNameTextField(
            reminderName = reminderName,
            onReminderNameChanged = onReminderNameChanged,
            enabled = enabled,
            onEnabledChanged = onEnabledChanged,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
        )

        InputSpacingLarge()
        HorizontalDivider()
        InputSpacingLarge()

        // Feature selection section
        Text(
            text = stringResource(R.string.track_feature),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.tngColors.onSurface
        )

        DialogInputSpacing()

        var showFeatureSelectDialog by rememberSaveable { mutableStateOf(false) }

        val selectFeatureText = stringResource(R.string.select_tracker_placeholder)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectorButton(
                modifier = Modifier.weight(1f),
                text = featureName.ifEmpty { selectFeatureText },
                onClick = { showFeatureSelectDialog = true }
            )
            IconButton(onClick = onInfoClick) {
                Icon(
                    painter = painterResource(id = R.drawable.about_icon),
                    contentDescription = stringResource(id = R.string.info)
                )
            }
        }

        if (showFeatureSelectDialog) {
            SelectItemDialog(
                title = stringResource(R.string.select_a_feature),
                selectableTypes = setOf(SelectableItemType.FEATURE),
                onFeatureSelected = { selectedFeatureId ->
                    onFeatureIdChanged(selectedFeatureId)
                    showFeatureSelectDialog = false
                },
                onDismissRequest = {
                    showFeatureSelectDialog = false
                }
            )
        }

        InputSpacingLarge()
        HorizontalDivider()
        InputSpacingLarge()

        // First interval section
        Text(
            text = stringResource(R.string.remind_after),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.tngColors.onSurface
        )

        DialogInputSpacing()

        IntervalPeriodRow(
            interval = firstInterval,
            onIntervalChanged = onFirstIntervalChanged,
            period = firstPeriod,
            onPeriodChanged = onFirstPeriodChanged
        )

        AnimatedVisibility(firstPeriod.supportsTimeOfDay()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DialogInputSpacing()
                RowCheckbox(
                    checked = hasTimeOfDay,
                    onCheckedChange = onHasTimeOfDayChanged,
                    text = stringResource(R.string.at_a_specific_time),
                    textStyle = MaterialTheme.typography.titleSmall,
                )
                AnimatedVisibility(hasTimeOfDay) {
                    Column {
                        DialogInputSpacing()
                        TimeButton(
                            modifier = Modifier.widthIn(min = dateTimeButtonWidth),
                            time = selectedTime,
                            onTimeSelected = onTimeSelected
                        )
                    }
                }
            }
        }

        InputSpacingLarge()
        HorizontalDivider()
        InputSpacingLarge()

        // Second interval section (optional)
        RowCheckbox(
            checked = hasSecondInterval,
            onCheckedChange = onHasSecondIntervalChanged,
            text = stringResource(R.string.then_remind_every),
            textStyle = MaterialTheme.typography.titleSmall,
        )

        AnimatedVisibility(hasSecondInterval) {
            Column {
                DialogInputSpacing()
                IntervalPeriodRow(
                    interval = secondInterval,
                    onIntervalChanged = onSecondIntervalChanged,
                    period = secondPeriod,
                    onPeriodChanged = onSecondPeriodChanged
                )
            }
        }

        DialogInputSpacing()

        // Action buttons
        ContinueCancelButtons(
            cancelVisible = true,
            cancelText = stringResource(R.string.cancel),
            continueText = stringResource(if (isEditMode) R.string.update else R.string.add),
            onContinue = onConfirm,
            continueEnabled = continueEnabled,
            onCancel = onDismiss
        )
    }
}

@Preview(showBackground = true)
@Composable
fun TimeSinceLastReminderConfigurationContentPreview() {
    TnGComposeTheme {
        TimeSinceLastReminderConfigurationContent(
            reminderName = "Exercise Reminder",
            onReminderNameChanged = {},
            enabled = true,
            onEnabledChanged = {},
            firstInterval = "3",
            onFirstIntervalChanged = {},
            firstPeriod = Period.DAYS,
            onFirstPeriodChanged = {},
            secondInterval = "1",
            onSecondIntervalChanged = {},
            secondPeriod = Period.DAYS,
            onSecondPeriodChanged = {},
            hasSecondInterval = true,
            onHasSecondIntervalChanged = {},
            hasTimeOfDay = true,
            onHasTimeOfDayChanged = {},
            selectedTime = LocalTime.of(9, 0),
            onTimeSelected = {},
            featureName = "Exercise Sessions",
            onFeatureIdChanged = {},
            onInfoClick = {},
            continueEnabled = true,
            isEditMode = false,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
