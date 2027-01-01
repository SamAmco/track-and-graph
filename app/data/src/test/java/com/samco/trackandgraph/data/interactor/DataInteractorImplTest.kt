/*
 *  This file is part of Track & Graph
 *
 *  Track & Graph is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Track & Graph is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.samco.trackandgraph.data.interactor

import com.samco.trackandgraph.data.database.DatabaseTransactionHelper
import com.samco.trackandgraph.data.database.GroupItemDao
import com.samco.trackandgraph.data.database.TrackAndGraphDatabaseDao
import com.samco.trackandgraph.data.database.dto.CreatedComponent
import com.samco.trackandgraph.data.database.dto.CheckedDays
import com.samco.trackandgraph.data.database.dto.DataPoint
import com.samco.trackandgraph.data.database.dto.DataType
import com.samco.trackandgraph.data.database.dto.DeletedGroupInfo
import com.samco.trackandgraph.data.database.dto.GraphEndDate
import com.samco.trackandgraph.data.database.dto.GlobalNote
import com.samco.trackandgraph.data.database.dto.ComponentDeleteRequest
import com.samco.trackandgraph.data.database.dto.LineGraphConfig
import com.samco.trackandgraph.data.database.dto.LineGraphCreateRequest
import com.samco.trackandgraph.data.database.dto.GroupGraphItem
import com.samco.trackandgraph.data.database.dto.MoveComponentRequest
import com.samco.trackandgraph.data.database.dto.Reminder
import com.samco.trackandgraph.data.database.dto.ReminderUpdateRequest
import com.samco.trackandgraph.data.database.dto.ReminderParams
import com.samco.trackandgraph.data.database.entity.GroupItem
import com.samco.trackandgraph.data.database.entity.GroupItemType
import com.samco.trackandgraph.data.database.dto.TrackerCreateRequest
import com.samco.trackandgraph.data.database.dto.TrackerUpdateRequest
import com.samco.trackandgraph.data.database.dto.YRangeType
import com.samco.trackandgraph.data.database.entity.TrackerSuggestionOrder
import com.samco.trackandgraph.data.database.entity.TrackerSuggestionType
import com.samco.trackandgraph.data.database.entity.queryresponse.TrackerWithFeature
import com.samco.trackandgraph.data.dependencyanalyser.DependencyAnalyser
import com.samco.trackandgraph.data.dependencyanalyser.DependencyAnalyserProvider
import com.samco.trackandgraph.data.dependencyanalyser.DependentFeatures
import com.samco.trackandgraph.data.dependencyanalyser.DependentGraphs
import com.samco.trackandgraph.data.dependencyanalyser.OrphanedGraphs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.threeten.bp.OffsetDateTime
import org.threeten.bp.LocalTime
import com.samco.trackandgraph.data.database.entity.Group as GroupEntity

@OptIn(ExperimentalCoroutinesApi::class)
class DataInteractorImplTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var uut: DataInteractorImpl

    private val transactionHelper: DatabaseTransactionHelper =
        object : DatabaseTransactionHelper {
            override suspend fun <R> withTransaction(block: suspend () -> R): R = block()
        }
    private val dao: TrackAndGraphDatabaseDao = mock()
    private val groupItemDao: GroupItemDao = mock()
    private val trackerHelper: TrackerHelper = mock()
    private val functionHelper: FunctionHelper = mock()
    private val reminderHelper: ReminderHelper = mock()
    private val groupHelper: GroupHelper = mock()
    private val graphHelper: GraphHelper = mock()
    private val dependencyAnalyserProvider: DependencyAnalyserProvider = mock()

    @Before
    fun before() {
        Dispatchers.setMain(testDispatcher)

        uut = DataInteractorImpl(
            transactionHelper = transactionHelper,
            dao = dao,
            groupItemDao = groupItemDao,
            io = testDispatcher,
            trackerHelper = trackerHelper,
            functionHelper = functionHelper,
            reminderHelper = reminderHelper,
            groupHelper = groupHelper,
            graphHelper = graphHelper,
            dependencyAnalyserProvider = dependencyAnalyserProvider,
        )
    }

    @Test
    fun `getGroupGraphSync includes grouped reminders`() = runTest {
        val reminder = Reminder(
            id = 7L,
            reminderName = "Morning reminder",
            featureId = null,
            params = ReminderParams.WeekDayParams(
                time = LocalTime.NOON,
                checkedDays = CheckedDays(
                    monday = true,
                    tuesday = false,
                    wednesday = false,
                    thursday = false,
                    friday = false,
                    saturday = false,
                    sunday = false,
                ),
            ),
            unique = true,
        )
        whenever(dao.getRootGroupSync()).thenReturn(GroupEntity(0L, "Root", 0))
        whenever(groupItemDao.getGroupItemsForChild(0L, GroupItemType.GROUP))
            .thenReturn(emptyList())
        whenever(dao.getGroupsForGroupSync(0L)).thenReturn(emptyList())
        whenever(trackerHelper.getTrackersForGroupSync(0L)).thenReturn(emptyList())
        whenever(dao.getGraphsAndStatsByGroupIdSync(0L)).thenReturn(emptyList())
        whenever(functionHelper.getFunctionsForGroupSync(0L)).thenReturn(emptyList())
        whenever(reminderHelper.getRemindersForGroupSync(0L)).thenReturn(listOf(reminder))
        whenever(groupItemDao.getGroupItemsForGroup(0L)).thenReturn(
            listOf(
                GroupItem(
                    id = 11L,
                    groupId = 0L,
                    childId = reminder.id,
                    type = GroupItemType.REMINDER,
                    displayIndex = 0,
                )
            )
        )

        val child = uut.getGroupGraphSync().children.single() as GroupGraphItem.ReminderNode

        assertEquals(11L, child.groupItemId)
        assertEquals(reminder, child.reminder)
        verify(reminderHelper).getRemindersForGroupSync(0L)
        verify(reminderHelper, never()).getAllRemindersSync()
    }

    @Test
    fun `updateReminder emits the affected reminder id`() = runTest {
        val events = mutableListOf<DataUpdateType>()
        val collectJob = launch(testDispatcher) {
            uut.getDataUpdateEvents().collect { events.add(it) }
        }
        val request = ReminderUpdateRequest(id = 42L, reminderName = "Updated")
        yield()

        uut.updateReminder(request)

        assertEquals(listOf(DataUpdateType.Reminder(42L)), events)
        verify(reminderHelper).updateReminder(request)
        collectJob.cancel()
    }

    @Test
    fun `editing a point emits one history refresh and one refresh per dependent graph`() = runTest {
        val old = DataPoint(featureId = 7L, value = 1.0, label = "", note = "")
        val updated = old.copy(value = 2.0)
        val analyser = mock<DependencyAnalyser>()
        whenever(dependencyAnalyserProvider.create()).thenReturn(analyser)
        whenever(analyser.getDependentGraphs(7L)).thenReturn(DependentGraphs(setOf(42L)))
        val events = mutableListOf<DataUpdateType>()
        backgroundScope.launch(testDispatcher) {
            uut.getDataUpdateEvents().collect { events.add(it) }
        }

        uut.replaceDataPoint(old, updated)

        verify(dao).deleteDataPoint(old.toEntity())
        verify(dao).insertDataPoint(updated.toEntity())
        assertEquals(listOf(DataUpdateType.DataPoint(7L), DataUpdateType.GraphOrStatUpdated(42L)), events)
    }

    @Test
    fun `Modifying the data should cause a data update event`() = runTest {

        //PREPARE
        val testCreateRequest = TrackerCreateRequest(
            name = "none",
            groupId = 0L,
            dataType = DataType.CONTINUOUS,
            hasDefaultValue = false,
            defaultValue = 0.0,
            description = "none",
            defaultLabel = ""
        )

        val testUpdateRequest = TrackerUpdateRequest(
            id = 0L,
            name = "updated"
        )

        val dataPointTime = OffsetDateTime.parse("2020-01-02T00:00:00Z")
        val testDataPoint = DataPoint(
            dataPointTime,
            featureId = 0L,
            value = 0.0,
            label = "",
            note = ""
        )

        val noteTime = OffsetDateTime.parse("2020-01-01T00:00:00Z")
        val testGlobalNote = GlobalNote(
            timestamp = noteTime,
            note = "hi hi"
        )

        var count = 0
        val collectJob = launch(testDispatcher) {
            uut.getDataUpdateEvents().collect { count++ }
        }

        whenever(trackerHelper.createTracker(any())).thenReturn(CreatedComponent(componentId = 0L, groupItemId = 0L))
        whenever(dao.getTrackerById(any())).thenReturn(
            TrackerWithFeature(
                id = 0L,
                name = "name",
                featureId = 0L,
                description = "",
                dataType = DataType.CONTINUOUS,
                hasDefaultValue = false,
                defaultValue = 1.0,
                defaultLabel = "",
                suggestionType = TrackerSuggestionType.NONE,
                suggestionOrder = TrackerSuggestionOrder.VALUE_ASCENDING,
            )
        )

        val dependencyAnalyser = mock<DependencyAnalyser>()
        whenever(dependencyAnalyserProvider.create()).thenReturn(dependencyAnalyser)
        whenever(dependencyAnalyser.getOrphanedGraphs()).thenReturn(OrphanedGraphs(emptySet()))
        whenever(dependencyAnalyser.getDependentGraphs(any())).thenReturn(DependentGraphs(emptySet()))
        whenever(dependencyAnalyser.getFeaturesDependingOn(any())).thenReturn(
            DependentFeatures(
                emptySet()
            )
        )

        whenever(groupHelper.deleteGroup(any())).thenReturn(
            DeletedGroupInfo(emptySet()),
            DeletedGroupInfo(emptySet(), deletedReminderIds = setOf(42L)),
        )
        whenever(groupItemDao.getGroupItemById(0L)).thenReturn(
            GroupItem(id = 0L, groupId = 0L, childId = 0L, type = GroupItemType.TRACKER, displayIndex = 0)
        )

        //EXECUTE

        //let the async start collecting
        yield()

        uut.deleteGroup(ComponentDeleteRequest(groupItemId = 0L))
        uut.deleteGroup(ComponentDeleteRequest(groupItemId = 0L))
        uut.createTracker(testCreateRequest) // create tracker emits 2 for tracker and display indices
        uut.updateTracker(testUpdateRequest)
        uut.deleteTracker(ComponentDeleteRequest(groupItemId = 0L))
        uut.deleteDataPoint(testDataPoint)
        uut.insertDataPoint(testDataPoint)
        uut.insertDataPoints(listOf(testDataPoint))
        uut.removeNote(
            noteTime, 0L
        )
        uut.deleteGlobalNote(testGlobalNote)
        uut.insertGlobalNote(testGlobalNote)

        //VERIFY
        // The first group deletion emits only GroupDeleted; the second also emits Reminder.
        assertEquals(13, count)
        collectJob.cancel()
        verify(trackerHelper, times(1)).createTracker(eq(testCreateRequest))
        verify(trackerHelper, times(1)).updateTracker(eq(testUpdateRequest))
    }

    @Test
    fun `moveComponent moves tracker to new group`() = runTest {
        //PREPARE
        val existingItem = GroupItem(
            id = 1,
            groupId = 1L,
            childId = 100L,
            type = GroupItemType.TRACKER,
            displayIndex = 0,
        )
        whenever(groupItemDao.getGroupItemById(1L)).thenReturn(existingItem)

        //EXECUTE
        uut.moveComponent(MoveComponentRequest(groupItemId = 1L, toGroupId = 2L))

        //VERIFY
        verify(groupItemDao).deleteGroupItem(1L)
        verify(groupItemDao).shiftDisplayIndexesDown(2L)
        verify(groupItemDao).insertGroupItem(any())
    }

    @Test
    fun `moveComponent moves only grouped reminder placement`() = runTest {
        //PREPARE
        val groupedPlacement = GroupItem(
            id = 7L,
            groupId = 1L,
            childId = 100L,
            type = GroupItemType.REMINDER,
            displayIndex = 3,
        )
        whenever(groupItemDao.getGroupItemById(groupedPlacement.id))
            .thenReturn(groupedPlacement)

        //EXECUTE
        uut.moveComponent(
            MoveComponentRequest(
                groupItemId = groupedPlacement.id,
                toGroupId = 2L,
            )
        )

        //VERIFY
        verify(groupItemDao).deleteGroupItem(groupedPlacement.id)
        verify(groupItemDao).shiftDisplayIndexesDown(2L)
        verify(groupItemDao).insertGroupItem(
            eq(
                GroupItem(
                    groupId = 2L,
                    displayIndex = 0,
                    childId = groupedPlacement.childId,
                    type = GroupItemType.REMINDER,
                )
            )
        )
        verify(groupItemDao, never()).getGroupItemsForChild(
            groupedPlacement.childId,
            GroupItemType.REMINDER,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `moveComponent rejects moving global reminder placement`() = runTest {
        //PREPARE
        val globalPlacement = GroupItem(
            id = 7L,
            groupId = null,
            childId = 100L,
            type = GroupItemType.REMINDER,
            displayIndex = 3,
        )
        whenever(groupItemDao.getGroupItemById(globalPlacement.id))
            .thenReturn(globalPlacement)

        //EXECUTE
        uut.moveComponent(
            MoveComponentRequest(
                groupItemId = globalPlacement.id,
                toGroupId = 2L,
            )
        )
    }

    @Test
    fun `createLineGraph emits graph created then display index after helper creates placement`() =
        runTest {
            //PREPARE
            val request = LineGraphCreateRequest(
                name = "New graph",
                groupId = 7L,
                config = LineGraphConfig(
                    features = emptyList(),
                    sampleSize = null,
                    yRangeType = YRangeType.DYNAMIC,
                    yFrom = 0.0,
                    yTo = 0.0,
                    endDate = GraphEndDate.Latest,
                )
            )
            val created = CreatedComponent(componentId = 42L, groupItemId = 99L)
            val events = mutableListOf<DataUpdateType>()
            val collectJob = launch(testDispatcher) {
                uut.getDataUpdateEvents().collect { events.add(it) }
            }

            whenever(graphHelper.createLineGraph(eq(request))).thenReturn(created)
            yield()

            //EXECUTE
            val result = uut.createLineGraph(request)

            //VERIFY
            assertEquals(created, result)
            assertEquals(
                listOf(
                    DataUpdateType.GraphOrStatCreated(42L),
                    DataUpdateType.DisplayIndex(7L),
                ),
                events
            )
            verify(graphHelper).createLineGraph(eq(request))
            verify(groupItemDao, never()).shiftDisplayIndexesDown(any())
            collectJob.cancel()
        }

    @Test
    fun `moveComponent does nothing when groupItem does not exist`() = runTest {
        //PREPARE
        whenever(groupItemDao.getGroupItemById(999L)).thenReturn(null)

        //EXECUTE
        uut.moveComponent(MoveComponentRequest(groupItemId = 999L, toGroupId = 2L))

        //VERIFY
        verify(groupItemDao).getGroupItemById(999L)
        verify(groupItemDao, never()).deleteGroupItem(any())
        verify(groupItemDao, never()).shiftDisplayIndexesDown(any())
        verify(groupItemDao, never()).insertGroupItem(any())
    }

    @Test
    fun `moveComponent does nothing when already in target group`() = runTest {
        //PREPARE
        val existingItem = GroupItem(
            id = 1,
            groupId = 1L,
            childId = 100L,
            type = GroupItemType.TRACKER,
            displayIndex = 0,
        )
        whenever(groupItemDao.getGroupItemById(1L)).thenReturn(existingItem)

        //EXECUTE
        uut.moveComponent(MoveComponentRequest(groupItemId = 1L, toGroupId = 1L))

        //VERIFY
        verify(groupItemDao, never()).deleteGroupItem(any())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `moveComponent throws when moving group to own descendant`() = runTest {
        //PREPARE
        val existingItem = GroupItem(
            id = 1,
            groupId = 1L,
            childId = 10L,
            type = GroupItemType.GROUP,
            displayIndex = 0,
        )
        whenever(groupItemDao.getGroupItemById(1L)).thenReturn(existingItem)
        whenever(groupItemDao.getGroupItemsByType(eq(10L), eq(GroupItemType.GROUP)))
            .thenReturn(
                listOf(
                    GroupItem(
                        id = 2,
                        groupId = 10L,
                        childId = 20L,
                        type = GroupItemType.GROUP,
                        displayIndex = 0,
                    )
                )
            )

        //EXECUTE
        uut.moveComponent(MoveComponentRequest(groupItemId = 1L, toGroupId = 20L))
    }
}
