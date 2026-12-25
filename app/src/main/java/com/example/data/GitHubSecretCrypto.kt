package com.example.data

import org.bouncycastle.crypto.digests.Blake2bDigest
import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.math.ec.rfc7748.X25519
import org.bouncycastle.util.encoders.Base64
import java.security.SecureRandom
import java.util.Arrays

/**
 * Pure-JVM implementation of libsodium's `crypto_box_seal` (X25519 + BLAKE2b-192 + HSalsa20 + XSalsa20-Poly1305)
 * required by GitHub Actions Secrets API (`PUT /repos/{owner}/{repo}/actions/secrets/{name}`).
 *
 * Uses BouncyCastle primitives directly without registering a JCA provider.
 * Zeroes sensitive intermediate buffers immediately after use and never logs secret content.
 */
object GitHubSecretCrypto {

    private const val PUBLIC_KEY_BYTES = 32
    private const val SECRET_KEY_BYTES = 32
    private const val NONCE_BYTES = 24
    private const val MAC_BYTES = 16
    private const val SUBKEY_BYTES = 32

    private val secureRandom = SecureRandom()

    fun encryptSecretForGitHub(secretValue: String, base64PublicKey: String): String {
        val publicKey = Base64.decode(base64PublicKey.trim())
        require(publicKey.size == PUBLIC_KEY_BYTES) {
            "Invalid GitHub repository public key length: ${publicKey.size}"
        }
        val plaintext = secretValue.toByteArray(Charsets.UTF_8)
        return try {
            val sealed = sealBox(plaintext, publicKey)
            Base64.toBase64String(sealed)
        } finally {
            Arrays.fill(plaintext, 0.toByte())
            Arrays.fill(publicKey, 0.toByte())
        }
    }

    /**
     * Wire format (identical to libsodium `crypto_box_seal`):
     * `ephemeralPublicKey (32B) || poly1305Tag (16B) || ciphertext (plaintext.size B)`
     */
    fun sealBox(plaintext: ByteArray, recipientPublicKey: ByteArray): ByteArray {
        require(recipientPublicKey.size == PUBLIC_KEY_BYTES) {
            "Recipient public key must be 32 bytes"
        }
        val ephemeralSecretKey = ByteArray(SECRET_KEY_BYTES)
        secureRandom.nextBytes(ephemeralSecretKey)
        // Clamp per Curve25519 / RFC 7748
        ephemeralSecretKey[0] = (ephemeralSecretKey[0].toInt() and 248).toByte()
        ephemeralSecretKey[31] = ((ephemeralSecretKey[31].toInt() and 127) or 64).toByte()

        val ephemeralPublicKey = ByteArray(PUBLIC_KEY_BYTES)
        val sharedSecret = ByteArray(SECRET_KEY_BYTES)
        val boxKey = ByteArray(SUBKEY_BYTES)
        val nonce = ByteArray(NONCE_BYTES)
        val polyKey = ByteArray(SUBKEY_BYTES)
        val zeroBlock = ByteArray(64)
        val keystreamBlock = ByteArray(64)
        val tag = ByteArray(MAC_BYTES)
        val ciphertext = ByteArray(plaintext.size)

        try {
            X25519.scalarMultBase(ephemeralSecretKey, 0, ephemeralPublicKey, 0)
            X25519.scalarMult(ephemeralSecretKey, 0, recipientPublicKey, 0, sharedSecret, 0)
            deriveSealNonce(ephemeralPublicKey, recipientPublicKey, nonce)
            hsalsa20ZeroNonce(sharedSecret, boxKey)

            val cipher = XSalsa20Engine()
            cipher.init(true, ParametersWithIV(KeyParameter(boxKey), nonce))
            // First 32 bytes of XSalsa20 block 0 are the Poly1305 one-time key; next 32 bytes are discarded
            cipher.processBytes(zeroBlock, 0, 64, keystreamBlock, 0)
            System.arraycopy(keystreamBlock, 0, polyKey, 0, SUBKEY_BYTES)

            if (plaintext.isNotEmpty()) {
                cipher.processBytes(plaintext, 0, plaintext.size, ciphertext, 0)
            }

            val poly = Poly1305()
            poly.init(KeyParameter(polyKey))
            if (ciphertext.isNotEmpty()) {
                poly.update(ciphertext, 0, ciphertext.size)
            }
            poly.doFinal(tag, 0)

            val output = ByteArray(PUBLIC_KEY_BYTES + MAC_BYTES + ciphertext.size)
            System.arraycopy(ephemeralPublicKey, 0, output, 0, PUBLIC_KEY_BYTES)
            System.arraycopy(tag, 0, output, PUBLIC_KEY_BYTES, MAC_BYTES)
            if (ciphertext.isNotEmpty()) {
                System.arraycopy(ciphertext, 0, output, PUBLIC_KEY_BYTES + MAC_BYTES, ciphertext.size)
            }
            return output
        } finally {
            Arrays.fill(ephemeralSecretKey, 0.toByte())
            Arrays.fill(sharedSecret, 0.toByte())
            Arrays.fill(boxKey, 0.toByte())
            Arrays.fill(nonce, 0.toByte())
            Arrays.fill(polyKey, 0.toByte())
            Arrays.fill(keystreamBlock, 0.toByte())
        }
    }

    /**
     * Opens a sealed box using the recipient's X25519 key pair.
     * Used strictly for automated unit-test verification of `sealBox`.
     */
    internal fun openSealedBox(
        sealed: ByteArray,
        recipientPublicKey: ByteArray,
        recipientSecretKey: ByteArray
    ): ByteArray {
        require(sealed.size >= PUBLIC_KEY_BYTES + MAC_BYTES) { "Sealed box too short" }
        require(recipientPublicKey.size == PUBLIC_KEY_BYTES) { "Invalid public key size" }
        require(recipientSecretKey.size == SECRET_KEY_BYTES) { "Invalid secret key size" }

        val ephemeralPublicKey = sealed.copyOfRange(0, PUBLIC_KEY_BYTES)
        val receivedTag = sealed.copyOfRange(PUBLIC_KEY_BYTES, PUBLIC_KEY_BYTES + MAC_BYTES)
        val ciphertext = sealed.copyOfRange(PUBLIC_KEY_BYTES + MAC_BYTES, sealed.size)

        val sharedSecret = ByteArray(SECRET_KEY_BYTES)
        val boxKey = ByteArray(SUBKEY_BYTES)
        val nonce = ByteArray(NONCE_BYTES)
        val polyKey = ByteArray(SUBKEY_BYTES)
        val zeroBlock = ByteArray(64)
        val keystreamBlock = ByteArray(64)
        val computedTag = ByteArray(MAC_BYTES)
        val plaintext = ByteArray(ciphertext.size)

        try {
            X25519.scalarMult(recipientSecretKey, 0, ephemeralPublicKey, 0, sharedSecret, 0)
            deriveSealNonce(ephemeralPublicKey, recipientPublicKey, nonce)
            hsalsa20ZeroNonce(sharedSecret, boxKey)

            val cipher = XSalsa20Engine()
            cipher.init(false, ParametersWithIV(KeyParameter(boxKey), nonce))
            cipher.processBytes(zeroBlock, 0, 64, keystreamBlock, 0)
            System.arraycopy(keystreamBlock, 0, polyKey, 0, SUBKEY_BYTES)

            val poly = Poly1305()
            poly.init(KeyParameter(polyKey))
            if (ciphertext.isNotEmpty()) {
                poly.update(ciphertext, 0, ciphertext.size)
            }
            poly.doFinal(computedTag, 0)

            var diff = 0
            for (i in 0 until MAC_BYTES) {
                diff = diff or (receivedTag[i].toInt() xor computedTag[i].toInt())
            }
            if (diff != 0) {
                throw SecurityException("Sealed box authentication tag mismatch")
            }

            if (ciphertext.isNotEmpty()) {
                cipher.processBytes(ciphertext, 0, ciphertext.size, plaintext, 0)
            }
            return plaintext
        } finally {
            Arrays.fill(sharedSecret, 0.toByte())
            Arrays.fill(boxKey, 0.toByte())
            Arrays.fill(nonce, 0.toByte())
            Arrays.fill(polyKey, 0.toByte())
            Arrays.fill(keystreamBlock, 0.toByte())
        }
    }

    private fun deriveSealNonce(epk: ByteArray, pk: ByteArray, outNonce24: ByteArray) {
        val digest = Blake2bDigest(NONCE_BYTES * 8)
        digest.update(epk, 0, epk.size)
        digest.update(pk, 0, pk.size)
        digest.doFinal(outNonce24, 0)
    }

    /**
     * Exact NaCl/libsodium HSalsa20 with a 16-byte all-zero nonce (no feed-forward addition).
     * Constants: "expand 32-byte k" in little-endian 32-bit words.
     */
    private fun hsalsa20ZeroNonce(key32: ByteArray, outKey32: ByteArray) {
        val x = IntArray(16)
        x[0] = 0x61707865
        x[5] = 0x3320646e
        x[10] = 0x79622d32
        x[15] = 0x6b206574

        x[1] = loadLe32(key32, 0)
        x[2] = loadLe32(key32, 4)
        x[3] = loadLe32(key32, 8)
        x[4] = loadLe32(key32, 12)
        x[11] = loadLe32(key32, 16)
        x[12] = loadLe32(key32, 20)
        x[13] = loadLe32(key32, 24)
        x[14] = loadLe32(key32, 28)
        // x[6], x[7], x[8], x[9] are zero for the 16-byte all-zero nonce

        repeat(10) {
            x[4] = x[4] xor rotl(x[0] + x[12], 7)
            x[8] = x[8] xor rotl(x[4] + x[0], 9)
            x[12] = x[12] xor rotl(x[8] + x[4], 13)
            x[0] = x[0] xor rotl(x[12] + x[8], 18)

            x[9] = x[9] xor rotl(x[5] + x[1], 7)
            x[13] = x[13] xor rotl(x[9] + x[5], 9)
            x[1] = x[1] xor rotl(x[13] + x[9], 13)
            x[5] = x[5] xor rotl(x[1] + x[13], 18)

            x[14] = x[14] xor rotl(x[10] + x[6], 7)
            x[2] = x[2] xor rotl(x[14] + x[10], 9)
            x[6] = x[6] xor rotl(x[2] + x[14], 13)
            x[10] = x[10] xor rotl(x[6] + x[2], 18)

            x[3] = x[3] xor rotl(x[15] + x[11], 7)
            x[7] = x[7] xor rotl(x[3] + x[15], 9)
            x[11] = x[11] xor rotl(x[7] + x[3], 13)
            x[15] = x[15] xor rotl(x[11] + x[7], 18)

            x[1] = x[1] xor rotl(x[0] + x[3], 7)
            x[2] = x[2] xor rotl(x[1] + x[0], 9)
            x[3] = x[3] xor rotl(x[2] + x[1], 13)
            x[0] = x[0] xor rotl(x[3] + x[2], 18)

            x[6] = x[6] xor rotl(x[5] + x[4], 7)
            x[7] = x[7] xor rotl(x[6] + x[5], 9)
            x[4] = x[4] xor rotl(x[7] + x[6], 13)
            x[5] = x[5] xor rotl(x[4] + x[7], 18)

            x[11] = x[11] xor rotl(x[10] + x[9], 7)
            x[8] = x[8] xor rotl(x[11] + x[10], 9)
            x[9] = x[9] xor rotl(x[8] + x[11], 13)
            x[10] = x[10] xor rotl(x[9] + x[8], 18)

            x[12] = x[12] xor rotl(x[15] + x[14], 7)
            x[13] = x[13] xor rotl(x[12] + x[15], 9)
            x[14] = x[14] xor rotl(x[13] + x[12], 13)
            x[15] = x[15] xor rotl(x[14] + x[13], 18)
        }

        storeLe32(outKey32, 0, x[0])
        storeLe32(outKey32, 4, x[5])
        storeLe32(outKey32, 8, x[10])
        storeLe32(outKey32, 12, x[15])
        storeLe32(outKey32, 16, x[6])
        storeLe32(outKey32, 20, x[7])
        storeLe32(outKey32, 24, x[8])
        storeLe32(outKey32, 28, x[9])
    }

    private fun rotl(v: Int, bits: Int): Int = (v shl bits) or (v ushr (32 - bits))

    private fun loadLe32(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun storeLe32(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
