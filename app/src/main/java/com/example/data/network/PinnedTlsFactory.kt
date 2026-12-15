package com.example.data.network

import com.example.data.security.NetworkPolicyValidator
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Builds an OkHttpClient strictly pinned to the SHA-256 fingerprint of the Windows PC's
 * self-signed TLS certificate obtained out-of-band via the one-time QR code.
 *
 * This prevents MITM attacks on local Wi-Fi without requiring internet access or public CAs.
 */
object PinnedTlsFactory {

    fun sha256FingerprintHex(certificate: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        return digest.joinToString(separator = "") { "%02X".format(it) }
    }

    fun verifyCertificateFingerprint(
        certificate: X509Certificate,
        expectedNormalizedHex: String
    ): Boolean {
        val expected = NetworkPolicyValidator.normalizeSha256Fingerprint(expectedNormalizedHex)
        val actual = sha256FingerprintHex(certificate)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.US_ASCII),
            actual.toByteArray(Charsets.US_ASCII)
        )
    }

    fun createPinnedClient(
        expectedFingerprintSha256: String,
        expectedHost: String,
        connectTimeoutSec: Long = 5,
        readTimeoutSec: Long = 10
    ): OkHttpClient {
        val normalizedExpected = NetworkPolicyValidator.normalizeSha256Fingerprint(expectedFingerprintSha256)
        require(NetworkPolicyValidator.isValidSha256Fingerprint(normalizedExpected)) {
            "Huella SHA-256 de certificado inválida."
        }

        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("Autenticación mTLS de cliente no utilizada.")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) {
                    throw CertificateException("El servidor Windows no presentó ningún certificado TLS.")
                }
                val leaf = chain[0]
                if (!verifyCertificateFingerprint(leaf, normalizedExpected)) {
                    val actual = sha256FingerprintHex(leaf)
                    throw CertificateException(
                        "Identidad del PC rechazada: huella TLS no coincide (recibida ${actual.take(12)}…)."
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), SecureRandom())

        val hostnameVerifier = HostnameVerifier { hostname, session ->
            val hostMatches = hostname.equals(expectedHost, ignoreCase = true)
            val peerCert = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
            hostMatches && peerCert != null && verifyCertificateFingerprint(peerCert, normalizedExpected)
        }

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(hostnameVerifier)
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}
