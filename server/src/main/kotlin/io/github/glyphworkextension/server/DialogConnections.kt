package io.github.glyphworkextension.server

import de.flyingfinger.glyphwork.api.Glyphwork
import de.flyingfinger.glyphwork.api.Scene
import io.github.glyphworkextension.common.DialogElement
import io.github.glyphworkextension.common.DialogEventKind
import io.github.glyphworkextension.common.DialogFeature
import io.github.glyphworkextension.common.DialogMessage
import io.github.glyphworkextension.common.DialogProtocol
import io.github.glyphworkextension.common.SessionId
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class DialogConnections(private val plugin: JavaPlugin, private val glyphwork: Glyphwork) : Listener {
    private val connections = ConcurrentHashMap<UUID, Connection>()

    private class Connection(val player: Player) {
        var negotiated = false
        @Volatile var features = 0
        var session: Session? = null
        private var window = System.nanoTime()
        private var received = 0

        // This counter is used by the plugin messaging callback before crossing onto the entity scheduler.
        @Synchronized
        fun acceptPacket(now: Long): Boolean {
            if (now - window >= 1_000_000_000L) {
                window = now
                received = 0
            }
            if (received >= 12) return false
            received++
            return true
        }
    }

    private data class Session(
        val scene: Scene,
        var metadata: DialogMessage.Open,
        val handlers: Map<Pair<String, DialogEventKind>, (Player) -> Unit>,
    )

    fun register() {
        plugin.server.pluginManager.registerEvents(this, plugin)
        val messenger = plugin.server.messenger
        messenger.registerOutgoingPluginChannel(plugin, DialogProtocol.CHANNEL)
        messenger.registerIncomingPluginChannel(plugin, DialogProtocol.CHANNEL) { _, player, bytes ->
            receive(player, bytes)
        }
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        val player = event.player
        connections[player.uniqueId] = Connection(player)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val player = event.player
        connections.computeIfPresent(player.uniqueId) { _, connection ->
            connection.takeUnless { it.player === player }
        }
    }

    fun supports(player: Player, feature: DialogFeature): Boolean =
        (connections[player.uniqueId]?.features ?: 0) and feature.mask != 0

    fun debug(player: Player): String {
        val connection = connections[player.uniqueId] ?: return "No connection state."
        val session = connection.session?.metadata
        return if (session == null) {
            "Handshake acknowledged: ${connection.negotiated}. No extension session."
        } else {
            "Session ${session.session.value}, scene ${session.scene}, revision ${session.revision}, " +
                "${session.elements.size} tracked elements."
        }
    }

    fun open(
        player: Player,
        scene: Scene,
        session: SessionId,
        elements: List<DialogElement>,
        handlers: Map<Pair<String, DialogEventKind>, (Player) -> Unit>,
    ) {
        val connection = connections[player.uniqueId] ?: return
        close(player)
        val metadata = DialogMessage.Open(session, 0, scene.id(), elements)
        connection.session = Session(scene, metadata, handlers)
        send(player, metadata)
    }

    fun close(player: Player, expected: SessionId? = null) {
        val connection = connections[player.uniqueId] ?: return
        val opened = connection.session ?: return
        if (expected != null && expected != opened.metadata.session) return
        connection.session = null
        send(player, DialogMessage.Close(opened.metadata.session))
    }

    fun color(player: Player, id: String, color: Int?): Boolean {
        if (!supports(player, DialogFeature.PARTIAL_UPDATE) || DialogProtocol.CHANNEL !in player.listeningPluginChannels) {
            return false
        }
        val current = connections[player.uniqueId]?.session ?: return false
        if (glyphwork.openScene(player) !== current.scene) return false
        val index = current.metadata.elements.indexOfFirst { it.id == id }
        if (index < 0) return false
        val element = current.metadata.elements[index]
        if (element.color == color) return true
        val revision = Math.incrementExact(current.metadata.revision)
        val update = DialogMessage.ColorUpdate(current.metadata.session, revision, id, color)
        val elements = current.metadata.elements.toMutableList()
        elements[index] = element.copy(color = color)
        current.metadata = current.metadata.copy(revision = revision, elements = elements)
        send(player, update)
        return true
    }

    private fun receive(player: Player, bytes: ByteArray) {
        val connection = connections[player.uniqueId] ?: return
        if (connection.player !== player || bytes.size > 88 || !connection.acceptPacket(System.nanoTime())) return
        val message = DialogProtocol.decode(bytes) ?: return
        player.scheduler.run(plugin, {
            if (connections[player.uniqueId] !== connection) return@run
            when (message) {
                is DialogMessage.Hello -> {
                    if (DialogProtocol.CHANNEL in player.listeningPluginChannels) {
                        if (!connection.negotiated) {
                            connection.negotiated = true
                            connection.features = message.features and supported
                        }
                        send(player, DialogMessage.Ack(connection.features))
                    }
                }
                is DialogMessage.Close -> close(player, message.session)
                is DialogMessage.Event -> {
                    val opened = connection.session ?: return@run
                    if (message.session == opened.metadata.session && message.revision == opened.metadata.revision &&
                        glyphwork.openScene(player) === opened.scene
                    ) {
                        opened.handlers[message.element to message.kind]?.invoke(player)
                    }
                }
                is DialogMessage.Resync -> {
                    val opened = connection.session ?: return@run
                    if (message.session == opened.metadata.session && glyphwork.openScene(player) === opened.scene) {
                        send(player, opened.metadata)
                    }
                }
                else -> Unit
            }
        }, null)
    }

    private fun send(player: Player, message: DialogMessage) {
        if (DialogProtocol.CHANNEL in player.listeningPluginChannels) {
            player.sendPluginMessage(plugin, DialogProtocol.CHANNEL, DialogProtocol.encode(message))
        }
    }

    private companion object {
        val supported = DialogFeature.EXTENDED_INPUT.mask or DialogFeature.ANIMATION.mask or DialogFeature.PARTIAL_UPDATE.mask
    }
}
