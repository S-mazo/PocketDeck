package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.PairedPcCredential
import com.example.model.PairingQrPayload
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object NetworkPolicyValidator {

    /**
     * Restricts connections to private RFC1918 LAN IPv4 addresses (plus 127.0.0.1 for local tests).
     * Rejects public internet hosts, link-local metadata endpoints (169.254.x.x), and non-IP hostnames.
     */
    fun isAllowedPrivateHost(host: String, allowLoopbackForTest: Boolean = false): Boolean {
        val trimmed = host.trim()
        val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
        val match = ipv4Regex.matchEntire(trimmed) ?: return false
        val octets = match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false

        val (a, b, _, _) = octets
        val isPrivate10 = a == 10
        val isPrivate172 = a == 172 && b in 16..31
        val isPrivate192 = a == 192 && b == 168
        val isLoopback = allowLoopbackForTest && a == 127

        if (!(isPrivate10 || isPrivate172 || isPrivate192 || isLoopback)) return false

        return runCatching {
            val addr = InetAddress.getByName(trimmed)
            addr is Inet4Address && !addr.isLinkLocalAddress && !addr.isMulticastAddress
        }.getOrDefault(false)
    }

    fun normalizeSha256Fingerprint(raw: String): String {
        return raw.trim()
            .removePrefix("sha256:")
            .removePrefix("SHA256:")
            .replace(":", "")
            .replace(" ", "")
            .uppercase()
    }

    fun isValidSha256Fingerprint(raw: String): Boolean {
        val normalized = normalizeSha256Fingerprint(raw)
        return normalized.length == 64 && normalized.all { it in '0'..'9' || it in 'A'..'F' }
    }
}

object PairingQrParser {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val payloadAdapter = moshi.adapter(PairingQrPayload::class.java)

    /**
     * Supports both `pocketdeck://pair?host=192.168.1.25&port=8443&code=...&fp=...&pc=...`
     * and raw JSON payloads produced by the Windows Rust agent.
     */
    fun parse(rawContent: String, allowLoopbackForTest: Boolean = false): Result<PairingQrPayload> {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("El código QR está vacío."))
        }

        val parsed = if (trimmed.startsWith("pocketdeck://", ignoreCase = true)) {
            runCatching {
                val uri = java.net.URI(trimmed)
                val params = uri.rawQuery.orEmpty()
                    .split("&")
                    .mapNotNull { pair ->
                        val parts = pair.split("=", limit = 2)
                        if (parts.size == 2) {
                            java.net.URLDecoder.decode(parts[0], "UTF-8") to
                                java.net.URLDecoder.decode(parts[1], "UTF-8")
                        } else null
                    }
                    .toMap()
                val host = params["host"]
                    ?: throw IllegalArgumentException("Falta la dirección IP del PC.")
                val port = params["port"]?.toIntOrNull()
                    ?: throw IllegalArgumentException("Puerto inválido en el QR.")
                val code = params["code"]
                    ?: throw IllegalArgumentException("Falta el código de emparejamiento de un solo uso.")
                val fp = params["fp"] ?: params["fingerprint_sha256"]
                    ?: throw IllegalArgumentException("Falta la huella SHA-256 del certificado del PC.")
                val pcName = params["pc"] ?: "PC Windows 10"
                PairingQrPayload(
                    host = host.trim(),
                    port = port,
                    code = code.trim(),
                    fingerprintSha256 = NetworkPolicyValidator.normalizeSha256Fingerprint(fp),
                    pcName = pcName.trim()
                )
            }
        } else {
            runCatching {
                payloadAdapter.fromJson(trimmed)
                    ?: throw IllegalArgumentException("Formato JSON de emparejamiento inválido.")
            }.map {
                it.copy(
                    host = it.host.trim(),
                    code = it.code.trim(),
                    fingerprintSha256 = NetworkPolicyValidator.normalizeSha256Fingerprint(it.fingerprintSha256)
                )
            }
        }

        return parsed.mapCatching { payload ->
            if (!NetworkPolicyValidator.isAllowedPrivateHost(payload.host, allowLoopbackForTest)) {
                throw SecurityException(
                    "Conexión bloqueada: ${payload.host} no pertenece a una red Wi-Fi privada local."
                )
            }
            if (payload.port !in 1024..65535) {
                throw IllegalArgumentException("Puerto fuera de rango seguro (1024-65535).")
            }
            if (payload.code.length < 8) {
                throw IllegalArgumentException("Código de emparejamiento incompleto.")
            }
            if (!NetworkPolicyValidator.isValidSha256Fingerprint(payload.fingerprintSha256)) {
                throw SecurityException("La huella SHA-256 del certificado del PC no es válida.")
            }
            payload
        }
    }
}

interface CredentialVault {
    fun save(credential: PairedPcCredential)
    fun load(): PairedPcCredential?
    fun clear()
}

/**
 * Stores paired PC credentials encrypted at rest using AES-256-GCM backed by AndroidKeyStore.
 * Never writes plaintext bearer tokens to SharedPreferences or external storage.
 */
class AndroidKeystoreCredentialStore internal constructor(
    context: Context,
    private val keyAlias: String,
    private val testKeyProvider: (() -> SecretKey)?
) : CredentialVault {

    constructor(context: Context, keyAlias: String = "pocketdeck_pc_credential_aes_v1") :
        this(context, keyAlias, null)

    private val prefs = context.applicationContext.getSharedPreferences(
        "pocketdeck_secure_vault",
        Context.MODE_PRIVATE
    )

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val credentialAdapter = moshi.adapter(StoredCredentialDto::class.java)

    override fun save(credential: PairedPcCredential) {
        val dto = StoredCredentialDto(
            host = credential.host,
            port = credential.port,
            pcName = credential.pcName,
            deviceId = credential.deviceId,
            authToken = credential.authToken,
            certFingerprintSha256 = credential.certFingerprintSha256,
            pairedAtMs = credential.pairedAtMs
        )
        val plainBytes = credentialAdapter.toJson(dto).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val key = getOrCreateSecretKey()
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainBytes)

        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        synchronized(prefs) {
            val previousIv = prefs.getString(KEY_IV, null)
            val previousPayload = prefs.getString(KEY_PAYLOAD, null)
            val committed = prefs.edit()
                .putString(KEY_IV, ivB64)
                .putString(KEY_PAYLOAD, dataB64)
                .commit()

            if (!committed) {
                // SharedPreferences updates its in-memory values even when the disk write fails.
                prefs.edit()
                    .putString(KEY_IV, previousIv)
                    .putString(KEY_PAYLOAD, previousPayload)
                    .apply()
                throw IOException("No se pudieron escribir las credenciales cifradas.")
            }
        }
    }

    override fun load(): PairedPcCredential? {
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null
        val dataB64 = prefs.getString(KEY_PAYLOAD, null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val ciphertext = Base64.decode(dataB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
            val plainJson = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            val dto = credentialAdapter.fromJson(plainJson) ?: return null
            PairedPcCredential(
                host = dto.host,
                port = dto.port,
                pcName = dto.pcName,
                deviceId = dto.deviceId,
                authToken = dto.authToken,
                certFingerprintSha256 = dto.certFingerprintSha256,
                pairedAtMs = dto.pairedAtMs
            )
        }.getOrNull()
    }

    override fun clear() {
        synchronized(prefs) {
            prefs.edit().remove(KEY_IV).remove(KEY_PAYLOAD).apply()
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        testKeyProvider?.let { return it() }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        val existingKey = keyStore.getKey(keyAlias, null)
        if (existingKey != null) {
            return existingKey as SecretKey
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private data class StoredCredentialDto(
        val host: String,
        val port: Int,
        val pcName: String,
        val deviceId: String,
        val authToken: String,
        val certFingerprintSha256: String,
        val pairedAtMs: Long
    )

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_IV = "vault_iv"
        private const val KEY_PAYLOAD = "vault_ciphertext"
    }
}
