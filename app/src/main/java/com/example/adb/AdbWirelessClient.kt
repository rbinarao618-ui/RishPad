package com.example.adb

import android.annotation.SuppressLint
import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

sealed class AdbOpResult {
    data class Success(val message: String) : AdbOpResult()
    data class Failure(val error: String) : AdbOpResult()
}

/**
 * Pure-Kotlin Android 11+ Wireless Debugging ADB-over-TLS Pairing (`_adb-tls-pairing._tcp.`)
 * and ADB-over-TLS Shell (`_adb-tls-connect._tcp.`) client.
 */
class AdbWirelessClient(private val context: Context) {

    private val keyManager = AdbKeyManager(context)

    fun pair(host: String, port: Int, pairingCode: String): AdbOpResult {
        val code = pairingCode.trim()
        if (code.length != 6 || code.any { !it.isDigit() }) {
            return AdbOpResult.Failure("Pairing code must be 6 digits")
        }

        return try {
            val identity = keyManager.getOrCreateIdentity()
            val rsaPub = identity.keyPair.public as RSAPublicKey
            val sslCtx = keyManager.createTls13SslContext()

            val rawSock = Socket()
            rawSock.connect(InetSocketAddress(host, port), 5000)
            rawSock.soTimeout = 10000

            val sslSocket = sslCtx.socketFactory.createSocket(rawSock, host, port, true) as SSLSocket
            sslSocket.enabledProtocols = arrayOf("TLSv1.3")
            sslSocket.useClientMode = true
            sslSocket.startHandshake()

            val ekm = exportAdbKeyingMaterial(sslSocket)
                ?: return AdbOpResult.Failure(
                    "TLS keying material export unavailable on this ROM; use 'adb pair' or On-Device Input"
                )

            val password = code.toByteArray(Charsets.UTF_8) + ekm
            val spake = Spake25519.Session(
                isClient = true,
                myName = "adb pair client".toByteArray(Charsets.US_ASCII),
                theirName = "adb pair server".toByteArray(Charsets.US_ASCII),
                password = password
            )

            val out = DataOutputStream(sslSocket.outputStream)
            val inp = DataInputStream(sslSocket.inputStream)

            // 1. Exchange SPAKE2_MSG (header: version=1, type=0, payload=len)
            val myMsg = spake.generateMessage()
            writePairingPacket(out, PACKET_TYPE_SPAKE2_MSG, myMsg)

            val serverSpake = readPairingPacket(inp)
            if (serverSpake.first != PACKET_TYPE_SPAKE2_MSG) {
                return AdbOpResult.Failure("Unexpected pairing packet type ${serverSpake.first}")
            }

            val aesKey = spake.processMessage(serverSpake.second)

            // 2. Exchange AES-128-GCM encrypted PeerInfo (8192 bytes)
            val adbPubPayload = keyManager.getAdbPublicKeyPayload(rsaPub)
            val peerInfo = ByteArray(PEER_INFO_SIZE)
            peerInfo[0] = PEER_INFO_TYPE_ADB_RSA_PUB_KEY
            System.arraycopy(adbPubPayload, 0, peerInfo, 1, minOf(adbPubPayload.size, PEER_INFO_SIZE - 1))

            val encryptedPeerInfo = Spake25519.aesGcmEncrypt(aesKey, 0L, peerInfo)
            writePairingPacket(out, PACKET_TYPE_PEER_INFO, encryptedPeerInfo)

            val serverPeerResp = readPairingPacket(inp)
            if (serverPeerResp.first != PACKET_TYPE_PEER_INFO) {
                return AdbOpResult.Failure("Server rejected pairing PeerInfo")
            }
            Spake25519.aesGcmDecrypt(aesKey, 0L, serverPeerResp.second)

            runCatching { sslSocket.close() }
            AdbOpResult.Success("Paired with $host:$port")
        } catch (t: Throwable) {
            AdbOpResult.Failure("Pairing failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun connectAndStartUhidDaemon(host: String, port: Int, apkPath: String): AdbOpResult {
        return try {
            val sslCtx = keyManager.createTls13SslContext()
            val rawSock = Socket()
            rawSock.connect(InetSocketAddress(host, port), 5000)
            rawSock.soTimeout = 8000

            val rawOut = DataOutputStream(rawSock.outputStream)
            val rawIn = DataInputStream(rawSock.inputStream)

            // Send initial ADB CNXN
            val banner = "host::features=shell_v2,cmd,stat_v2,ls_v2\u0000".toByteArray(Charsets.UTF_8)
            writeAdbMessage(rawOut, CMD_CNXN, A_VERSION, MAX_PAYLOAD, banner)

            val first = readAdbMessage(rawIn)
            var activeOut = rawOut
            var activeIn = rawIn
            var closeSocket: Socket = rawSock

            if (first.command == CMD_STLS) {
                writeAdbMessage(rawOut, CMD_STLS, A_STLS_VERSION, 0, ByteArray(0))
                val tlsSock = sslCtx.socketFactory.createSocket(rawSock, host, port, true) as SSLSocket
                tlsSock.enabledProtocols = arrayOf("TLSv1.3")
                tlsSock.useClientMode = true
                tlsSock.startHandshake()
                closeSocket = tlsSock
                activeOut = DataOutputStream(tlsSock.outputStream)
                activeIn = DataInputStream(tlsSock.inputStream)

                val postTlsMsg = readAdbMessage(activeIn)
                if (postTlsMsg.command != CMD_CNXN) {
                    return AdbOpResult.Failure("Expected CNXN after TLS, got 0x%08X".format(postTlsMsg.command))
                }
            } else if (first.command != CMD_CNXN) {
                return AdbOpResult.Failure("Device requires pairing first (cmd=0x%08X)".format(first.command))
            }

            val localId = 1
            val shellCmd = "shell:CLASSPATH=$apkPath /system/bin/app_process /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon >/dev/null 2>&1 &\u0000"
            writeAdbMessage(activeOut, CMD_OPEN, localId, 0, shellCmd.toByteArray(Charsets.UTF_8))

            // Wait for OKAY or WRTE from adbd
            val resp = readAdbMessage(activeIn)
            if (resp.command != CMD_OKAY && resp.command != CMD_WRTE) {
                return AdbOpResult.Failure("Daemon launch rejected (cmd=0x%08X)".format(resp.command))
            }

            runCatching { closeSocket.close() }
            AdbOpResult.Success("Launched UhidKernelDaemon via Wireless Debugging ($host:$port)")
        } catch (t: Throwable) {
            AdbOpResult.Failure("Wireless ADB connect failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun exportAdbKeyingMaterial(sslSocket: SSLSocket): ByteArray? {
        // Attempt Conscrypt.exportKeyingMaterial(SSLSocket, "adb-label", null, 64)
        val fromConscrypt = runCatching {
            val cls = Class.forName("com.android.org.conscrypt.Conscrypt")
            val m = cls.getDeclaredMethod(
                "exportKeyingMaterial",
                SSLSocket::class.java,
                String::class.java,
                ByteArray::class.java,
                Int::class.javaPrimitiveType
            )
            m.isAccessible = true
            m.invoke(null, sslSocket, "adb-label", null, 64) as? ByteArray
        }.getOrNull()
        if (fromConscrypt != null && fromConscrypt.size == 64) return fromConscrypt

        return runCatching {
            val m = sslSocket.javaClass.getMethod(
                "exportKeyingMaterial",
                String::class.java,
                ByteArray::class.java,
                Int::class.javaPrimitiveType
            )
            m.invoke(sslSocket, "adb-label", null, 64) as? ByteArray
        }.getOrNull()
    }

    private fun writePairingPacket(out: DataOutputStream, type: Byte, payload: ByteArray) {
        val header = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
        header.put(1.toByte()) // kPairingPacketVersion = 1
        header.put(type)
        header.putInt(payload.size)
        out.write(header.array())
        out.write(payload)
        out.flush()
    }

    private fun readPairingPacket(inp: DataInputStream): Pair<Byte, ByteArray> {
        val hdr = ByteArray(6)
        inp.readFully(hdr)
        val buf = ByteBuffer.wrap(hdr).order(ByteOrder.BIG_ENDIAN)
        val version = buf.get()
        if (version != 1.toByte()) throw IllegalStateException("Unsupported pairing version $version")
        val type = buf.get()
        val size = buf.int
        if (size < 0 || size > 32768) throw IllegalStateException("Invalid pairing payload size $size")
        val payload = ByteArray(size)
        inp.readFully(payload)
        return type to payload
    }

    private data class AdbMessage(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    private fun writeAdbMessage(
        out: DataOutputStream,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray
    ) {
        var sum = 0
        for (b in payload) sum += (b.toInt() and 0xFF)
        val hdr = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putInt(command)
        hdr.putInt(arg0)
        hdr.putInt(arg1)
        hdr.putInt(payload.size)
        hdr.putInt(sum)
        hdr.putInt(command xor -1)
        out.write(hdr.array())
        if (payload.isNotEmpty()) out.write(payload)
        out.flush()
    }

    private fun readAdbMessage(inp: DataInputStream): AdbMessage {
        val hdr = ByteArray(24)
        try {
            inp.readFully(hdr)
        } catch (e: EOFException) {
            throw IllegalStateException("ADB connection closed by device", e)
        }
        val buf = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = buf.int
        val arg0 = buf.int
        val arg1 = buf.int
        val len = buf.int
        buf.int // checksum
        buf.int // magic
        val payload = if (len > 0) ByteArray(len).also { inp.readFully(it) } else ByteArray(0)
        return AdbMessage(cmd, arg0, arg1, payload)
    }

    companion object {
        private const val PACKET_TYPE_SPAKE2_MSG: Byte = 0
        private const val PACKET_TYPE_PEER_INFO: Byte = 1
        private const val PEER_INFO_SIZE = 8192
        private const val PEER_INFO_TYPE_ADB_RSA_PUB_KEY: Byte = 0

        private const val CMD_CNXN = 0x4E584E43 // "CNXN"
        private const val CMD_STLS = 0x534C5453 // "STLS"
        private const val CMD_OPEN = 0x4E45504F // "OPEN"
        private const val CMD_OKAY = 0x59414B4F // "OKAY"
        private const val CMD_WRTE = 0x45545257 // "WRTE"

        private const val A_VERSION = 0x01000001
        private const val A_STLS_VERSION = 0x01000000
        private const val MAX_PAYLOAD = 1024 * 1024
    }
}
