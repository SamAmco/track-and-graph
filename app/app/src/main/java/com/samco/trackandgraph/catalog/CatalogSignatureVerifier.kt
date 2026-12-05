package com.samco.trackandgraph.catalog

import com.samco.trackandgraph.data.assetreader.AssetReader
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.inject.Inject
import kotlin.io.encoding.Base64

/** Verifies exact catalog bytes against a bundled trust key before any catalog Lua is executed. */
class CatalogSignatureVerifier @Inject constructor(private val assetReader: AssetReader) {
    fun verify(bytes: ByteArray, envelope: SignatureData) {
        require(envelope.algorithm == "ECDSA-P256-SHA256") { "Unsupported signature algorithm" }
        require(envelope.keyId.isNotBlank() && '/' !in envelope.keyId && '\\' !in envelope.keyId) {
            "Invalid catalog signing key ID"
        }
        val pem = assetReader.readAssetToString("catalog-keys/${envelope.keyId}")
        val encoded = pem.replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "").filterNot(Char::isWhitespace)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(encoded)))
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(key)
        verifier.update(bytes)
        require(verifier.verify(Base64.decode(envelope.signature))) { "Catalog signature verification failed" }
    }
}
