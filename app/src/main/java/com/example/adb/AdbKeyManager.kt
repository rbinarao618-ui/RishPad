package com.example.adb

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Generates and persists the 2048-bit RSA ADB identity keypair & self-signed X.509 certificate
 * used for Android 11+ Wireless Debugging TLS pairing and ADB-over-TLS connections.
 */
class AdbKeyManager(private val context: Context) {

    private val keyDir: File
        get() = File(context.filesDir, "adb_keys").apply { mkdirs() }

    private val privFile: File get() = File(keyDir, "adbkey.pk8")
    private val pubFile: File get() = File(keyDir, "adbkey.x509pub")
    private val certFile: File get() = File(keyDir, "adbkey.crt")

    data class AdbIdentity(
        val keyPair: KeyPair,
        val certificate: X509Certificate
    )

    @Synchronized
    fun getOrCreateIdentity(): AdbIdentity {
        if (privFile.exists() && pubFile.exists() && certFile.exists()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                return AdbIdentity(KeyPair(pub, priv), cert)
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val certDer = buildSelfSignedX509Der(pair)
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        privFile.writeBytes(pair.private.encoded)
        pubFile.writeBytes(pair.public.encoded)
        certFile.writeBytes(certDer)
        return AdbIdentity(pair, cert)
    }

    /**
     * Encodes the RSA-2048 public key into Android's `RSAPublicKey` binary struct (524 bytes),
     * Base64-encoded with ` rishpad@android\0` suffix for ADB Wireless Pairing PeerInfo.
     */
    fun getAdbPublicKeyPayload(publicKey: RSAPublicKey): ByteArray {
        val androidStruct = encodeAndroidRsaPublicKey(publicKey)
        val b64 = Base64.encodeToString(androidStruct, Base64.NO_WRAP)
        return "$b64 rishpad@android\u0000".toByteArray(Charsets.UTF_8)
    }

    fun createTls13SslContext(): SSLContext {
        val identity = getOrCreateIdentity()
        val keyManager = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) =
                arrayOf("adbkey")

            override fun chooseClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ) = "adbkey"

            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = null

            override fun chooseServerAlias(
                keyType: String?,
                issuers: Array<out Principal>?,
                socket: Socket?
            ) = null

            override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate)

            override fun getPrivateKey(alias: String?): PrivateKey = identity.keyPair.private
        }

        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val ctx = runCatching {
            val provider = org.conscrypt.Conscrypt.newProviderBuilder()
                .provideTrustManager(true)
                .build()
            SSLContext.getInstance("TLSv1.3", provider)
        }.getOrElse {
            SSLContext.getInstance("TLSv1.3")
        }
        return ctx.apply {
            init(arrayOf<KeyManager>(keyManager), arrayOf<TrustManager>(trustAll), SecureRandom())
        }
    }

    companion object {
        private const val ANDROID_PUBKEY_MODULUS_WORDS = 64 // 2048 bits / 32

        fun encodeAndroidRsaPublicKey(pubKey: RSAPublicKey): ByteArray {
            val n = pubKey.modulus
            val r32 = BigInteger.ONE.shiftLeft(32)
            val n0inv = r32.subtract(n.mod(r32).modInverse(r32)).toLong()
            val r = BigInteger.ONE.shiftLeft(2048)
            val rr = r.multiply(r).mod(n)

            val buf = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(ANDROID_PUBKEY_MODULUS_WORDS)
            buf.putInt(n0inv.toInt())
            writeLittleEndianWords(buf, n, ANDROID_PUBKEY_MODULUS_WORDS)
            writeLittleEndianWords(buf, rr, ANDROID_PUBKEY_MODULUS_WORDS)
            buf.putInt(pubKey.publicExponent.toInt())
            return buf.array()
        }

        private fun writeLittleEndianWords(buf: ByteBuffer, value: BigInteger, words: Int) {
            var rem = value
            val mask32 = BigInteger.valueOf(0xFFFFFFFFL)
            for (i in 0 until words) {
                buf.putInt(rem.and(mask32).toInt())
                rem = rem.shiftRight(32)
            }
        }

        /**
         * Minimal ASN.1 DER X.509 v3 self-signed certificate signed with SHA256withRSA.
         */
        fun buildSelfSignedX509Der(pair: KeyPair): ByteArray {
            // OIDs: sha256WithRSAEncryption = 1.2.840.113549.1.1.11, CN = 2.5.4.3
            val sha256RsaAlgId = derSeq(
                derOid(byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)),
                byteArrayOf(0x05, 0x00) // NULL
            )
            val name = derSeq(
                derSet(
                    derSeq(
                        derOid(byteArrayOf(0x55, 0x04, 0x03)), // commonName
                        derUtf8String("RishPad")
                    )
                )
            )
            val now = System.currentTimeMillis()
            val validity = derSeq(
                derUtcTime(Date(now - 86_400_000L)),
                derUtcTime(Date(now + 10L * 365L * 86_400_000L))
            )
            val serial = ByteArray(8).also { SecureRandom().nextBytes(it); it[0] = (it[0].toInt() and 0x7F).toByte() }
            val versionTag = derContextTag(0, derInt(byteArrayOf(0x02))) // v3

            val tbs = derSeq(
                versionTag,
                derInt(serial),
                sha256RsaAlgId,
                name,
                validity,
                name,
                pair.public.encoded // already SubjectPublicKeyInfo DER
            )

            val sig = Signature.getInstance("SHA256withRSA").apply {
                initSign(pair.private)
                update(tbs)
            }.sign()

            return derSeq(
                tbs,
                sha256RsaAlgId,
                derBitString(sig)
            )
        }

        private fun derSeq(vararg items: ByteArray) = derWrap(0x30, concat(*items))
        private fun derSet(vararg items: ByteArray) = derWrap(0x31, concat(*items))
        private fun derContextTag(tag: Int, inner: ByteArray) = derWrap(0xA0 or tag, inner)
        private fun derOid(oidBytes: ByteArray) = derWrap(0x06, oidBytes)
        private fun derUtf8String(text: String) = derWrap(0x0C, text.toByteArray(Charsets.UTF_8))
        private fun derBitString(bytes: ByteArray) = derWrap(0x03, byteArrayOf(0x00) + bytes)

        private fun derInt(raw: ByteArray): ByteArray {
            val needLeadingZero = raw.isNotEmpty() && (raw[0].toInt() and 0x80) != 0
            val payload = if (needLeadingZero) byteArrayOf(0x00) + raw else raw
            return derWrap(0x02, payload)
        }

        private fun derUtcTime(date: Date): ByteArray {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derWrap(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }

        private fun derWrap(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag)
            val len = content.size
            when {
                len < 0x80 -> out.write(len)
                len <= 0xFF -> {
                    out.write(0x81)
                    out.write(len)
                }
                else -> {
                    out.write(0x82)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            out.write(content)
            return out.toByteArray()
        }

        private fun concat(vararg parts: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            parts.forEach { out.write(it) }
            return out.toByteArray()
        }
    }
}
