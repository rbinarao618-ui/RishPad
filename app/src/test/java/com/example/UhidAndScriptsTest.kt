package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.adb.AdbKeyManager
import com.example.adb.Spake25519
import com.example.adb.WirelessDebuggingManager
import com.example.shizuku.BuiltInScript
import com.example.shizuku.ShizukuAssetManager
import com.example.uhid.HidKeyCodes
import com.example.uhid.InputSizePreset
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidEventType
import com.example.uhid.UhidProtocol
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.interfaces.RSAPublicKey
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UhidAndScriptsTest {

    @Test
    fun `uhid mouse report encodes and decodes signed deltas`() {
        val report = UhidProtocol.buildMouseHidReport(
            buttonsMask = UhidProtocol.MOUSE_BTN_LEFT,
            dx = -42,
            dy = 85,
            wheel = -3,
            pan = 2
        )
        val frame = UhidProtocol.buildInput2Event(report)
        val decoded = UhidProtocol.decodeMouseInput2Event(frame)

        assertNotNull(decoded)
        assertEquals(UhidProtocol.MOUSE_BTN_LEFT, decoded!!.buttonsMask)
        assertEquals(-42, decoded.dx)
        assertEquals(85, decoded.dy)
        assertEquals(-3, decoded.wheel)
        assertEquals(2, decoded.pan)
    }

    @Test
    fun `uhid keyboard report encodes and decodes hid key usage`() {
        val report = UhidProtocol.buildKeyboardHidReport(
            modifierMask = HidKeyCodes.MOD_LEFT_CTRL or HidKeyCodes.MOD_LEFT_ALT,
            keyCodes = listOf(HidKeyCodes.KEY_T)
        )
        val frame = UhidProtocol.buildInput2Event(report)
        val decoded = UhidProtocol.decodeKeyboardInput2Event(frame)

        assertNotNull(decoded)
        assertEquals(HidKeyCodes.MOD_LEFT_CTRL or HidKeyCodes.MOD_LEFT_ALT, decoded!!.modifierMask)
        assertEquals(listOf(HidKeyCodes.KEY_T), decoded.keyCodes)
    }

    @Test
    fun `uhid create2 event carries authentic header and descriptor`() {
        val create2 = UhidProtocol.buildCreate2Event("TestVirtualMouse")
        val buf = ByteBuffer.wrap(create2).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(UhidEventType.UHID_CREATE2.code, buf.int)
        assertTrue(create2.size > 280)
    }

    @Test
    fun `trackpad delta updates virtual mouse guider through uhid`() {
        UhidBusEngine.centerCursor()
        UhidBusEngine.updateGuiderBounds(1000f, 1000f)
        val beforeX = UhidBusEngine.state.value.cursorNormX
        val beforeCount = UhidBusEngine.state.value.packetsSent

        UhidBusEngine.dispatchTrackpadDelta(40f, -20f)
        val after = UhidBusEngine.state.value

        assertTrue(after.cursorNormX > beforeX)
        assertTrue(after.packetsSent > beforeCount)
    }

    @Test
    fun `keyboard button toggles virtual keyboard deck state`() {
        val initial = UhidBusEngine.state.value.virtualKeyboardOpen
        UhidBusEngine.toggleVirtualKeyboard()
        assertEquals(!initial, UhidBusEngine.state.value.virtualKeyboardOpen)
        UhidBusEngine.setVirtualKeyboardOpen(false)
    }

    @Test
    fun `shizuku asset manager provisions rish and shizuku sh`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = ShizukuAssetManager(context)
        val status = manager.ensureProvisionedAndInspect()

        assertEquals(2, status.scripts.size)
        val rish = status.scripts.first { it.script == BuiltInScript.RISH }
        val shizukuSh = status.scripts.first { it.script == BuiltInScript.SHIZUKU_SH }

        assertTrue(rish.content.contains("RISH_APPLICATION_ID"))
        assertTrue(shizukuSh.content.contains("SHIZUKU_PKG"))
        assertTrue(shizukuSh.content.contains("UhidKernelDaemon"))
    }

    @Test
    fun `kernel struct padding and hid android keycode mapping work`() {
        val create2 = UhidProtocol.buildCreate2Event("RishPad Kernel Mouse")
        val padded = UhidProtocol.padToKernelStruct(create2)
        assertEquals(UhidProtocol.UHID_EVENT_STRUCT_SIZE, padded.size)

        val hex = UhidProtocol.toCompactHex(create2)
        val roundTrip = UhidProtocol.fromCompactHex(hex)
        assertEquals(create2.size, roundTrip.size)

        assertEquals(android.view.KeyEvent.KEYCODE_A, HidKeyCodes.toAndroidKeyCode(HidKeyCodes.KEY_A))
        assertEquals(android.view.KeyEvent.KEYCODE_ENTER, HidKeyCodes.toAndroidKeyCode(HidKeyCodes.KEY_ENTER))
        assertTrue(HidKeyCodes.toAndroidMetaState(HidKeyCodes.MOD_LEFT_CTRL) != 0)
    }

    @Test
    fun `spake25519 client and server derive matching aes-gcm key and decrypt peerinfo`() {
        assertTrue(Spake25519.isOnCurve(Spake25519.POINT_M))
        assertTrue(Spake25519.isOnCurve(Spake25519.POINT_N))

        val password = "123456adb-keying-material".toByteArray(Charsets.UTF_8)
        val client = Spake25519.Session(
            isClient = true,
            myName = "adb pair client".toByteArray(Charsets.US_ASCII),
            theirName = "adb pair server".toByteArray(Charsets.US_ASCII),
            password = password
        )
        val server = Spake25519.Session(
            isClient = false,
            myName = "adb pair server".toByteArray(Charsets.US_ASCII),
            theirName = "adb pair client".toByteArray(Charsets.US_ASCII),
            password = password
        )

        val clientKey = client.processMessage(server.generateMessage())
        val serverKey = server.processMessage(client.generateMessage())
        assertEquals(16, clientKey.size)
        assertArrayEquals(clientKey, serverKey)

        val plain = "rishpad@android".toByteArray(Charsets.UTF_8)
        val cipher = Spake25519.aesGcmEncrypt(clientKey, 0L, plain)
        val decrypted = Spake25519.aesGcmDecrypt(serverKey, 0L, cipher)
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun `adb key manager builds persistent rsa identity and 524-byte android pubkey`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyManager = AdbKeyManager(context)
        val identity = keyManager.getOrCreateIdentity()
        val pubKey = identity.keyPair.public as RSAPublicKey

        val struct = AdbKeyManager.encodeAndroidRsaPublicKey(pubKey)
        assertEquals(524, struct.size)
        assertEquals("CN=RishPad", identity.certificate.subjectX500Principal.name)

        val payload = keyManager.getAdbPublicKeyPayload(pubKey)
        assertTrue(String(payload, Charsets.UTF_8).contains("rishpad@android"))
    }

    @Test
    fun `hkdf sha256 matches rfc 5869 test case 1 and point negation inverts addition`() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = byteArrayOf(
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x08, 0x09, 0x0a, 0x0b, 0x0c
        )
        val info = byteArrayOf(
            0xf0.toByte(), 0xf1.toByte(), 0xf2.toByte(), 0xf3.toByte(), 0xf4.toByte(),
            0xf5.toByte(), 0xf6.toByte(), 0xf7.toByte(), 0xf8.toByte(), 0xf9.toByte()
        )
        val okm = Spake25519.hkdfSha256(ikm, salt, info, 42)
        val expectedHex =
            "3cb25f25faacd57a90434f64d0362f2a" +
                "2d2d0a90cf1a5a4c5db02d56ecc4c5bf" +
                "34007208d5b887185865"
        assertEquals(expectedHex, okm.joinToString("") { "%02x".format(it) })

        val negM = Spake25519.negatePoint(Spake25519.POINT_M)
        assertTrue(Spake25519.add(Spake25519.POINT_M, negM).isIdentity)
    }

    @Test
    fun `wireless debugging support reflects wifi feature on android 11 plus`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Shadows.shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_WIFI, true)
        assertTrue(WirelessDebuggingManager.isSupported(context))
        assertNotNull(AdbKeyManager(context).createTls13SslContext())
    }

    @Test
    fun `adb start command and shizuku sh use quote-free daemon launch`() = runTest {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.MainViewModel(app)
        val adbCmd = vm.getAdbStartCommand()
        assertTrue(!adbCmd.contains("\""))
        assertTrue(!adbCmd.contains("&"))
        assertTrue(adbCmd.contains("-Djava.class.path="))
        assertTrue(adbCmd.contains("--nice-name=rishpad_uhid"))
        assertTrue(adbCmd.contains("--daemon"))

        val manager = ShizukuAssetManager(app)
        val status = manager.ensureProvisionedAndInspect()
        val shizukuSh = status.scripts.first { it.script == BuiltInScript.SHIZUKU_SH }.content
        assertTrue(shizukuSh.contains("--daemon"))
    }

    @Test
    fun `hid keycodes display char and typed buffer handle gboard symbols and shift`() {
        assertEquals('a', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_A, 0))
        assertEquals('A', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_A, HidKeyCodes.MOD_LEFT_SHIFT))
        assertEquals('1', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_1, 0))
        assertEquals('!', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_1, HidKeyCodes.MOD_LEFT_SHIFT))
        assertEquals('@', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_2, HidKeyCodes.MOD_LEFT_SHIFT))
        assertEquals('?', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_SLASH, HidKeyCodes.MOD_LEFT_SHIFT))
        assertEquals(',', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_COMMA, 0))
        assertEquals('.', HidKeyCodes.displayCharFor(HidKeyCodes.KEY_DOT, 0))

        UhidBusEngine.clearTypedBuffer()
        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_H, extraModifierMask = HidKeyCodes.MOD_LEFT_SHIFT)
        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_I)
        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_COMMA)
        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_1, extraModifierMask = HidKeyCodes.MOD_LEFT_SHIFT)
        assertEquals("Hi,!", UhidBusEngine.state.value.typedBuffer)
        UhidBusEngine.clearTypedBuffer()
    }

    @Test
    fun `gaming long-press key holds stay active until released and support multi-key 6kro`() {
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_D, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_SPACE, true)

        val held = UhidBusEngine.state.value.activeHeldKeys
        assertTrue(HidKeyCodes.KEY_W in held)
        assertTrue(HidKeyCodes.KEY_D in held)
        assertTrue(HidKeyCodes.KEY_SPACE in held)

        Thread.sleep(20)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_D, false)
        val afterPartialRelease = UhidBusEngine.state.value
        assertTrue(HidKeyCodes.KEY_W in afterPartialRelease.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_SPACE in afterPartialRelease.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_D !in afterPartialRelease.activeHeldKeys)
        assertTrue(afterPartialRelease.lastHoldDurationMs >= 1L)

        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, false)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_SPACE, false)
        assertTrue(UhidBusEngine.state.value.activeHeldKeys.isEmpty())
    }

    @Test
    fun `two-click swipe cancels pending tap auto-release so lmb stays held`() = runTest {
        UhidBusEngine.setTwoClickSwipeEnabled(true)
        assertTrue(UhidBusEngine.state.value.twoClickSwipeEnabled)

        UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_LEFT)
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
        Thread.sleep(90)
        assertTrue((UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)

        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
        assertEquals(0, UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT)
    }

    @Test
    fun `native android api sync and size presets configure high dpi and normal scaling`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        UhidBusEngine.setSyncNativeApiConfig(true)
        UhidBusEngine.syncFromAndroidContext(context, applySensitivityIfSynced = true)

        val state = UhidBusEngine.state.value
        assertTrue(state.nativeConfig.densityDpi > 0)
        assertTrue(state.nativeConfig.touchSlopPx >= 8f)
        assertTrue(state.nativeConfig.longPressTimeoutMs >= 250L)
        assertTrue(state.nativeConfig.doubleTapTimeoutMs >= 180L)

        assertTrue(InputSizePreset.HIGH_DPI.keyHeightDp > InputSizePreset.NORMAL_NATIVE.keyHeightDp)
        assertTrue(InputSizePreset.NORMAL_NATIVE.keyHeightDp > InputSizePreset.COMPACT.keyHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.floatingTrackpadHeightDp > InputSizePreset.NORMAL_NATIVE.floatingTrackpadHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.uiScale > InputSizePreset.NORMAL_NATIVE.uiScale)
    }
}
