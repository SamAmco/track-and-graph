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
package com.samco.trackandgraph.functions.repository

import com.samco.trackandgraph.catalog.CatalogSignatureVerifier
import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.dto.LuaFunctionMetadata
import com.samco.trackandgraph.functions.service.FunctionsService
import com.samco.trackandgraph.catalog.SignatureData
import com.samco.trackandgraph.util.Stopwatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

class FunctionsRepositoryImpl @Inject constructor(
    private val functionsService: FunctionsService,
    private val luaEngine: LuaEngine,
    private val signatureVerifier: CatalogSignatureVerifier,
) : FunctionsRepository {

    override suspend fun fetchFunctions(): List<LuaFunctionMetadata> = withContext(Dispatchers.IO) {
        val stopwatch = Stopwatch()
        try {
            val catalogData = functionsService.fetchFunctionsCatalog()
            stopwatch.start()
            val scriptBytes = catalogData.luaScriptBytes

            // Verify signature before processing - throws SignatureVerificationException on any failure
            verifySignature(scriptBytes, catalogData.signatureData)

            // Convert to string only after signature verification
            val script = String(scriptBytes, Charsets.UTF_8)

            val vmLock = luaEngine.acquireVM()
            try {
                luaEngine.runLuaCatalogue(vmLock, script).functions.also {
                    Timber.d("Returning ${it.size} functions from the catalogue")
                }
            } finally {
                luaEngine.releaseVM(vmLock)
            }
        } catch (t: Throwable) {
            Timber.e(t, "Failed to fetch functions catalog")
            throw t
        } finally {
            stopwatch.stop()
            Timber.d("fetchFunctions took ${stopwatch.elapsedMillis}ms to parse the catalogue")
        }
    }

    private fun verifySignature(luaScriptBytes: ByteArray, signatureData: SignatureData) {
        try {
            signatureVerifier.verify(luaScriptBytes, signatureData)
        } catch (e: Exception) {
            throw SignatureVerificationException("Signature verification failed due to: ${e.message}", e)
        }
    }
}
