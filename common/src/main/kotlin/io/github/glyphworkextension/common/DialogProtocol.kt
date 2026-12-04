package io.github.glyphworkextension.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID

object DialogProtocol {
    const val VERSION = 1
    const val CHANNEL = "glyphworkext:dialog"
    const val MAX_PACKET_BYTES = 8192
    const val SESSION_MARKER = "glyphworkext:session/"
    const val ELEMENT_MARKER = "glyphworkext:element/"
    const val BODY_MARKER = "glyphworkext:body"

    private val identifier = Regex("[a-z0-9_.:/-]{1,64}")

    fun isIdentifier(value: String): Boolean = identifier.matches(value)

    fun encode(message: DialogMessage): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeByte(VERSION)
            when (message) {
                is DialogMessage.Hello -> {
                    out.writeByte(1)
                    out.writeInt(message.features)
                }
                is DialogMessage.Ack -> {
                    out.writeByte(2)
                    out.writeInt(message.features)
                }
                is DialogMessage.Open -> {
                    out.writeByte(3)
                    out.writeSession(message.session)
                    require(message.revision >= 0)
                    out.writeInt(message.revision)
                    out.writeId(message.scene)
                    require(message.elements.size in 1..64)
                    require(message.elements.distinctBy { it.slot }.size == message.elements.size)
                    require(message.elements.distinctBy { it.id }.size == message.elements.size)
                    out.writeByte(message.elements.size)
                    for (element in message.elements) {
                        require(element.slot in 0..255)
                        require(element.events and DialogEventKind.MASK == element.events)
                        out.writeByte(element.slot)
                        out.writeId(element.id)
                        out.writeByte(element.events)
                        out.writeInt(element.hoverColor ?: -1)
                        out.writeInt(element.color ?: -1)
                    }
                }
                is DialogMessage.Close -> {
                    out.writeByte(4)
                    out.writeSession(message.session)
                }
                is DialogMessage.Event -> {
                    out.writeByte(5)
                    out.writeSession(message.session)
                    require(message.revision >= 0)
                    out.writeInt(message.revision)
                    out.writeId(message.element)
                    out.writeByte(message.kind.wireId)
                }
                is DialogMessage.ColorUpdate -> {
                    out.writeByte(6)
                    out.writeSession(message.session)
                    require(message.revision > 0)
                    out.writeInt(message.revision)
                    out.writeId(message.element)
                    out.writeInt(message.color ?: -1)
                }
                is DialogMessage.Resync -> {
                    out.writeByte(7)
                    out.writeSession(message.session)
                }
            }
        }
        return buffer.toByteArray().also { require(it.size <= MAX_PACKET_BYTES) }
    }

    fun decode(bytes: ByteArray): DialogMessage? {
        if (bytes.size !in 2..MAX_PACKET_BYTES) return null
        val input = DataInputStream(ByteArrayInputStream(bytes))
        return try {
            if (input.readUnsignedByte() != VERSION) return null
            val message = when (input.readUnsignedByte()) {
                1 -> DialogMessage.Hello(input.readInt())
                2 -> DialogMessage.Ack(input.readInt())
                3 -> input.readOpen()
                4 -> DialogMessage.Close(input.readSession())
                5 -> input.readEvent()
                6 -> DialogMessage.ColorUpdate(input.readSession(), input.readRevision(), input.readId(), input.readColor())
                7 -> DialogMessage.Resync(input.readSession())
                else -> return null
            }
            message.takeIf { input.available() == 0 }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun DataInputStream.readOpen(): DialogMessage.Open {
        val session = readSession()
        val revision = readRevision()
        val scene = readId()
        val count = readUnsignedByte()
        require(count in 1..64)
        val elements = List(count) {
            val slot = readUnsignedByte()
            val id = readId()
            val events = readUnsignedByte()
            require(events and DialogEventKind.MASK == events)
            DialogElement(id, slot, events, readColor(), readColor())
        }
        require(elements.distinctBy { it.slot }.size == count)
        require(elements.distinctBy { it.id }.size == count)
        return DialogMessage.Open(session, revision, scene, elements)
    }

    private fun DataInputStream.readEvent(): DialogMessage.Event {
        val session = readSession()
        val revision = readRevision()
        val element = readId()
        val id = readUnsignedByte()
        val kind = DialogEventKind.entries.firstOrNull { it.wireId == id }
        requireNotNull(kind)
        return DialogMessage.Event(session, revision, element, kind)
    }

    private fun DataOutputStream.writeId(value: String) {
        require(identifier.matches(value))
        writeByte(value.length)
        writeBytes(value)
    }

    private fun DataInputStream.readId(): String {
        val size = readUnsignedByte()
        require(size in 1..64)
        val bytes = ByteArray(size)
        readFully(bytes)
        return bytes.toString(Charsets.US_ASCII).also { require(identifier.matches(it)) }
    }

    private fun DataOutputStream.writeSession(session: SessionId) {
        writeLong(session.value.mostSignificantBits)
        writeLong(session.value.leastSignificantBits)
    }

    private fun DataInputStream.readSession() = SessionId(UUID(readLong(), readLong()))

    private fun DataInputStream.readRevision() = readInt().also { require(it >= 0) }

    private fun DataInputStream.readColor(): Int? = readInt().also { require(it in -1..0xffffff) }.takeIf { it >= 0 }
}

@JvmInline
value class SessionId(val value: UUID)

enum class DialogFeature(val wireBit: Int) {
    ANIMATION(0),
    EXTENDED_INPUT(1),
    LOCAL_STATE(2),
    PARTIAL_UPDATE(3),
    SMOOTH_SCROLL(4),
    DRAGGABLE_SLIDER(5);

    val mask: Int get() = 1 shl wireBit
}

enum class DialogEventKind(val wireId: Int) {
    RIGHT_CLICK(0),
    MIDDLE_CLICK(1);

    val mask: Int get() = 1 shl wireId

    companion object {
        val MASK = entries.fold(0) { mask, event -> mask or event.mask }
    }
}

data class DialogElement(
    val id: String, val slot: Int, val events: Int,
    val hoverColor: Int? = null, val color: Int? = null,
) {
    init {
        require(hoverColor == null || hoverColor in 0..0xffffff)
        require(color == null || color in 0..0xffffff)
    }
}

sealed interface DialogMessage {
    data class Hello(val features: Int) : DialogMessage
    data class Ack(val features: Int) : DialogMessage
    data class Open(
        val session: SessionId,
        val revision: Int,
        val scene: String,
        val elements: List<DialogElement>,
    ) : DialogMessage
    data class Close(val session: SessionId) : DialogMessage
    data class Event(val session: SessionId, val revision: Int, val element: String, val kind: DialogEventKind) : DialogMessage
    data class ColorUpdate(val session: SessionId, val revision: Int, val element: String, val color: Int?) : DialogMessage {
        init {
            require(revision > 0)
            require(color == null || color in 0..0xffffff)
        }
    }
    data class Resync(val session: SessionId) : DialogMessage
}
