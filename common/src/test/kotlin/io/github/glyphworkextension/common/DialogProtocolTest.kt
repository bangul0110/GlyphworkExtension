package io.github.glyphworkextension.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class DialogProtocolTest {
    private val session = SessionId(UUID.fromString("d30200ec-d841-442e-8e4e-b578fa75a678"))
    private val open = DialogMessage.Open(
        session, 3, "glyphworkext:test",
        listOf(DialogElement("test_button", 2, DialogEventKind.RIGHT_CLICK.mask, 0x8ee6ff)),
    )

    @Test
    fun `both directions round trip across a binary bridge`() {
        val mask = DialogFeature.ANIMATION.mask or DialogFeature.EXTENDED_INPUT.mask
        val messages = listOf(
            DialogMessage.Hello(mask),
            DialogMessage.Ack(mask),
            open,
            DialogMessage.Event(session, open.revision, "test_button", DialogEventKind.MIDDLE_CLICK),
            DialogMessage.ColorUpdate(session, 4, "test_button", 0x55ff55),
            DialogMessage.Resync(session),
            DialogMessage.Close(session),
        )
        for (message in messages) {
            assertEquals(message, DialogProtocol.decode(DialogProtocol.encode(message)))
        }
    }

    @Test
    fun `invalid versions and malformed frames are rejected`() {
        val valid = DialogProtocol.encode(open)
        assertNull(DialogProtocol.decode(valid.copyOf().apply { this[0] = 0 }))
        assertNull(DialogProtocol.decode(valid + 0.toByte()))
        assertNull(DialogProtocol.decode(ByteArray(DialogProtocol.MAX_PACKET_BYTES + 1)))
        for (length in valid.indices) {
            assertNull(DialogProtocol.decode(valid.copyOf(length)))
        }
    }

    @Test
    fun `element ids and slots are bounded and unique`() {
        assertThrows(IllegalArgumentException::class.java) {
            DialogProtocol.encode(open.copy(elements = open.elements + open.elements))
        }
        assertThrows(IllegalArgumentException::class.java) {
            DialogProtocol.encode(open.copy(elements = listOf(DialogElement("x".repeat(65), 0, 0))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            DialogProtocol.encode(open.copy(elements = listOf(DialogElement("x", 256, 0))))
        }
    }
}
