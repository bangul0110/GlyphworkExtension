package io.github.glyphworkextension.client

import io.github.glyphworkextension.common.DialogProtocol
import net.fabricmc.api.ClientModInitializer
import org.slf4j.LoggerFactory

class GlyphworkExtensionClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientDialogs.register()
        LoggerFactory.getLogger("GlyphworkExtension")
            .info("GlyphworkExtension client loaded. Protocol version: {}.", DialogProtocol.VERSION)
    }
}
