package io.github.glyphworkextension.server

import de.flyingfinger.glyphwork.api.DisplayMode
import de.flyingfinger.glyphwork.api.Element
import de.flyingfinger.glyphwork.api.Glyphwork
import de.flyingfinger.glyphwork.api.Scene
import io.github.glyphworkextension.common.DialogElement
import io.github.glyphworkextension.common.DialogEventKind
import io.github.glyphworkextension.common.DialogFeature
import io.github.glyphworkextension.common.DialogProtocol
import io.github.glyphworkextension.common.SessionId
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import java.util.UUID

/** Registers metadata for elements added to an ordinary Glyphwork Scene builder. */
class SceneExtensions internal constructor() {
    internal val elements = linkedMapOf<String, Pair<Element, ElementExtensions>>()

    fun element(id: String, element: Element, configure: ElementExtensions.() -> Unit) {
        require(DialogProtocol.isIdentifier(id) && id !in elements)
        require(elements.size < 64 && elements.values.none { it.first === element })
        elements[id] = element to ElementExtensions().apply(configure)
    }
}

class ElementExtensions internal constructor() {
    internal var color: Int? = null
    internal val handlers = mutableMapOf<DialogEventKind, (Player) -> Unit>()

    fun hoverColor(rgb: Int) {
        require(rgb in 0..0xffffff)
        color = rgb
    }

    fun onRightClick(handler: (Player) -> Unit) {
        handlers[DialogEventKind.RIGHT_CLICK] = handler
    }

    fun onMiddleClick(handler: (Player) -> Unit) {
        handlers[DialogEventKind.MIDDLE_CLICK] = handler
    }
}

class ElementUpdate internal constructor() {
    internal var tint: Int? = null
    internal var fallback: (() -> Unit)? = null

    fun color(rgb: Int?) {
        require(rgb == null || rgb in 0..0xffffff)
        tint = rgb
    }

    /** Update the original Scene data on the player thread before a vanilla redraw. */
    fun fallback(updateScene: () -> Unit) {
        fallback = updateScene
    }
}

class DialogSession internal constructor(
    private val player: Player,
    private val scene: Scene,
    private val glyphwork: Glyphwork,
    private val connections: DialogConnections,
    private val ids: Set<String>,
) {
    /** A color update preserves the open Dialog, its scroll position and its focused control. */
    fun update(id: String, configure: ElementUpdate.() -> Unit): Boolean {
        check(Bukkit.isOwnedByCurrentRegion(player))
        if (id !in ids || glyphwork.openScene(player) !== scene) return false
        val update = ElementUpdate().apply(configure)
        if (connections.color(player, id, update.tint)) return true
        val fallback = update.fallback ?: return false
        fallback()
        glyphwork.redraw(player)
        return true
    }
}

class DialogExtensions internal constructor(private val glyphwork: Glyphwork, private val connections: DialogConnections) {
    fun supports(player: Player, feature: DialogFeature): Boolean = connections.supports(player, feature)

    internal fun debug(player: Player): String = connections.debug(player)

    /**
     * Takes a new Glyphwork builder for this opening on the player's owning thread.
     * Configure ordinary Glyphwork actions on the elements themselves.
     */
    fun open(
        player: Player,
        builder: Scene.Builder,
        title: Component,
        configure: SceneExtensions.() -> Unit,
    ): DialogSession {
        check(Bukkit.isOwnedByCurrentRegion(player))
        val definition = SceneExtensions().apply(configure).elements
        val input = supports(player, DialogFeature.EXTENDED_INPUT)
        val animate = supports(player, DialogFeature.ANIMATION)
        val partial = supports(player, DialogFeature.PARTIAL_UPDATE)
        val active = definition.isNotEmpty() && (input || animate || partial) && glyphwork.hasPack(player) &&
            glyphwork.displayMode(player) != DisplayMode.PLAIN
        val token = if (active) SessionId(UUID.randomUUID()) else null
        builder.title(if (token == null) title else title.insertion(DialogProtocol.SESSION_MARKER + token.value))
        val scene = builder.build()
        require(token == null || DialogProtocol.isIdentifier(scene.id())) { "Invalid protocol scene ID: ${scene.id()}" }
        val handlers = mutableMapOf<Pair<String, DialogEventKind>, (Player) -> Unit>()
        val metadata = definition.map { (id, pair) ->
            val (element, rules) = pair
            val slot = scene.elements().indexOfFirst { it === element }
            require(slot in 0..255) { "$id must refer to one of the first 256 root elements of the Scene" }
            var events = 0
            if (input) {
                for ((kind, handler) in rules.handlers) {
                    events = events or kind.mask
                    handlers[id to kind] = handler
                }
            }
            DialogElement(id, slot, events, rules.color.takeIf { animate })
        }
        connections.close(player)
        // Allow Glyphwork's existing close callback to run before installing the new metadata.
        glyphwork.open(player, scene)
        if (token != null && glyphwork.openScene(player) === scene) {
            connections.open(player, scene, token, metadata, handlers)
        }
        return DialogSession(player, scene, glyphwork, connections, definition.keys.toSet())
    }
}

fun Player.supports(feature: DialogFeature): Boolean =
    Bukkit.getServicesManager().load(DialogExtensions::class.java)?.supports(this, feature) == true
