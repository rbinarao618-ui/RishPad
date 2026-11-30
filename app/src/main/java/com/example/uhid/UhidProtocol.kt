package com.example.uhid

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class UhidBusType(val id: Int, val label: String) {
    BUS_VIRTUAL(0x06, "BUS_VIRTUAL (0x06)"),
    BUS_USB(0x03, "BUS_USB (0x03)"),
    BUS_BLUETOOTH(0x05, "BUS_BLUETOOTH (0x05)")
}

enum class UhidEventType(val code: Int, val symbol: String) {
    UHID_DESTROY(1, "UHID_DESTROY"),
    UHID_START(2, "UHID_START"),
    UHID_STOP(3, "UHID_STOP"),
    UHID_OPEN(4, "UHID_OPEN"),
    UHID_CLOSE(5, "UHID_CLOSE"),
    UHID_OUTPUT(6, "UHID_OUTPUT"),
    UHID_CREATE2(11, "UHID_CREATE2"),
    UHID_INPUT2(12, "UHID_INPUT2")
}

data class DecodedMouseReport(
    val reportId: Int,
    val buttonsMask: Int,
    val dx: Int,
    val dy: Int,
    val wheel: Int,
    val pan: Int
)

data class DecodedKeyboardReport(
    val reportId: Int,
    val modifierMask: Int,
    val keyCodes: List<Int>
)

/**
 * Authentic Linux <linux/uhid.h> binary protocol encoder & HID descriptor specification.
 * Constructs real little-endian struct uhid_event frames and HID input reports for
 * simulated UHID transmission and decoding.
 */
object UhidProtocol {
    const val REPORT_ID_MOUSE: Byte = 0x01
    const val REPORT_ID_KEYBOARD: Byte = 0x02

    const val MOUSE_BTN_LEFT = 0x01
    const val MOUSE_BTN_RIGHT = 0x02
    const val MOUSE_BTN_MIDDLE = 0x04

    const val DEFAULT_VENDOR_ID = 0x18D1
    const val DEFAULT_PRODUCT_ID = 0x4EE7

    // Combined HID Report Descriptor:
    // Report ID 1: 5-button Relative Mouse + Vertical Wheel + Horizontal AC Pan
    // Report ID 2: Standard 8-byte HID Keyboard (Modifiers + Reserved + 6-key rollover)
    val HID_REPORT_DESCRIPTOR: ByteArray = intArrayOf(
        // Mouse Collection (Report ID 1)
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x02,       // Usage (Mouse)
        0xA1, 0x01,       // Collection (Application)
        0x85, 0x01,       //   Report ID (1)
        0x09, 0x01,       //   Usage (Pointer)
        0xA1, 0x00,       //   Collection (Physical)
        0x05, 0x09,       //     Usage Page (Button)
        0x19, 0x01,       //     Usage Minimum (Button 1)
        0x29, 0x05,       //     Usage Maximum (Button 5)
        0x15, 0x00,       //     Logical Minimum (0)
        0x25, 0x01,       //     Logical Maximum (1)
        0x95, 0x05,       //     Report Count (5)
        0x75, 0x01,       //     Report Size (1)
        0x81, 0x02,       //     Input (Data, Variable, Absolute)
        0x95, 0x01,       //     Report Count (1)
        0x75, 0x03,       //     Report Size (3)
        0x81, 0x01,       //     Input (Constant) - padding
        0x05, 0x01,       //     Usage Page (Generic Desktop)
        0x09, 0x30,       //     Usage (X)
        0x09, 0x31,       //     Usage (Y)
        0x09, 0x38,       //     Usage (Wheel)
        0x15, 0x81,       //     Logical Minimum (-127)
        0x25, 0x7F,       //     Logical Maximum (127)
        0x75, 0x08,       //     Report Size (8)
        0x95, 0x03,       //     Report Count (3)
        0x81, 0x06,       //     Input (Data, Variable, Relative)
        0x05, 0x0C,       //     Usage Page (Consumer)
        0x0A, 0x38, 0x02, //     Usage (AC Pan)
        0x15, 0x81,       //     Logical Minimum (-127)
        0x25, 0x7F,       //     Logical Maximum (127)
        0x75, 0x08,       //     Report Size (8)
        0x95, 0x01,       //     Report Count (1)
        0x81, 0x06,       //     Input (Data, Variable, Relative)
        0xC0,             //   End Collection (Physical)
        0xC0,             // End Collection (Application)

        // Keyboard Collection (Report ID 2)
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1, 0x01,       // Collection (Application)
        0x85, 0x02,       //   Report ID (2)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0xE0,       //   Usage Minimum (Left Control)
        0x29, 0xE7,       //   Usage Maximum (Right GUI)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data, Variable, Absolute)
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x08,       //   Report Size (8)
        0x81, 0x01,       //   Input (Constant) - reserved byte
        0x95, 0x06,       //   Report Count (6)
        0x75, 0x08,       //   Report Size (8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x65,       //   Logical Maximum (101)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0x00,       //   Usage Minimum (0)
        0x29, 0x65,       //   Usage Maximum (101)
        0x81, 0x00,       //   Input (Data, Array)
        0xC0              // End Collection
    ).map { it.toByte() }.toByteArray()

    /**
     * Builds struct uhid_create2_req inside struct uhid_event:
     * __u32 type (4B) + name[128] + phys[64] + uniq[64] + rd_size(2B) + bus(2B)
     * + vendor(4B) + product(4B) + version(4B) + country(4B) + rd_data[rd_size]
     */
    fun buildCreate2Event(
        name: String,
        phys: String = "rishpad/uhid0",
        uniq: String = "rp-virt-001",
        bus: UhidBusType = UhidBusType.BUS_VIRTUAL,
        vendorId: Int = DEFAULT_VENDOR_ID,
        productId: Int = DEFAULT_PRODUCT_ID,
        descriptor: ByteArray = HID_REPORT_DESCRIPTOR
    ): ByteArray {
        val headerSize = 4 + 128 + 64 + 64 + 2 + 2 + 4 + 4 + 4 + 4
        val buffer = ByteBuffer.allocate(headerSize + descriptor.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(UhidEventType.UHID_CREATE2.code)
        putFixedString(buffer, name, 128)
        putFixedString(buffer, phys, 64)
        putFixedString(buffer, uniq, 64)
        buffer.putShort(descriptor.size.toShort())
        buffer.putShort(bus.id.toShort())
        buffer.putInt(vendorId)
        buffer.putInt(productId)
        buffer.putInt(0x0100) // version 1.0
        buffer.putInt(0)      // country 0
        buffer.put(descriptor)
        return buffer.array()
    }

    fun buildSimpleLifecycleEvent(type: UhidEventType): ByteArray {
        val buffer = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(type.code)
        return buffer.array()
    }

    /**
     * Builds a 6-byte Mouse HID Input Report (Report ID 0x01 + 5 payload bytes):
     * [0] Report ID = 0x01
     * [1] Buttons mask (bit0=LMB, bit1=RMB, bit2=MMB)
     * [2] Relative dX (-127..127)
     * [3] Relative dY (-127..127)
     * [4] Vertical Wheel (-127..127)
     * [5] Horizontal Pan (-127..127)
     */
    fun buildMouseHidReport(
        buttonsMask: Int,
        dx: Int,
        dy: Int,
        wheel: Int = 0,
        pan: Int = 0
    ): ByteArray {
        return byteArrayOf(
            REPORT_ID_MOUSE,
            (buttonsMask and 0x1F).toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte(),
            pan.coerceIn(-127, 127).toByte()
        )
    }

    /**
     * Builds a 9-byte Keyboard HID Input Report (Report ID 0x02 + 8 payload bytes):
     * [0] Report ID = 0x02
     * [1] Modifier bitmask
     * [2] Reserved (0x00)
     * [3..8] Up to 6 active HID Usage 0x07 keycodes
     */
    fun buildKeyboardHidReport(
        modifierMask: Int,
        keyCodes: List<Int> = emptyList()
    ): ByteArray {
        val report = ByteArray(9)
        report[0] = REPORT_ID_KEYBOARD
        report[1] = (modifierMask and 0xFF).toByte()
        report[2] = 0x00
        for (i in 0 until 6) {
            report[3 + i] = (keyCodes.getOrNull(i) ?: 0).toByte()
        }
        return report
    }

    /**
     * Wraps a HID report inside struct uhid_event { __u32 type = UHID_INPUT2; __u16 size; __u8 data[]; }
     */
    fun buildInput2Event(hidReport: ByteArray): ByteArray {
        val buffer = ByteBuffer.allocate(4 + 2 + hidReport.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(UhidEventType.UHID_INPUT2.code)
        buffer.putShort(hidReport.size.toShort())
        buffer.put(hidReport)
        return buffer.array()
    }

    fun decodeMouseInput2Event(uhidEventBytes: ByteArray): DecodedMouseReport? {
        if (uhidEventBytes.size < 12) return null
        val buf = ByteBuffer.wrap(uhidEventBytes).order(ByteOrder.LITTLE_ENDIAN)
        val type = buf.int
        val size = buf.short.toInt() and 0xFFFF
        if (type != UhidEventType.UHID_INPUT2.code || size < 6 || uhidEventBytes.size < 6 + size) {
            return null
        }
        val reportId = buf.get().toInt() and 0xFF
        if (reportId != REPORT_ID_MOUSE.toInt()) return null
        val buttons = buf.get().toInt() and 0xFF
        val dx = buf.get().toInt() // signed byte -127..127
        val dy = buf.get().toInt()
        val wheel = buf.get().toInt()
        val pan = buf.get().toInt()
        return DecodedMouseReport(reportId, buttons, dx, dy, wheel, pan)
    }

    fun decodeKeyboardInput2Event(uhidEventBytes: ByteArray): DecodedKeyboardReport? {
        if (uhidEventBytes.size < 15) return null
        val buf = ByteBuffer.wrap(uhidEventBytes).order(ByteOrder.LITTLE_ENDIAN)
        val type = buf.int
        val size = buf.short.toInt() and 0xFFFF
        if (type != UhidEventType.UHID_INPUT2.code || size < 9 || uhidEventBytes.size < 6 + size) {
            return null
        }
        val reportId = buf.get().toInt() and 0xFF
        if (reportId != REPORT_ID_KEYBOARD.toInt()) return null
        val mod = buf.get().toInt() and 0xFF
        buf.get() // reserved
        val keys = (0 until 6).map { buf.get().toInt() and 0xFF }.filter { it != 0 }
        return DecodedKeyboardReport(reportId, mod, keys)
    }

    /**
     * Size of `struct uhid_event` in <linux/uhid.h>:
     * __u32 type (4B) + union u (max member uhid_create2_req = 4372B) = 4376 bytes.
     */
    const val UHID_EVENT_STRUCT_SIZE = 4376

    fun padToKernelStruct(compactEvent: ByteArray): ByteArray {
        val out = ByteArray(UHID_EVENT_STRUCT_SIZE)
        val len = minOf(compactEvent.size, UHID_EVENT_STRUCT_SIZE)
        System.arraycopy(compactEvent, 0, out, 0, len)
        return out
    }

    fun toHex(bytes: ByteArray, limit: Int = bytes.size): String {
        val count = minOf(bytes.size, limit)
        return (0 until count).joinToString(" ") { "%02X".format(bytes[it]) } +
            if (bytes.size > limit) " ..." else ""
    }

    fun toCompactHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun fromCompactHex(hex: String): ByteArray {
        val clean = hex.trim()
        val len = clean.length / 2
        val out = ByteArray(len)
        for (i in 0 until len) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun putFixedString(buffer: ByteBuffer, value: String, length: Int) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val slice = ByteArray(length)
        val copyLen = minOf(bytes.size, length - 1)
        System.arraycopy(bytes, 0, slice, 0, copyLen)
        buffer.put(slice)
    }
}
