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
import com.samco.trackandgraph.data.database.GraphDao
import com.samco.trackandgraph.data.database.GroupItemDao
import com.samco.trackandgraph.data.database.dto.AverageTimeBetweenStat
import com.samco.trackandgraph.data.database.dto.AverageTimeBetweenStatCreateRequest
import com.samco.trackandgraph.data.database.dto.AverageTimeBetweenStatUpdateRequest
import com.samco.trackandgraph.data.database.dto.BarChart
import com.samco.trackandgraph.data.database.dto.BarChartCreateRequest
import com.samco.trackandgraph.data.database.dto.BarChartUpdateRequest
import com.samco.trackandgraph.data.database.dto.ComponentDeleteRequest
import com.samco.trackandgraph.data.database.dto.CreatedComponent
import com.samco.trackandgraph.data.database.dto.GraphOrStat
import com.samco.trackandgraph.data.database.dto.GraphStatType
import com.samco.trackandgraph.data.database.dto.LastValueStat
import com.samco.trackandgraph.data.database.dto.LastValueStatCreateRequest
import com.samco.trackandgraph.data.database.dto.LastValueStatUpdateRequest
import com.samco.trackandgraph.data.database.dto.LineGraphCreateRequest
import com.samco.trackandgraph.data.database.dto.LineGraphUpdateRequest
import com.samco.trackandgraph.data.database.dto.LineGraphWithFeatures
import com.samco.trackandgraph.data.database.dto.LuaGraphCreateRequest
import com.samco.trackandgraph.data.database.dto.LuaGraphSource
import com.samco.trackandgraph.data.database.dto.LuaGraphUpdateRequest
import com.samco.trackandgraph.data.database.dto.LuaGraphWithFeatures
import com.samco.trackandgraph.data.database.dto.PieChart
import com.samco.trackandgraph.data.database.dto.PieChartCreateRequest
import com.samco.trackandgraph.data.database.dto.PieChartUpdateRequest
import com.samco.trackandgraph.data.database.dto.TimeHistogram
import com.samco.trackandgraph.data.database.dto.TimeHistogramCreateRequest
import com.samco.trackandgraph.data.database.dto.TimeHistogramUpdateRequest
import com.samco.trackandgraph.data.database.dto.toEntity
import com.samco.trackandgraph.data.database.entity.GroupItem
import com.samco.trackandgraph.data.database.entity.GroupItemType
import com.samco.trackandgraph.data.database.entity.LuaGraphPackage
import com.samco.trackandgraph.data.database.dto.LuaGraphPackage as LuaGraphPackageDto
import com.samco.trackandgraph.data.di.IODispatcher
import com.samco.trackandgraph.data.time.TimeProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class GraphHelperImpl @Inject constructor(
    private val transactionHelper: DatabaseTransactionHelper,
    private val graphDao: GraphDao,
    private val groupItemDao: GroupItemDao,
    private val timeProvider: TimeProvider,
    @IODispatcher private val io: CoroutineDispatcher,
) : GraphHelper {

    // =========================================================================
    // Create methods
    // =========================================================================

    override suspend fun createLineGraph(request: LineGraphCreateRequest): CreatedComponent = withContext(io) {
        transactionHelper.withTransaction {
            val created =
                insertGraphOrStat(request.name, request.groupId, GraphStatType.LINE_GRAPH)
            val lineGraphId = graphDao.insertLineGraph(
                com.samco.trackandgraph.data.database.entity.LineGraph(
                    id = 0L,
                    graphStatId = created.componentId,
                    sampleSize = request.config.sampleSize,
                    yRangeType = request.config.yRangeType,
                    yFrom = request.config.yFrom,
                    yTo = request.config.yTo,
                    endDate = request.config.endDate
                )
            )
            val features = request.config.features.map { config ->
                com.samco.trackandgraph.data.database.entity.LineGraphFeature(
                    id = 0L,
                    lineGraphId = lineGraphId,
                    featureId = config.featureId,
                    name = config.name,
                    colorIndex = config.colorIndex,
                    averagingMode = config.averagingMode,
                    plottingMode = config.plottingMode,
                    pointStyle = config.pointStyle,
                    offset = config.offset,
                    scale = config.scale,
                    durationPlottingMode = config.durationPlottingMode
                )
            }
            graphDao.insertLineGraphFeatures(features)
            created
        }
    }

    override suspend fun createPieChart(request: PieChartCreateRequest): CreatedComponent = withContext(io) {
        transactionHelper.withTransaction {
            val created =
                insertGraphOrStat(request.name, request.groupId, GraphStatType.PIE_CHART)
            graphDao.insertPieChart(
                com.samco.trackandgraph.data.database.entity.PieChart(
                    id = 0L,
                    graphStatId = created.componentId,
                    featureId = request.config.featureId,
                    sampleSize = request.config.sampleSize,
                    endDate = request.config.endDate,
                    sumByCount = request.config.sumByCount
                )
            )
            created
        }
    }

    override suspend fun createAverageTimeBetweenStat(request: AverageTimeBetweenStatCreateRequest): CreatedComponent =
        withContext(io) {
            transactionHelper.withTransaction {
                val created = insertGraphOrStat(
                    request.name,
                    request.groupId,
                    GraphStatType.AVERAGE_TIME_BETWEEN
                )
                graphDao.insertAverageTimeBetweenStat(
                    com.samco.trackandgraph.data.database.entity.AverageTimeBetweenStat(
                        id = 0L,
                        graphStatId = created.componentId,
                        featureId = request.config.featureId,
                        fromValue = request.config.fromValue,
                        toValue = request.config.toValue,
                        sampleSize = request.config.sampleSize,
                        labels = request.config.labels,
                        endDate = request.config.endDate,
                        filterByRange = request.config.filterByRange,
                        filterByLabels = request.config.filterByLabels
                    )
                )
                created
            }
        }

    override suspend fun createTimeHistogram(request: TimeHistogramCreateRequest): CreatedComponent =
        withContext(io) {
            transactionHelper.withTransaction {
                val created = insertGraphOrStat(
                    request.name,
                    request.groupId,
                    GraphStatType.TIME_HISTOGRAM
                )
                graphDao.insertTimeHistogram(
                    com.samco.trackandgraph.data.database.entity.TimeHistogram(
                        id = 0L,
                        graphStatId = created.componentId,
                        featureId = request.config.featureId,
                        sampleSize = request.config.sampleSize,
                        window = request.config.window,
                        sumByCount = request.config.sumByCount,
                        endDate = request.config.endDate
                    )
                )
                created
            }
        }

    override suspend fun createLastValueStat(request: LastValueStatCreateRequest): CreatedComponent =
        withContext(io) {
            transactionHelper.withTransaction {
                val created = insertGraphOrStat(
                    request.name,
                    request.groupId,
                    GraphStatType.LAST_VALUE
                )
                graphDao.insertLastValueStat(
                    com.samco.trackandgraph.data.database.entity.LastValueStat(
                        id = 0L,
                        graphStatId = created.componentId,
                        featureId = request.config.featureId,
                        endDate = request.config.endDate,
                        fromValue = request.config.fromValue,
                        toValue = request.config.toValue,
                        labels = request.config.labels,
                        filterByRange = request.config.filterByRange,
                        filterByLabels = request.config.filterByLabels
                    )
                )
                created
            }
        }

    override suspend fun createBarChart(request: BarChartCreateRequest): CreatedComponent = withContext(io) {
        transactionHelper.withTransaction {
            val created =
                insertGraphOrStat(request.name, request.groupId, GraphStatType.BAR_CHART)
            graphDao.insertBarChart(
                com.samco.trackandgraph.data.database.entity.BarChart(
                    id = 0L,
                    graphStatId = created.componentId,
                    featureId = request.config.featureId,
                    endDate = request.config.endDate,
                    sampleSize = request.config.sampleSize,
                    yRangeType = request.config.yRangeType,
                    yTo = request.config.yTo,
                    scale = request.config.scale,
                    barPeriod = request.config.barPeriod,
                    sumByCount = request.config.sumByCount
                )
            )
            created
        }
    }

    override suspend fun createLuaGraph(request: LuaGraphCreateRequest): CreatedComponent = withContext(io) {
        transactionHelper.withTransaction {
            val created =
                insertGraphOrStat(request.name, request.groupId, GraphStatType.LUA_SCRIPT)
            ensureLuaGraphPackage(request.config.source)
            val luaGraphId = graphDao.insertLuaGraph(
                request.config.source.toEntity(
                    id = 0L,
                    graphStatId = created.componentId,
                    configuration = request.config.configuration,
                )
            )
            val features = request.config.features.map { config ->
                com.samco.trackandgraph.data.database.entity.LuaGraphFeature(
                    id = 0L,
                    luaGraphId = luaGraphId,
                    featureId = config.featureId,
                    name = config.name
                )
            }
            graphDao.insertLuaGraphFeatures(features)
            created
        }
    }

    // =========================================================================
    // Update methods
    // =========================================================================

    override suspend fun updateLineGraph(request: LineGraphUpdateRequest) = withContext(io) {
        transactionHelper.withTransaction {
            val existing = graphDao.getGraphStatById(request.graphStatId)
            val existingLineGraph = graphDao.getLineGraphByGraphStatId(request.graphStatId)
                ?: throw IllegalArgumentException("Line graph not found for graphStatId: ${request.graphStatId}")

            if (request.name != null) {
                graphDao.updateGraphOrStat(existing.copy(name = request.name))
            }

            if (request.config != null) {
                graphDao.updateLineGraph(
                    existingLineGraph.toLineGraph().copy(
                        sampleSize = request.config.sampleSize,
                        yRangeType = request.config.yRangeType,
                        yFrom = request.config.yFrom,
                        yTo = request.config.yTo,
                        endDate = request.config.endDate
                    )
                )
                graphDao.deleteFeaturesForLineGraph(existingLineGraph.id)
                val features = request.config.features.map { config ->
                    com.samco.trackandgraph.data.database.entity.LineGraphFeature(
                        id = 0L,
                        lineGraphId = existingLineGraph.id,
                        featureId = config.featureId,
                        name = config.name,
                        colorIndex = config.colorIndex,
                        averagingMode = config.averagingMode,
                        plottingMode = config.plottingMode,
                        pointStyle = config.pointStyle,
                        offset = config.offset,
                        scale = config.scale,
                        durationPlottingMode = config.durationPlottingMode
                    )
                }
                graphDao.insertLineGraphFeatures(features)
            }
        }
    }

    override suspend fun updatePieChart(request: PieChartUpdateRequest) = withContext(io) {
        transactionHelper.withTransaction {
            val existing = graphDao.getGraphStatById(request.graphStatId)
            val existingPieChart = graphDao.getPieChartByGraphStatId(request.graphStatId)
                ?: throw IllegalArgumentException("Pie chart not found for graphStatId: ${request.graphStatId}")

            if (request.name != null) {
                graphDao.updateGraphOrStat(existing.copy(name = request.name))
            }

            if (request.config != null) {
                graphDao.updatePieChart(
                    existingPieChart.copy(
                        featureId = request.config.featureId,
                        sampleSize = request.config.sampleSize,
                        endDate = request.config.endDate,
                        sumByCount = request.config.sumByCount
                    )
                )
            }
        }
    }

    override suspend fun updateAverageTimeBetweenStat(request: AverageTimeBetweenStatUpdateRequest) =
        withContext(io) {
            transactionHelper.withTransaction {
                val existing = graphDao.getGraphStatById(request.graphStatId)
                val existingStat =
                    graphDao.getAverageTimeBetweenStatByGraphStatId(request.graphStatId)
                        ?: throw IllegalArgumentException("Average time between stat not found for graphStatId: ${request.graphStatId}")

                if (request.name != null) {
                    graphDao.updateGraphOrStat(existing.copy(name = request.name))
                }

                if (request.config != null) {
                    graphDao.updateAverageTimeBetweenStat(
                        existingStat.copy(
                            featureId = request.config.featureId,
                            fromValue = request.config.fromValue,
                            toValue = request.config.toValue,
                            sampleSize = request.config.sampleSize,
                            labels = request.config.labels,
                            endDate = request.config.endDate,
                            filterByRange = request.config.filterByRange,
                            filterByLabels = request.config.filterByLabels
                        )
                    )
                }
            }
        }

    override suspend fun updateTimeHistogram(request: TimeHistogramUpdateRequest) =
        withContext(io) {
            transactionHelper.withTransaction {
                val existing = graphDao.getGraphStatById(request.graphStatId)
                val existingStat = graphDao.getTimeHistogramByGraphStatId(request.graphStatId)
                    ?: throw IllegalArgumentException("Time histogram not found for graphStatId: ${request.graphStatId}")

                if (request.name != null) {
                    graphDao.updateGraphOrStat(existing.copy(name = request.name))
                }

                if (request.config != null) {
                    graphDao.updateTimeHistogram(
                        existingStat.copy(
                            featureId = request.config.featureId,
                            sampleSize = request.config.sampleSize,
                            window = request.config.window,
                            sumByCount = request.config.sumByCount,
                            endDate = request.config.endDate
                        )
                    )
                }
            }
        }

    override suspend fun updateLastValueStat(request: LastValueStatUpdateRequest) =
        withContext(io) {
            transactionHelper.withTransaction {
                val existing = graphDao.getGraphStatById(request.graphStatId)
                val existingStat = graphDao.getLastValueStatByGraphStatId(request.graphStatId)
                    ?: throw IllegalArgumentException("Last value stat not found for graphStatId: ${request.graphStatId}")

                if (request.name != null) {
                    graphDao.updateGraphOrStat(existing.copy(name = request.name))
                }

                if (request.config != null) {
                    graphDao.updateLastValueStat(
                        existingStat.copy(
                            featureId = request.config.featureId,
                            endDate = request.config.endDate,
                            fromValue = request.config.fromValue,
                            toValue = request.config.toValue,
                            labels = request.config.labels,
                            filterByRange = request.config.filterByRange,
                            filterByLabels = request.config.filterByLabels
                        )
                    )
                }
            }
        }

    override suspend fun updateBarChart(request: BarChartUpdateRequest) = withContext(io) {
        transactionHelper.withTransaction {
            val existing = graphDao.getGraphStatById(request.graphStatId)
            val existingStat = graphDao.getBarChartByGraphStatId(request.graphStatId)
                ?: throw IllegalArgumentException("Bar chart not found for graphStatId: ${request.graphStatId}")

            if (request.name != null) {
                graphDao.updateGraphOrStat(existing.copy(name = request.name))
            }

            if (request.config != null) {
                graphDao.updateBarChart(
                    existingStat.copy(
                        featureId = request.config.featureId,
                        endDate = request.config.endDate,
                        sampleSize = request.config.sampleSize,
                        yRangeType = request.config.yRangeType,
                        yTo = request.config.yTo,
                        scale = request.config.scale,
                        barPeriod = request.config.barPeriod,
                        sumByCount = request.config.sumByCount
                    )
                )
            }
        }
    }

    override suspend fun updateLuaGraph(request: LuaGraphUpdateRequest) = withContext(io) {
        transactionHelper.withTransaction {
            val existing = graphDao.getGraphStatById(request.graphStatId)
            val existingLuaGraph = graphDao.getLuaGraphByGraphStatId(request.graphStatId)
                ?: throw IllegalArgumentException("Lua graph not found for graphStatId: ${request.graphStatId}")

            if (request.name != null) {
                graphDao.updateGraphOrStat(existing.copy(name = request.name))
            }

            if (request.config != null) {
                ensureLuaGraphPackage(request.config.source)
                graphDao.updateLuaGraph(
                    request.config.source.toEntity(
                        id = existingLuaGraph.id,
                        graphStatId = existingLuaGraph.graphStatId,
                        configuration = request.config.configuration,
                    )
                )
                graphDao.deleteFeaturesForLuaGraph(existingLuaGraph.id)
                val features = request.config.features.map { config ->
                    com.samco.trackandgraph.data.database.entity.LuaGraphFeature(
                        id = 0L,
                        luaGraphId = existingLuaGraph.id,
                        featureId = config.featureId,
                        name = config.name
                    )
                }
                graphDao.insertLuaGraphFeatures(features)
                graphDao.deleteUnreferencedLuaGraphPackages()
            }
        }
    }

    private fun ensureLuaGraphPackage(source: LuaGraphSource) {
        if (source !is LuaGraphSource.Package) return
        val packageData = source.packageData
        ensureLuaGraphPackage(
            LuaGraphPackage(
                packageId = packageData.packageId,
                version = packageData.version,
                archive = packageData.archive,
            )
        )
    }

    private fun ensureLuaGraphPackage(
        packageData: LuaGraphPackage,
    ) {
        graphDao.insertLuaGraphPackage(packageData)
    }

    // =========================================================================
    // Delete method
    // =========================================================================

    override suspend fun deleteGraph(request: ComponentDeleteRequest) = withContext(io) {
        transactionHelper.withTransaction {
            val groupItem = groupItemDao.getGroupItemById(request.groupItemId)
                ?: return@withTransaction
            val graphStatId = groupItem.childId

            val groupItems = groupItemDao.getGroupItemsForChild(
                graphStatId,
                GroupItemType.GRAPH
            )

            if (!request.deleteEverywhere && groupItems.size > 1) {
                groupItemDao.deleteGroupItem(request.groupItemId)
                return@withTransaction
            }

            groupItems.forEach { groupItemDao.deleteGroupItem(it.id) }
            graphDao.deleteGraphOrStat(graphStatId)
            graphDao.deleteUnreferencedLuaGraphPackages()
        }
    }

    // =========================================================================
    // Duplicate methods
    // =========================================================================

    override suspend fun duplicateGraphOrStat(groupItemId: Long): CreatedComponent? =
        withContext(io) {
            transactionHelper.withTransaction {
                val originalGroupItem = groupItemDao.getGroupItemById(groupItemId)
                    ?: return@withTransaction null
                val graphStatId = originalGroupItem.childId
                val graphOrStatEntity = graphDao.tryGetGraphStatById(graphStatId)
                    ?: return@withTransaction null

                val created = placeGraphOrStatDuplicate(
                    graphOrStatEntity, originalGroupItem
                )

                val newGraphStatId = created.componentId
                when (graphOrStatEntity.type) {
                    GraphStatType.LINE_GRAPH -> graphDao.getLineGraphByGraphStatId(graphStatId)?.let {
                        val copy = graphDao.insertLineGraph(
                            it.toLineGraph().copy(id = 0L, graphStatId = newGraphStatId)
                        )
                        graphDao.insertLineGraphFeatures(it.features.map { f ->
                            f.copy(id = 0L, lineGraphId = copy)
                        })
                    }
                    GraphStatType.PIE_CHART -> graphDao.getPieChartByGraphStatId(graphStatId)?.let {
                        graphDao.insertPieChart(it.copy(id = 0L, graphStatId = newGraphStatId))
                    }
                    GraphStatType.AVERAGE_TIME_BETWEEN -> graphDao.getAverageTimeBetweenStatByGraphStatId(graphStatId)?.let {
                        graphDao.insertAverageTimeBetweenStat(
                            it.copy(id = 0L, graphStatId = newGraphStatId)
                        )
                    }
                    GraphStatType.TIME_HISTOGRAM -> graphDao.getTimeHistogramByGraphStatId(graphStatId)?.let {
                        graphDao.insertTimeHistogram(it.copy(id = 0L, graphStatId = newGraphStatId))
                    }
                    GraphStatType.LAST_VALUE -> graphDao.getLastValueStatByGraphStatId(graphStatId)?.let {
                        graphDao.insertLastValueStat(it.copy(id = 0L, graphStatId = newGraphStatId))
                    }
                    GraphStatType.BAR_CHART -> graphDao.getBarChartByGraphStatId(graphStatId)?.let {
                        graphDao.insertBarChart(it.copy(id = 0L, graphStatId = newGraphStatId))
                    }
                    GraphStatType.LUA_SCRIPT -> graphDao.getLuaGraphByGraphStatId(graphStatId)?.let {
                        val copy = graphDao.insertLuaGraph(
                            it.toLuaGraph().copy(id = 0L, graphStatId = newGraphStatId)
                        )
                        graphDao.insertLuaGraphFeatures(it.features.map { f ->
                            f.copy(id = 0L, luaGraphId = copy)
                        })
                    }
                }

                created
            }
        }

    // =========================================================================
    // Get methods
    // =========================================================================

    private fun isGraphUnique(graphStatId: Long) =
        groupItemDao.getGroupItemsForChild(graphStatId, GroupItemType.GRAPH).size == 1

    override suspend fun getGraphStatById(graphStatId: Long): GraphOrStat = withContext(io) {
        graphDao.getGraphStatById(graphStatId).let { it.toDto(unique = isGraphUnique(it.id)) }
    }

    override suspend fun tryGetGraphStatById(graphStatId: Long): GraphOrStat? = withContext(io) {
        graphDao.tryGetGraphStatById(graphStatId)?.let { it.toDto(unique = isGraphUnique(it.id)) }
    }

    override suspend fun getLineGraphByGraphStatId(graphStatId: Long): LineGraphWithFeatures? =
        withContext(io) {
            graphDao.getLineGraphByGraphStatId(graphStatId)?.toDto()
        }

    override suspend fun getPieChartByGraphStatId(graphStatId: Long): PieChart? = withContext(io) {
        graphDao.getPieChartByGraphStatId(graphStatId)?.toDto()
    }

    override suspend fun getAverageTimeBetweenStatByGraphStatId(graphStatId: Long): AverageTimeBetweenStat? =
        withContext(io) {
            graphDao.getAverageTimeBetweenStatByGraphStatId(graphStatId)?.toDto()
        }

    override suspend fun getTimeHistogramByGraphStatId(graphStatId: Long): TimeHistogram? =
        withContext(io) {
            graphDao.getTimeHistogramByGraphStatId(graphStatId)?.toDto()
        }

    override suspend fun getLastValueStatByGraphStatId(graphStatId: Long): LastValueStat? =
        withContext(io) {
            graphDao.getLastValueStatByGraphStatId(graphStatId)?.toDto()
        }

    override suspend fun getBarChartByGraphStatId(graphStatId: Long): BarChart? = withContext(io) {
        graphDao.getBarChartByGraphStatId(graphStatId)?.toDto()
    }

    override suspend fun getLuaGraphByGraphStatId(graphStatId: Long): LuaGraphWithFeatures? =
        withContext(io) {
            graphDao.getLuaGraphByGraphStatId(graphStatId)?.toDto()
        }

    override suspend fun getGraphsAndStatsByGroupIdSync(groupId: Long): List<GraphOrStat> =
        withContext(io) {
            graphDao.getGraphsAndStatsByGroupIdSync(groupId).map { entity ->
                entity.toDto(unique = isGraphUnique(entity.id))
            }
        }

    override suspend fun getLuaGraphPackages() = withContext(io) {
        graphDao.getLuaGraphPackages().map {
            LuaGraphPackageDto(it.packageId, it.version, it.archive)
        }
    }

    override suspend fun getLuaGraphPackageVersions() = withContext(io) {
        graphDao.getLuaGraphPackageVersions()
    }

    override suspend fun upgradeLuaGraphPackage(
        packageData: LuaGraphPackageDto,
        previousVersions: List<String>,
    ): List<Long> = withContext(io) {
        transactionHelper.withTransaction {
            val id = packageData.packageId
            // The user may have deleted or changed a graph while the catalog was downloading.
            val affected = graphDao.getLuaGraphStatIdsForPackage(id, previousVersions)
            if (affected.isNotEmpty()) {
                ensureLuaGraphPackage(LuaGraphPackage(id, packageData.version, packageData.archive))
                graphDao.updateLuaGraphPackageReferences(id, previousVersions, packageData.version)
                graphDao.deleteUnreferencedLuaGraphPackages()
            }
            affected
        }
    }

    override suspend fun hasAnyGraphs(): Boolean = withContext(io) { graphDao.hasAnyGraphs() }

    override suspend fun hasAnyLuaGraphs(): Boolean = withContext(io) { graphDao.hasAnyLuaGraphs() }

    // =========================================================================
    // Private helper methods
    // =========================================================================

    private fun insertGraphOrStat(name: String, groupId: Long, type: GraphStatType): CreatedComponent {
        val graphOrStat = com.samco.trackandgraph.data.database.entity.GraphOrStat(
            id = 0L,
            name = name,
            type = type
        )
        val graphStatId = graphDao.insertGraphOrStat(graphOrStat)

        groupItemDao.shiftDisplayIndexesDown(groupId)
        val groupItem = GroupItem(
            groupId = groupId,
            displayIndex = 0,
            childId = graphStatId,
            type = GroupItemType.GRAPH,
            createdAt = timeProvider.epochMilli(),
        )
        val groupItemId = groupItemDao.insertGroupItem(groupItem)

        return CreatedComponent(componentId = graphStatId, groupItemId = groupItemId)
    }

    private fun placeGraphOrStatDuplicate(
        graphOrStat: com.samco.trackandgraph.data.database.entity.GraphOrStat,
        originalGroupItem: GroupItem,
    ): CreatedComponent {
        val newGraphOrStat = graphOrStat.copy(id = 0L)
        val graphStatId = graphDao.insertGraphOrStat(newGraphOrStat)

        val groupId = originalGroupItem.groupId!!
        groupItemDao.shiftDisplayIndexesDownAfter(groupId, originalGroupItem.displayIndex)

        val groupItem = GroupItem(
            groupId = groupId,
            displayIndex = originalGroupItem.displayIndex + 1,
            childId = graphStatId,
            type = GroupItemType.GRAPH,
            createdAt = timeProvider.epochMilli(),
        )
        val groupItemId = groupItemDao.insertGroupItem(groupItem)

        return CreatedComponent(componentId = graphStatId, groupItemId = groupItemId)
    }
}
