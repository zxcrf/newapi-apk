package com.newapi.admin.data.auth

import java.security.KeyFactory
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Client side of the server's optional password transport encryption (`PASSWORD_LOGIN_ENCRYPTION_ENABLED`,
 * common/password_crypto.go). The preferred "v2" envelope wraps a fresh AES-256 key with RSA-OAEP/SHA-256
 * (label `password-v2`) and seals the password with AES-GCM (AAD `password-v2:<kid>`):
 * `v2.<wrapped key>.<nonce>.<ciphertext+tag>`, all standard base64. The legacy form is plain RSA-OAEP/SHA-256.
 */
object PasswordCrypto {
    private val random = SecureRandom()
    private const val LABEL = "password-v2"

    fun encrypt(publicKeyPem: String, keyId: String, password: String): String {
        val key = parsePublicKey(publicKeyPem)
        return try {
            encryptV2(key, keyId, password)
        } catch (e: Exception) {
            // Some providers reject an OAEP label; the server also accepts the unlabelled legacy format.
            encryptLegacy(key, password)
        }
    }

    private fun encryptV2(key: PublicKey, keyId: String, password: String): String {
        val aesKey = ByteArray(32).also(random::nextBytes)
        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(Cipher.ENCRYPT_MODE, key, oaep(PSource.PSpecified(LABEL.toByteArray(Charsets.UTF_8))))
        val wrapped = rsa.doFinal(aesKey)
        val nonce = ByteArray(12).also(random::nextBytes)
        val gcm = Cipher.getInstance("AES/GCM/NoPadding")
        gcm.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, nonce))
        gcm.updateAAD("$LABEL:$keyId".toByteArray(Charsets.UTF_8))
        val sealed = gcm.doFinal(password.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return listOf("v2", b64.encodeToString(wrapped), b64.encodeToString(nonce), b64.encodeToString(sealed)).joinToString(".")
    }

    private fun encryptLegacy(key: PublicKey, password: String): String {
        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(Cipher.ENCRYPT_MODE, key, oaep(PSource.PSpecified.DEFAULT))
        return Base64.getEncoder().encodeToString(rsa.doFinal(password.toByteArray(Charsets.UTF_8)))
    }

    private fun oaep(label: PSource): OAEPParameterSpec = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, label)

    private fun parsePublicKey(pem: String): PublicKey {
        val body = pem.lineSequence().filterNot { it.startsWith("-----") }.joinToString("").trim()
        val der = Base64.getMimeDecoder().decode(body)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    }
}
