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
@file:OptIn(ExperimentalCoroutinesApi::class)

package com.samco.trackandgraph.adddatapoint

import android.content.Context
import android.os.Parcelable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.samco.trackandgraph.data.database.dto.DataPoint
import com.samco.trackandgraph.data.database.dto.DataType
import com.samco.trackandgraph.data.database.dto.Tracker
import com.samco.trackandgraph.data.database.dto.TrackerSuggestionType
import com.samco.trackandgraph.data.interactor.DataInteractor
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.data.di.MainDispatcher
import com.samco.trackandgraph.helpers.PrefHelper
import com.samco.trackandgraph.helpers.doubleFormatter
import com.samco.trackandgraph.helpers.formatTimeDuration
import com.samco.trackandgraph.remoteconfig.UrlNavigator
import com.samco.trackandgraph.ui.viewmodels.DurationInputViewModel
import com.samco.trackandgraph.ui.viewmodels.DurationInputViewModelImpl
import com.samco.trackandgraph.util.getDoubleFromTextOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import org.threeten.bp.OffsetDateTime
import javax.inject.Inject

@Parcelize
data class SuggestedValueViewData(
    val value: Double?,
    val valueStr: String?,
    val label: String?
) : Parcelable

data class SuggestedValuesViewState(
    val values: List<SuggestedValueViewData>? = null,
    val isLoaded: Boolean = false,
)

data class FieldLockState(
    val valueLocked: Boolean = false,
    val labelLocked: Boolean = false,
    val noteLocked: Boolean = false
) {
    val anyLocked: Boolean get() = valueLocked || labelLocked || noteLocked
}

sealed interface AddDataPointViewModel {
    val name: LiveData<String>
    val timestamp: LiveData<OffsetDateTime>
    val label: TextFieldValue
    val note: TextFieldValue
    val suggestedValues: LiveData<SuggestedValuesViewState>
    val currentValueAsSuggestion: LiveData<SuggestedValueViewData?>
    val lockState: FieldLockState

    val oldDataPoint: DataPoint?

    fun getTracker(): Tracker
    fun updateLabel(label: TextFieldValue)
    fun updateNote(note: TextFieldValue)
    fun updateTimestamp(timestamp: OffsetDateTime)
    fun addDataPoint()
    fun onSuggestedValueSelected(suggestedValue: SuggestedValueViewData)
    fun onSuggestedValueLongPress(suggestedValue: SuggestedValueViewData)
    fun toggleValueLock()
    fun toggleLabelLock()
    fun toggleNoteLock()

    interface NumericalDataPointViewModel : AddDataPointViewModel {
        val value: TextFieldValue
        fun setValueText(value: TextFieldValue)
    }

    interface DurationDataPointViewModel : AddDataPointViewModel, DurationInputViewModel
}

interface AddDataPointsViewModel {

    val hidden: LiveData<Boolean>
    val showTutorial: LiveData<Boolean>
    val updateMode: LiveData<Boolean>
    val indexText: LiveData<String>
    val skipButtonVisible: LiveData<Boolean>
    val currentPageIndex: LiveData<Int>
    val tutorialViewModel: AddDataPointTutorialViewModel
    val showCancelConfirmDialog: LiveData<Boolean>
    val dismissEvents: Flow<Unit>
    val pageViewModels: StateFlow<List<AddDataPointViewModel>>
    val trackedCount: StateFlow<Int>
    val dataPointAddedEvent: Flow<Unit>

    fun onTutorialButtonPressed()

    fun onCancelClicked()
    fun onConfirmCancelConfirmed()
    fun onConfirmCancelDismissed()
    fun onSkipClicked()
    fun onAddClicked()
    fun updateCurrentPage(page: Int)
}

interface AddDataPointsNavigationViewModel : AddDataPointsViewModel {

    fun showAddDataPointDialog(
        trackerId: Long,
        dataPointTimestamp: OffsetDateTime? = null,
        customInitialValue: Double? = null
    )

    fun showAddDataPointsDialog(
        trackerIds: List<Long>,
        dataPointTimestamp: OffsetDateTime? = null,
        customInitialValue: Double? = null
    )

    fun reset()
}

@HiltViewModel
class AddDataPointsViewModelImpl @Inject constructor(
    @param:ApplicationContext private val applicationContext: Context,
    private val dataInteractor: DataInteractor,
    private val suggestedValueHelper: SuggestedValueHelper,
    @param:IODispatcher private val io: CoroutineDispatcher,
    @param:MainDispatcher private val ui: CoroutineDispatcher,
    private val prefHelper: PrefHelper,
    private val urlNavigator: UrlNavigator,
) : ViewModel(), AddDataPointsNavigationViewModel {

    private interface AddDataPointViewModelInner : AddDataPointViewModel {
        var tracked: Boolean
        fun getDouble(): Double
        fun clearUnlockedFields()
    }

    private data class Config(
        val tracker: Tracker,
        val timestamp: OffsetDateTime?,
        val label: String?,
        val value: Double?,
        val note: String?,
        val oldDataPoint: DataPoint?
    )

    private val configFlow = MutableStateFlow<List<Config>>(emptyList())
    private val indexFlow = MutableStateFlow(0)
    override val hidden = MutableLiveData(true)
    override val dismissEvents = MutableSharedFlow<Unit>()
    private val tutorialButtonPresses = MutableSharedFlow<Unit>()

    private val _trackedCount = MutableStateFlow(0)
    override val trackedCount: StateFlow<Int> = _trackedCount

    private val _dataPointAddedEvent = MutableSharedFlow<Unit>()
    override val dataPointAddedEvent: Flow<Unit> = _dataPointAddedEvent

    override val tutorialViewModel = AddDataPointTutorialViewModelImpl {
        viewModelScope.launch {
            urlNavigator.navigateTo(
                applicationContext,
                UrlNavigator.Location.TUTORIAL_TRACKING
            )
        }
    }

    override val showCancelConfirmDialog = MutableLiveData(false)

    //Show the tutorial if the user has no data or if they have pressed the tutorial button
    override val showTutorial: LiveData<Boolean> = merge(
        tutorialButtonPresses
            .map { true }
            .onStart {
                val hasData = dataInteractor.hasAtLeastOneDataPoint()
                emit(!hasData && !prefHelper.getHideDataPointTutorial())
            },
        tutorialViewModel.onTutorialComplete.map { false },
        dismissEvents.map { false }
    )
        .shareIn(viewModelScope, SharingStarted.Eagerly, 1)
        .asLiveData(viewModelScope.coroutineContext)

    init {
        viewModelScope.launch {
            tutorialViewModel.onTutorialComplete.collect {
                prefHelper.setHideDataPointTutorial(true)
            }
        }
    }

    override fun onTutorialButtonPressed() {
        viewModelScope.launch { tutorialButtonPresses.emit(Unit) }
    }

    override val currentPageIndex = indexFlow
        .asLiveData(viewModelScope.coroutineContext)

    private val _pageViewModels : StateFlow<List<AddDataPointViewModelInner>> = configFlow
        .map { it.map { config -> createViewModel(config) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    override val pageViewModels: StateFlow<List<AddDataPointViewModel>> = _pageViewModels

    private fun createViewModel(config: Config): AddDataPointViewModelInner {
        return when (config.tracker.dataType) {
            DataType.DURATION -> DataPointDurationViewModel(config)
            DataType.CONTINUOUS -> getNumericalViewModel(config)
        }
    }

    private val now get() = OffsetDateTime.now()

    private val lastSelectedTimestampGlobal = MutableSharedFlow<OffsetDateTime>()

    private abstract inner class AddDataPointBaseViewModelImpl(
        protected val config: Config
    ) : AddDataPointViewModelInner {

        override var tracked = false
        override val oldDataPoint = config.oldDataPoint
        override val name = MutableLiveData(config.tracker.name)

        override var lockState by mutableStateOf(FieldLockState())
            protected set

        override fun toggleValueLock() {
            lockState = lockState.copy(valueLocked = !lockState.valueLocked)
        }

        override fun toggleLabelLock() {
            lockState = lockState.copy(labelLocked = !lockState.labelLocked)
        }

        override fun toggleNoteLock() {
            lockState = lockState.copy(noteLocked = !lockState.noteLocked)
        }

        protected open fun clearValue() {}

        override fun clearUnlockedFields() {
            if (!lockState.valueLocked) clearValue()
            if (!lockState.labelLocked) label = TextFieldValue("")
            if (!lockState.noteLocked) note = TextFieldValue("")
        }

        private val onTimestampSelected = MutableSharedFlow<OffsetDateTime>()
        override val timestamp = merge(
            onTimestampSelected,
            lastSelectedTimestampGlobal.takeWhile { !tracked }
        )
            .onStart { emit(config.timestamp ?: now) }
            .shareIn(viewModelScope, SharingStarted.Eagerly, 1)
            .asLiveData(viewModelScope.coroutineContext)

        override var label by mutableStateOf(TextFieldValue(config.label ?: ""))
        override var note by mutableStateOf(TextFieldValue(config.note ?: ""))

        override val suggestedValues: LiveData<SuggestedValuesViewState> = flow {
            var latestValues = emptyList<SuggestedValueViewData>()
            suggestedValueHelper.getSuggestedValues(config.tracker).collect { list ->
                latestValues = list.map {
                    SuggestedValueViewData(
                        value = it.value,
                        valueStr = getValueString(it.value, config.tracker.dataType.isDuration()),
                        label = it.label,
                    )
                }
                emit(SuggestedValuesViewState(values = latestValues))
            }
            emit(SuggestedValuesViewState(values = latestValues, isLoaded = true))
        }
            .flowOn(io)
            .stateIn(viewModelScope, SharingStarted.Lazily, SuggestedValuesViewState())
            .asLiveData(viewModelScope.coroutineContext)

        protected val onUpdateCurrentSuggestion = MutableSharedFlow<Unit>()

        override val currentValueAsSuggestion: LiveData<SuggestedValueViewData?> =
            onUpdateCurrentSuggestion
                .map { getAsSuggestedValue(getDouble(), label.text) }
                .onStart {
                    config.oldDataPoint?.let { emit(getAsSuggestedValue(it.value, it.label)) }
                }
                .asLiveData(viewModelScope.coroutineContext)

        private fun getAsSuggestedValue(value: Double, label: String): SuggestedValueViewData? {
            return when (config.tracker.suggestionType) {
                TrackerSuggestionType.NONE -> null
                TrackerSuggestionType.LABEL_ONLY -> SuggestedValueViewData(
                    value = null,
                    valueStr = null,
                    label = label
                )

                TrackerSuggestionType.VALUE_ONLY -> SuggestedValueViewData(
                    value = value,
                    valueStr = getValueString(value, config.tracker.dataType.isDuration()),
                    label = null
                )

                TrackerSuggestionType.VALUE_AND_LABEL -> SuggestedValueViewData(
                    value = value,
                    valueStr = getValueString(value, config.tracker.dataType.isDuration()),
                    label = label.ifEmpty { null }
                )
            }
        }

        private fun getValueString(value: Double?, isDuration: Boolean): String? = when {
            value == null -> null
            isDuration -> formatTimeDuration(value.toLong())
            else -> doubleFormatter.format(value)
        }

        override fun getTracker() = config.tracker

        override fun addDataPoint() = onAddClicked()

        override fun updateLabel(label: TextFieldValue) {
            this.label = label
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
        }

        override fun updateNote(note: TextFieldValue) {
            this.note = note
        }

        override fun updateTimestamp(timestamp: OffsetDateTime) {
            viewModelScope.launch {
                lastSelectedTimestampGlobal.emit(timestamp)
                onTimestampSelected.emit(timestamp)
            }
        }

        override fun onSuggestedValueLongPress(suggestedValue: SuggestedValueViewData) {
            setLabelFromSuggestedValue(suggestedValue)
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
            if (suggestedValue.value == null) onAddClicked()
        }

        override fun onSuggestedValueSelected(suggestedValue: SuggestedValueViewData) {
            setLabelFromSuggestedValue(suggestedValue)
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
            if (suggestedValue.value != null) onAddClicked()
        }

        private fun setLabelFromSuggestedValue(suggestedValue: SuggestedValueViewData) {
            suggestedValue.label?.let { this.label = TextFieldValue(it, TextRange(it.length)) }
        }
    }

    private fun getNumericalViewModel(config: Config) =
        object : AddDataPointViewModel.NumericalDataPointViewModel,
            AddDataPointBaseViewModelImpl(config) {

            private val initialValue = config.value?.toString() ?: ""
            override var value by mutableStateOf(
                TextFieldValue(
                    initialValue,
                    TextRange(initialValue.length)
                )
            )

            override fun setValueText(value: TextFieldValue) {
                this.value = value
                viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
            }

            override fun onSuggestedValueSelected(suggestedValue: SuggestedValueViewData) {
                setValueFromSuggestedValue(suggestedValue)
                super.onSuggestedValueSelected(suggestedValue)
            }

            override fun getDouble(): Double = getDoubleFromTextOrNull(value.text) ?: 1.0

            override fun onSuggestedValueLongPress(suggestedValue: SuggestedValueViewData) {
                setValueFromSuggestedValue(suggestedValue)
                super.onSuggestedValueLongPress(suggestedValue)
            }

            private fun setValueFromSuggestedValue(suggestedValue: SuggestedValueViewData) {
                suggestedValue.value?.let {
                    this.value = TextFieldValue(it.toString(), TextRange(0, it.toString().length))
                }
            }

            override fun clearValue() {
                this.value = TextFieldValue("")
            }
        }

    private inner class DataPointDurationViewModel(
        config: Config,
        private val durationInputViewModel: DurationInputViewModel = DurationInputViewModelImpl()
    ) :
        DurationInputViewModel by durationInputViewModel,
        AddDataPointBaseViewModelImpl(config),
        AddDataPointViewModel.DurationDataPointViewModel {

        init {
            durationInputViewModel.setDurationFromDouble(config.value ?: 0.0)
        }

        override fun setHoursText(value: TextFieldValue) {
            durationInputViewModel.setHoursText(value)
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
        }

        override fun setMinutesText(value: TextFieldValue) {
            durationInputViewModel.setMinutesText(value)
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
        }

        override fun setSecondsText(value: TextFieldValue) {
            durationInputViewModel.setSecondsText(value)
            viewModelScope.launch { onUpdateCurrentSuggestion.emit(Unit) }
        }

        override fun onSuggestedValueSelected(suggestedValue: SuggestedValueViewData) {
            suggestedValue.value?.let { this.setDurationFromDouble(it) }
            super.onSuggestedValueSelected(suggestedValue)
        }

        override fun getDouble(): Double = getDurationAsDouble()

        override fun onSuggestedValueLongPress(suggestedValue: SuggestedValueViewData) {
            suggestedValue.value?.let { this.setDurationFromDouble(it) }
            super.onSuggestedValueLongPress(suggestedValue)
        }

        override fun clearValue() {
            durationInputViewModel.setDurationFromDouble(0.0)
        }
    }

    override val updateMode: LiveData<Boolean> = configFlow.map {
        it.size == 1 && it[0].timestamp != null
    }.asLiveData(viewModelScope.coroutineContext)

    override val indexText = combine(indexFlow, configFlow) { index, configs ->
        if (configs.size == 1) ""
        else "${index + 1} / ${configs.size}"
    }.asLiveData(viewModelScope.coroutineContext)

    override val skipButtonVisible = combine(indexFlow, configFlow) { index, configs ->
        if (configs.size == 1) false
        else index < configs.size
    }.asLiveData(viewModelScope.coroutineContext)

    private var initialized = false

    override fun onCancelClicked() {
        onCurrentViewModel {
            if (it.note.text.isNotEmpty() && this.showCancelConfirmDialog.value == false)
                this.showCancelConfirmDialog.value = true
            else withContext(ui) { dismiss() }
        }
    }

    override fun onConfirmCancelConfirmed() = dismiss()

    override fun onConfirmCancelDismissed() {
        showCancelConfirmDialog.value = false
    }

    private fun onCurrentViewModel(action: suspend (AddDataPointViewModelInner) -> Unit) =
        viewModelScope.launch {
            combine(indexFlow, _pageViewModels) { index, viewModels -> viewModels.getOrNull(index) }
                .take(1)
                .filterNotNull()
                .collect { action(it) }
        }

    override fun onSkipClicked() = incrementPageIndex()

    override fun onAddClicked() {
        onCurrentViewModel { insertDataPoint(it) }
    }

    private suspend fun insertDataPoint(viewModel: AddDataPointViewModelInner) {
        getDataPoint(viewModel)?.let { newDataPoint ->
            val oldDataPoint = viewModel.oldDataPoint
            if (oldDataPoint == null) {
                dataInteractor.insertDataPoint(newDataPoint)
            } else {
                dataInteractor.replaceDataPoint(oldDataPoint, newDataPoint)
            }
            // Increment tracked count and emit event for UI feedback
            _trackedCount.value++
            _dataPointAddedEvent.emit(Unit)
            if (viewModel.lockState.anyLocked) {
                // Add 1 millisecond to timestamp to avoid primary key conflicts
                viewModel.updateTimestamp(newDataPoint.timestamp.plusNanos(1_000_000))
                // Clear unlocked fields but keep locked ones
                withContext(ui) { viewModel.clearUnlockedFields() }
                // Don't advance to next page - stay on current page
                // Don't set tracked = true so user can continue changing time manually
            } else {
                withContext(ui) { incrementPageIndex() }
                viewModel.tracked = true
            }
        }
    }

    private fun getDataPoint(viewModel: AddDataPointViewModelInner): DataPoint? {
        val timestamp = viewModel.timestamp.value ?: return null
        return DataPoint(
            timestamp = timestamp,
            featureId = viewModel.getTracker().featureId,
            value = viewModel.getDouble(),
            label = viewModel.label.text,
            note = viewModel.note.text
        )
    }

    override fun updateCurrentPage(page: Int) {
        setPageIndex(page)
    }

    private fun incrementPageIndex() {
        if (!setPageIndex(indexFlow.value + 1)) dismiss()
    }

    private fun setPageIndex(index: Int): Boolean {
        return if (index >= 0 && index < configFlow.value.size) {
            if (index != indexFlow.value) {
                // Reset tracked count when changing pages
                _trackedCount.value = 0
            }
            indexFlow.value = index
            true
        } else false
    }

    override fun showAddDataPointDialog(
        trackerId: Long,
        dataPointTimestamp: OffsetDateTime?,
        customInitialValue: Double?
    ) = showAddDataPointsDialog(listOf(trackerId), dataPointTimestamp, customInitialValue)

    override fun showAddDataPointsDialog(
        trackerIds: List<Long>,
        dataPointTimestamp: OffsetDateTime?,
        customInitialValue: Double?
    ) {
        if (initialized) return
        initialized = true
        hidden.value = false

        viewModelScope.launch(io) {
            val configs = trackerIds
                .mapNotNull { dataInteractor.getTrackerById(it) }
                .map { getConfig(it, dataPointTimestamp, customInitialValue) }

            if (configs.isEmpty()) withContext(ui) { dismiss() }
            else configFlow.emit(configs)
        }
    }

    private suspend fun getConfig(
        tracker: Tracker,
        dataPointTimestamp: OffsetDateTime?,
        customInitialValue: Double?
    ): Config {
        val dataPoint = dataPointTimestamp?.let { timestamp ->
            dataInteractor.getDataPointByTimestampAndTrackerSync(
                tracker.id,
                timestamp
            )
        }
        return Config(
            tracker = tracker,
            timestamp = dataPointTimestamp,
            label = dataPoint?.label,
            value = customInitialValue ?: dataPoint?.value,
            note = dataPoint?.note,
            oldDataPoint = dataPoint
        )
    }

    private fun dismiss() {
        hidden.value = true
        viewModelScope.launch { dismissEvents.emit(Unit) }
    }

    override fun reset() {
        showCancelConfirmDialog.value = false
        indexFlow.value = 0
        _trackedCount.value = 0
        lastSelectedTimestampGlobal.resetReplayCache()
        initialized = false
        tutorialViewModel.reset()
        configFlow.value = emptyList()
    }

    override fun onCleared() {
        super.onCleared()
        tutorialViewModel.cancel()
    }
}
