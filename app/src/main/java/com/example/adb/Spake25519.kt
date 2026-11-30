package com.example.adb

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin BoringSSL-compatible SPAKE2 over Ed25519 + AES-128-GCM for
 * Android 11+ Wireless Debugging pairing (`_adb-tls-pairing._tcp.`).
 */
object Spake25519 {

    private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val L = BigInteger.valueOf(2).pow(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D = BigInteger("-121665").multiply(BigInteger("121666").modInverse(P)).mod(P)
    private val SQRT_M1 = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)

    private val BX = BigInteger("15112221349535400772501151409588531511454012693041857206046113283949847762202")
    private val BY = BigInteger("46316835694926478169428394003475163141307993866256225615783033603165251855960")

    data class Point(val x: BigInteger, val y: BigInteger) {
        val isIdentity: Boolean get() = x == BigInteger.ZERO && y == BigInteger.ONE
    }

    val BASE = Point(BX, BY)
    val IDENTITY = Point(BigInteger.ZERO, BigInteger.ONE)

    // BoringSSL kSpake2M and kSpake2N (Ed25519 compressed points)
    private val M_BYTES = hexBytes("d048032c6ea0b6d697ddc2e86bda85a33adac920f1bf18e1b0c6d166a5cecdaf")
    private val N_BYTES = hexBytes("d3bfb518f44f3430f29d0c92af503865a1ed3281dc69b35dd868ba85f886c4ab")

    val POINT_M: Point by lazy { decodePoint(M_BYTES) }
    val POINT_N: Point by lazy { decodePoint(N_BYTES) }

    class Session(
        private val isClient: Boolean,
        private val myName: ByteArray,
        private val theirName: ByteArray,
        password: ByteArray
    ) {
        private val passwordScalar: BigInteger
        private val passwordScalarBytes: ByteArray
        private val secretScalar: BigInteger
        private val myPoint: Point
        private val myPointBytes: ByteArray

        init {
            // BoringSSL SPAKE2 derives password scalar as SHA-512(password) mod L
            val pwHash = MessageDigest.getInstance("SHA-512").digest(password)
            passwordScalar = fromLittleEndian(pwHash).mod(L)
            passwordScalarBytes = toLittleEndian32(passwordScalar)

            val rand = ByteArray(64).also { SecureRandom().nextBytes(it) }
            secretScalar = fromLittleEndian(rand).mod(L)

            val blind = if (isClient) POINT_M else POINT_N
            myPoint = add(scalarMult(BASE, secretScalar), scalarMult(blind, passwordScalar))
            myPointBytes = encodePoint(myPoint)
        }

        fun generateMessage(): ByteArray = myPointBytes

        /**
         * Completes SPAKE2 key agreement and returns the 16-byte AES-128-GCM session key.
         */
        fun processMessage(theirMessage: ByteArray): ByteArray {
            require(theirMessage.size == 32) { "Expected 32-byte SPAKE2 Ed25519 message" }
            val theirPoint = decodePoint(theirMessage)
            val unblind = if (isClient) POINT_N else POINT_M
            val negPw = L.subtract(passwordScalar).mod(L)
            val diff = add(theirPoint, scalarMult(unblind, negPw))
            val kPoint = scalarMult(diff, secretScalar)
            val kBytes = encodePoint(kPoint)

            val (aliceName, bobName, aliceMsg, bobMsg) = if (isClient) {
                Quad(myName, theirName, myPointBytes, theirMessage)
            } else {
                Quad(theirName, myName, theirMessage, myPointBytes)
            }

            // BoringSSL SPAKE2 transcript hash using SHA-512
            val transcript = MessageDigest.getInstance("SHA-512").apply {
                updateLenPrefixed(this, aliceName)
                updateLenPrefixed(this, bobName)
                updateLenPrefixed(this, aliceMsg)
                updateLenPrefixed(this, bobMsg)
                updateLenPrefixed(this, kBytes)
                updateLenPrefixed(this, passwordScalarBytes)
            }.digest()

            // First 16 bytes -> AES-128-GCM key (matching AOSP adb/pairing_auth/aes_128_gcm.cpp)
            return transcript.copyOfRange(0, 16)
        }

        private fun updateLenPrefixed(md: MessageDigest, data: ByteArray) {
            val lenBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(data.size.toLong())
            md.update(lenBuf.array())
            md.update(data)
        }

        private data class Quad(
            val aName: ByteArray,
            val bName: ByteArray,
            val aMsg: ByteArray,
            val bMsg: ByteArray
        )
    }

    fun aesGcmEncrypt(key16: ByteArray, seqNum: Long, plaintext: ByteArray): ByteArray {
        val iv = sequenceNonce(seqNum)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key16, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(plaintext)
    }

    fun aesGcmDecrypt(key16: ByteArray, seqNum: Long, ciphertextWithTag: ByteArray): ByteArray {
        val iv = sequenceNonce(seqNum)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key16, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertextWithTag)
    }

    private fun sequenceNonce(seq: Long): ByteArray {
        return ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(seq).array()
    }

    fun add(a: Point, b: Point): Point {
        val x1x2 = a.x.multiply(b.x).mod(P)
        val y1y2 = a.y.multiply(b.y).mod(P)
        val x1y2 = a.x.multiply(b.y).mod(P)
        val y1x2 = a.y.multiply(b.x).mod(P)
        val dxxyy = D.multiply(x1x2).mod(P).multiply(y1y2).mod(P)

        val xNum = x1y2.add(y1x2).mod(P)
        val xDen = BigInteger.ONE.add(dxxyy).mod(P)
        val yNum = y1y2.add(x1x2).mod(P) // -(-x1x2) because a = -1
        val yDen = BigInteger.ONE.subtract(dxxyy).mod(P)

        return Point(
            x = xNum.multiply(xDen.modInverse(P)).mod(P),
            y = yNum.multiply(yDen.modInverse(P)).mod(P)
        )
    }

    fun scalarMult(point: Point, scalar: BigInteger): Point {
        var result = IDENTITY
        var temp = point
        var k = scalar.mod(L)
        while (k > BigInteger.ZERO) {
            if (k.testBit(0)) {
                result = add(result, temp)
            }
            temp = add(temp, temp)
            k = k.shiftRight(1)
        }
        return result
    }

    fun encodePoint(pt: Point): ByteArray {
        val out = toLittleEndian32(pt.y.mod(P))
        if (pt.x.testBit(0)) {
            out[31] = (out[31].toInt() or 0x80).toByte()
        }
        return out
    }

    fun decodePoint(bytes: ByteArray): Point {
        require(bytes.size == 32) { "Ed25519 point must be 32 bytes" }
        val copy = bytes.copyOf()
        val xSign = (copy[31].toInt() ushr 7) and 1
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        val y = fromLittleEndian(copy).mod(P)

        // x^2 = (y^2 - 1) / (d*y^2 + 1) mod P
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        var x = u.multiply(v.modInverse(P)).modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P)
        if (x.multiply(x).multiply(v).mod(P) != u) {
            x = x.multiply(SQRT_M1).mod(P)
        }
        require(x.multiply(x).multiply(v).mod(P) == u) { "Point not on Ed25519 curve" }
        if (x.testBit(0) != (xSign == 1)) {
            x = P.subtract(x).mod(P)
        }
        return Point(x, y)
    }

    fun isOnCurve(pt: Point): Boolean {
        val x2 = pt.x.multiply(pt.x).mod(P)
        val y2 = pt.y.multiply(pt.y).mod(P)
        val lhs = y2.subtract(x2).mod(P)
        val rhs = BigInteger.ONE.add(D.multiply(x2).mod(P).multiply(y2)).mod(P)
        return lhs == rhs
    }

    private fun fromLittleEndian(le: ByteArray): BigInteger {
        val be = le.reversedArray()
        return BigInteger(1, be)
    }

    private fun toLittleEndian32(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        for (i in 0 until minOf(32, be.size)) {
            out[i] = be[be.size - 1 - i]
        }
        return out
    }

    private fun hexBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }
}
