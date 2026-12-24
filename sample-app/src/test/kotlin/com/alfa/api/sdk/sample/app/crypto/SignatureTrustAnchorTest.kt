package com.alfa.api.sdk.sample.app.crypto

import com.alfa.api.sdk.crypto.AbstractSignatureService.SignatureAlgorithm
import com.alfa.api.sdk.crypto.impl.CmsSignatureServiceImpl
import com.alfa.api.sdk.crypto.impl.XmlSignatureServiceImpl
import com.alfa.api.sdk.crypto.model.KeyStoreParameters
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.Date
import javax.security.auth.x500.X500Principal

class SignatureTrustAnchorTest {
    private val temporaryKeyStores = mutableListOf<Path>()

    @AfterEach
    fun removeTemporaryKeyStores() {
        temporaryKeyStores.forEach(Files::deleteIfExists)
    }

    @Test
    fun rejectsCmsSignedByCertificateFromContainer() {
        val attacker = createParameters("attacker")
        val verifier = createParameters("verifier")
        val signature = CmsSignatureServiceImpl(attacker, SignatureAlgorithm.RSA)
            .signAttached("untrusted payment".toByteArray())

        assertFalse(CmsSignatureServiceImpl(verifier, SignatureAlgorithm.RSA).verifyAttached(signature))
    }

    @Test
    fun rejectsXmlSignedByCertificateFromKeyInfo() {
        val attacker = createParameters("attacker")
        val verifier = createParameters("verifier")
        val signature = XmlSignatureServiceImpl(attacker, SignatureAlgorithm.RSA)
            .sign("<Payment><Amount>100</Amount></Payment>")

        assertFalse(XmlSignatureServiceImpl(verifier, SignatureAlgorithm.RSA).verify(signature))
    }

    private fun createParameters(alias: String): KeyStoreParameters {
        val password = "test-password"
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = System.currentTimeMillis()
        val name = X500Principal("CN=$alias")
        val certificateHolder = JcaX509v3CertificateBuilder(
            name,
            BigInteger.valueOf(now),
            Date(now - 60_000),
            Date(now + 86_400_000),
            name,
            keyPair.public
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private))
        val certificate = JcaX509CertificateConverter().getCertificate(certificateHolder)
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, password.toCharArray())
            setKeyEntry(alias, keyPair.private, password.toCharArray(), arrayOf(certificate))
        }
        val path = Files.createTempFile("alfa-sdk-$alias-", ".p12")
        temporaryKeyStores.add(path)
        Files.newOutputStream(path).use { keyStore.store(it, password.toCharArray()) }

        return KeyStoreParameters.builder()
            .path(path.toString())
            .type(KeyStoreParameters.KeyStoreType.PKCS12)
            .password(password)
            .privateKey(KeyStoreParameters.PrivateKeyParameters.builder().alias(alias).password(password).build())
            .certificate(KeyStoreParameters.CertificateParameters.builder().alias(alias).build())
            .build()
    }
}
