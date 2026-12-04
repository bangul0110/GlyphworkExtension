package io.github.glyphworkextension.server

import de.flyingfinger.glyphwork.api.Button
import de.flyingfinger.glyphwork.api.Checkbox
import de.flyingfinger.glyphwork.api.Glyphwork
import de.flyingfinger.glyphwork.api.Label
import de.flyingfinger.glyphwork.api.Scene
import de.flyingfinger.glyphwork.api.View
import io.github.glyphworkextension.common.DialogFeature
import io.github.glyphworkextension.common.DialogProtocol
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GlyphworkExtensionPlugin : JavaPlugin(), Listener {
    private lateinit var glyphwork: Glyphwork
    private lateinit var extensions: DialogExtensions
    private val demos = ConcurrentHashMap<UUID, Demo>()

    private class Demo(val player: Player) {
        var checked = false
        var vanillaColor = Button.GRAY
        lateinit var session: DialogSession
    }

    override fun onEnable() {
        glyphwork = Glyphwork.get()
        val connections = DialogConnections(this, glyphwork).also { it.register() }
        extensions = DialogExtensions(glyphwork, connections)
        server.servicesManager.register(DialogExtensions::class.java, extensions, this, ServicePriority.Normal)
        server.pluginManager.registerEvents(this, this)
        logger.info("Glyphwork API connected. Protocol version: ${DialogProtocol.VERSION}.")
    }

    override fun onDisable() {
        demos.clear()
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val player = event.player
        demos.computeIfPresent(player.uniqueId) { _, demo -> demo.takeUnless { it.player === player } }
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        val operation = args.singleOrNull()
        if (operation !in operations) return false
        if (sender !is Player) {
            sender.sendMessage("This command requires a player.")
            return true
        }

        sender.scheduler.run(this, {
            when (operation) {
                "test", "animation", "input", "state" -> openTest(sender, operation == "state")
                "update" -> {
                    val existing = demos[sender.uniqueId]
                    if (existing == null || !toggle(existing)) {
                        toggle(openTest(sender, false))
                    }
                }
                "status", "debug" -> {
                    val supported = DialogFeature.entries.filter { extensions.supports(sender, it) }
                    val features = supported.joinToString().ifEmpty { "none" }
                    sender.sendMessage("Glyphwork resource pack loaded: ${glyphwork.hasPack(sender)}. Client features: $features.")
                    if (operation == "debug") sender.sendMessage(extensions.debug(sender))
                }
            }
        }, null)
        return true
    }

    private fun openTest(player: Player, stateExample: Boolean): Demo {
        val demo = Demo(player)
        val button = Button.of(8, 24, 104, 16)
            .text(if (stateExample) "Toggle state" else "Test click")
            .tint { _: View -> demo.vanillaColor }
            .onClick { click ->
                if (click.player().hasPermission("glyphworkext.test")) {
                    if (stateExample) {
                        toggle(demo)
                        click.player().sendMessage("Server state: ${demo.checked}")
                    } else {
                        click.player().sendMessage("Glyphwork click received.")
                    }
                }
            }
        val builder = Scene.builder("glyphworkext:test", 160, if (stateExample) 76 else 56)
            .background()
            .add(Label.of(8, 8, if (stateExample) "Server state" else "Glyphwork Dialog"))
            .add(button)
            .onClose { click -> demos.remove(click.player().uniqueId, demo) }
        if (stateExample) {
            val checkbox = Checkbox.of(8, 48)
                .text("Glyphwork checkbox")
                .checked { it.get("checkbox_checked", false) }
                .onChange { click, checked ->
                    if (click.player().hasPermission("glyphworkext.test")) {
                        click.set("checkbox_checked", checked)
                    }
                }
            builder.add(checkbox)
        }
        demo.session = extensions.open(player, builder, Component.text("Glyphwork Extension")) {
            element(testButton, button) {
                hoverColor(0x8ee6ff)
                onRightClick { if (it.hasPermission("glyphworkext.test")) it.sendMessage("Glyphwork right click received.") }
                onMiddleClick { if (it.hasPermission("glyphworkext.test")) it.sendMessage("Glyphwork middle click received.") }
            }
        }
        demos[player.uniqueId] = demo
        return demo
    }

    private fun toggle(demo: Demo): Boolean {
        val value = !demo.checked
        val changed = demo.session.update(testButton) {
            color(if (value) 0x74ff9a else null)
            fallback { demo.vanillaColor = if (value) TextColor.color(0x74ff9a) else Button.GRAY }
        }
        if (changed) demo.checked = value
        return changed
    }

    private companion object {
        const val testButton = "test_button"
        val operations = setOf("test", "animation", "input", "state", "update", "status", "debug")
    }
}
