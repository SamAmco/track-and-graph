package com.samco.trackandgraph.graphstatinput.catalog

import android.content.Context
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.data.di.IODispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Local debug publishing uses the same signed catalog format without remote deployment. */
class DebugGraphCatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val parser: GraphCatalogParser,
    private val json: Json,
    @IODispatcher private val io: CoroutineDispatcher,
) : GraphCatalogRepository {
    override fun catalogs() = flow {
        val archive = context.assets.open("graphs-catalog/community-graphs.zip").use { it.readBytes() }
        val signature = context.assets.open("graphs-catalog/community-graphs.sig.json")
            .bufferedReader().use { json.decodeFromString<SignatureData>(it.readText()) }
        emit(parser.parse(archive, signature))
    }.flowOn(io)
}
