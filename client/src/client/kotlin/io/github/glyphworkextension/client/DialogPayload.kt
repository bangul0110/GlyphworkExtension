package io.github.glyphworkextension.client

import io.github.glyphworkextension.common.DialogProtocol
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier

internal class DialogPayload(val bytes: ByteArray) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<DialogPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<DialogPayload>(Identifier.parse(DialogProtocol.CHANNEL))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, DialogPayload> = StreamCodec.of(
            { buffer, payload -> buffer.writeBytes(payload.bytes) },
            { buffer ->
                val size = buffer.readableBytes()
                val bytes = if (size <= DialogProtocol.MAX_PACKET_BYTES) {
                    ByteArray(size).also { buffer.readBytes(it) }
                } else {
                    buffer.skipBytes(size)
                    ByteArray(0)
                }
                DialogPayload(bytes)
            },
        )
    }
}
