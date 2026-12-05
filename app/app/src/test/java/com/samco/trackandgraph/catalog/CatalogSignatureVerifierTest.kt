package com.samco.trackandgraph.catalog

import com.samco.trackandgraph.data.assetreader.AssetReader
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class CatalogSignatureVerifierTest {
    private val assets = mock<AssetReader>()
    private val verifier = CatalogSignatureVerifier(assets)
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `existing signed bytes verify with the shared trust key directory`() {
        val (bytes, signature) = fixture()
        verifier.verify(bytes, signature)
    }

    @Test
    fun `changing signed bytes invalidates signature`() {
        val (bytes, signature) = fixture()
        assertThrows(IllegalArgumentException::class.java) { verifier.verify(bytes + 1.toByte(), signature) }
    }

    @Test
    fun `unknown algorithm is rejected before reading a key`() {
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(byteArrayOf(), SignatureData("key", "unknown", ""))
        }
        verifyNoInteractions(assets)
    }

    @Test
    fun `key IDs cannot escape shared key directory`() {
        for (key in listOf("../key", "a\\key", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                verifier.verify(byteArrayOf(), SignatureData(key, "ECDSA-P256-SHA256", ""))
            }
        }
        verifyNoInteractions(assets)
    }

    private fun fixture(): Pair<ByteArray, SignatureData> {
        val keyId = "debug-20251010T194102Z.pub"
        val key = requireNotNull(javaClass.getResourceAsStream("/catalog-keys/$keyId"))
            .bufferedReader().use { it.readText() }
        whenever(assets.readAssetToString("catalog-keys/$keyId")).thenReturn(key)
        val bytes = requireNotNull(javaClass.getResourceAsStream("/functions-catalog/community-functions.lua"))
            .use { it.readBytes() }
        val signature = requireNotNull(javaClass.getResourceAsStream("/functions-catalog/community-functions.sig.json"))
            .bufferedReader().use { json.decodeFromString<SignatureData>(it.readText()) }
        return bytes to signature.copy(keyId = keyId)
    }
}
