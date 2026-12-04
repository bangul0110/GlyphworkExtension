package io.github.glyphworkextension.client

import io.github.glyphworkextension.common.DialogElement
import io.github.glyphworkextension.common.DialogEventKind
import io.github.glyphworkextension.common.DialogFeature
import io.github.glyphworkextension.common.DialogMessage
import io.github.glyphworkextension.common.DialogProtocol
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ActiveTextCollector
import net.minecraft.client.gui.TextAlignment
import net.minecraft.client.gui.components.AbstractStringWidget
import net.minecraft.client.gui.components.FocusableTextWidget
import net.minecraft.client.gui.components.events.ContainerEventHandler
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.dialog.DialogScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence

object ClientDialogs {
    private val supported = DialogFeature.EXTENDED_INPUT.mask or DialogFeature.ANIMATION.mask or DialogFeature.PARTIAL_UPDATE.mask

    private class Pending(val metadata: DialogMessage.Open, val receivedAt: Long) {
        val elementMarkers = metadata.elements.associateBy { DialogProtocol.ELEMENT_MARKER + it.slot }
    }

    private val pending = linkedMapOf<String, Pending>()
    private val retired = linkedSetOf<String>()
    private var active: Pending? = null
    private var attachedScreen: Screen? = null
    private var features = 0
    private var acknowledged = false
    private var helloAttempts = 0
    private var lastHello = 0L
    private var lastResync = 0L

    private var hovered: DialogElement? = null
    private var hoverStarted = 0L
    private var pressedAt = 0L

    fun register() {
        PayloadTypeRegistry.serverboundPlay().register(DialogPayload.TYPE, DialogPayload.CODEC)
        PayloadTypeRegistry.clientboundPlay().register(DialogPayload.TYPE, DialogPayload.CODEC)
        ClientPlayNetworking.registerGlobalReceiver(DialogPayload.TYPE) { payload, context ->
            val message = DialogProtocol.decode(payload.bytes) ?: return@registerGlobalReceiver
            val client = context.client()
            val player = context.player()
            client.execute {
                if (client.player === player) receive(message, client.gui.screen())
            }
        }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> clear() }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> clear() }
        ClientTickEvents.END_CLIENT_TICK.register(::tick)
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (marker(screen) != null) {
                ScreenMouseEvents.allowMouseClick(screen).register { clicked, event ->
                    val kind = when (event.button()) {
                        1 -> DialogEventKind.RIGHT_CLICK
                        2 -> DialogEventKind.MIDDLE_CLICK
                        else -> null
                    }
                    kind == null || !sendClick(clicked, event.x(), event.y(), kind)
                }
                ScreenMouseEvents.beforeMouseClick(screen).register { clicked, event ->
                    if (event.button() == 0 && attach(clicked) != null) {
                        press(clicked, event.x(), event.y())
                    }
                }
            }
        }
    }

    private fun tick(client: Minecraft) {
        if (client.player == null || client.connection == null) return
        val now = System.nanoTime()
        if (!acknowledged && helloAttempts < 5 &&
            (helloAttempts == 0 || now - lastHello >= 1_000_000_000L) &&
            ClientPlayNetworking.canSend(DialogPayload.TYPE)
        ) {
            lastHello = now
            helloAttempts++
            send(DialogMessage.Hello(supported))
        }
        pending.entries.removeIf { it.value !== active && now - it.value.receivedAt > 5_000_000_000L }
        attach(client.gui.screen())
    }

    private fun receive(message: DialogMessage, screen: Screen?) {
        when (message) {
            is DialogMessage.Ack -> {
                features = message.features and supported
                acknowledged = true
            }
            is DialogMessage.Open -> if (acknowledged && features != 0) {
                val key = DialogProtocol.SESSION_MARKER + message.session.value
                if (key in retired) return
                val old = pending[key]
                if (old == null || old.metadata.revision < message.revision) {
                    pending[key] = Pending(message, System.nanoTime())
                    if (pending.size > 4) {
                        val expired = pending.entries.first { it.value !== active && it.key != key }.key
                        pending.remove(expired)
                    }
                }
                attach(screen)
            }
            is DialogMessage.Close -> {
                val closed = retire(DialogProtocol.SESSION_MARKER + message.session.value)
                if (closed != null && closed === active) detach()
            }
            is DialogMessage.ColorUpdate -> colorUpdate(message, screen)
            else -> Unit
        }
    }

    private fun colorUpdate(message: DialogMessage.ColorUpdate, screen: Screen?) {
        if (features and DialogFeature.PARTIAL_UPDATE.mask == 0) return
        val key = DialogProtocol.SESSION_MARKER + message.session.value
        val old = pending[key] ?: return
        if (message.revision <= old.metadata.revision) return
        val affected = old.metadata.elements.indexOfFirst { it.id == message.element }
        if (affected < 0 || message.revision != old.metadata.revision + 1) {
            val now = System.nanoTime()
            if ((lastResync == 0L || now - lastResync >= 1_000_000_000L) && send(DialogMessage.Resync(message.session))) {
                lastResync = now
            }
            return
        }
        val elements = old.metadata.elements.toMutableList()
        elements[affected] = elements[affected].copy(color = message.color)
        pending[key] = Pending(old.metadata.copy(revision = message.revision, elements = elements), old.receivedAt)
        attach(screen)
    }

    private fun marker(screen: Screen?): String? {
        if (screen !is DialogScreen<*>) return null
        val value = screen.title.style.insertion ?: return null
        return value.takeIf { it.length == DialogProtocol.SESSION_MARKER.length + 36 &&
            it.startsWith(DialogProtocol.SESSION_MARKER) }
    }

    private fun attach(screen: Screen?): Pending? {
        if (features == 0) return null
        val key = marker(screen)
        val previous = active
        if (previous != null && key != marker(attachedScreen)) {
            markRetired(previous)
            send(DialogMessage.Close(previous.metadata.session))
            detach()
        }
        val current = pending[key]
        if (current?.metadata?.session != active?.metadata?.session || screen !== attachedScreen) {
            hovered = null
            pressedAt = 0
        }
        active = current
        attachedScreen = if (current == null) null else screen
        return current
    }

    private fun markRetired(previous: Pending) {
        retire(DialogProtocol.SESSION_MARKER + previous.metadata.session.value)
    }

    private fun retire(key: String): Pending? {
        retired.add(key)
        if (retired.size > 32) retired.remove(retired.first())
        return pending.remove(key)
    }

    private fun detach() {
        active = null
        attachedScreen = null
        hovered = null
        pressedAt = 0
    }

    private fun clear() {
        pending.clear()
        retired.clear()
        detach()
        acknowledged = false
        features = 0
        helloAttempts = 0
        lastResync = 0
    }

    private fun sendClick(screen: Screen, x: Double, y: Double, kind: DialogEventKind): Boolean {
        if (features and DialogFeature.EXTENDED_INPUT.mask == 0) return false
        val session = attach(screen) ?: return false
        val widget = widgetAt(screen, x, y) ?: return false
        val element = target(session, screen, widget, x, y) ?: return false
        if (element.events and kind.mask == 0) return false
        return send(DialogMessage.Event(session.metadata.session, session.metadata.revision, element.id, kind))
    }

    private fun press(screen: Screen, x: Double, y: Double) {
        val session = active ?: return
        val widget = widgetAt(screen, x, y) ?: return
        val element = target(session, screen, widget, x, y) ?: return
        if (element.hoverColor != null) {
            hovered = element
            pressedAt = System.nanoTime()
            hoverStarted = pressedAt
        }
    }

    private fun widgetAt(container: ContainerEventHandler, x: Double, y: Double): FocusableTextWidget? {
        val child = container.getChildAt(x, y).orElse(null)
        return when (child) {
            is FocusableTextWidget -> child.takeIf { it.isActive }
            is ContainerEventHandler -> widgetAt(child, x, y)
            else -> null
        }
    }

    private fun target(
        session: Pending, screen: Screen, widget: AbstractStringWidget, x: Double, y: Double,
    ): DialogElement? {
        val hits = ActiveTextCollector.ClickableStyleFinder(screen.font, x.toInt(), y.toInt())
        widget.visitLines(hits)
        return session.elementMarkers[hits.result()?.insertion]
    }

    @JvmStatic
    fun tint(
        widget: AbstractStringWidget, original: ActiveTextCollector, mouseX: Int, mouseY: Int,
    ): ActiveTextCollector {
        if (features and (DialogFeature.ANIMATION.mask or DialogFeature.PARTIAL_UPDATE.mask) == 0 ||
            widget !is FocusableTextWidget ||
            widget.message.style.insertion != DialogProtocol.BODY_MARKER
        ) return original
        val screen = Minecraft.getInstance().gui.screen() ?: return original
        val session = active ?: return original
        if (attachedScreen !== screen) return original
        val element = if (features and DialogFeature.ANIMATION.mask != 0 &&
            widgetAt(screen, mouseX.toDouble(), mouseY.toDouble()) === widget
        ) {
            target(session, screen, widget, mouseX.toDouble(), mouseY.toDouble())
        } else {
            null
        }
        val now = System.nanoTime()
        if (hovered?.slot != element?.slot) {
            hovered = element
            hoverStarted = now
            pressedAt = 0
        }
        val elapsed = ((now - hoverStarted) / 150_000_000.0).coerceIn(0.0, 1.0)
        val eased = 1 - (1 - elapsed) * (1 - elapsed) * (1 - elapsed)
        val press = if (pressedAt == 0L) 0.0 else (1 - (now - pressedAt) / 110_000_000.0).coerceIn(0.0, 1.0)
        val animate = element?.hoverColor != null && (eased != 0.0 || press != 0.0)
        if (!animate && session.metadata.elements.none { it.color != null }) return original
        return TintCollector(original, session.elementMarkers, element?.slot?.takeIf { animate }, eased, press)
    }

    private fun send(message: DialogMessage): Boolean {
        if (!ClientPlayNetworking.canSend(DialogPayload.TYPE)) return false
        ClientPlayNetworking.send(DialogPayload(DialogProtocol.encode(message)))
        return true
    }

    private class TintCollector(
        private val delegate: ActiveTextCollector,
        private val elements: Map<String, DialogElement>,
        private val animatedSlot: Int?,
        private val hover: Double,
        private val press: Double,
    ) : ActiveTextCollector {
        private val styles = java.util.IdentityHashMap<Style, Style>()

        override fun defaultParameters(): ActiveTextCollector.Parameters = delegate.defaultParameters()

        override fun defaultParameters(parameters: ActiveTextCollector.Parameters) {
            delegate.defaultParameters(parameters)
        }

        override fun accept(
            alignment: TextAlignment, x: Int, y: Int, parameters: ActiveTextCollector.Parameters, text: FormattedCharSequence,
        ) {
            delegate.accept(alignment, x, y, parameters, FormattedCharSequence { sink ->
                text.accept { index, style, code ->
                    val element = elements[style.insertion]
                    val output = if (element != null && (element.color != null || element.slot == animatedSlot)) {
                        styles.computeIfAbsent(style) { it.withColor(mix(it.color?.value ?: 0xffffff, element)) }
                    } else {
                        style
                    }
                    sink.accept(index, output, code)
                }
            })
        }

        override fun acceptScrolling(
            text: Component, x: Int, y: Int, right: Int, bottom: Int, color: Int, parameters: ActiveTextCollector.Parameters,
        ) {
            delegate.acceptScrolling(text, x, y, right, bottom, color, parameters)
        }

        private fun mix(base: Int, element: DialogElement): Int {
            val color = element.color ?: 0xffffff
            val processing = element.slot == animatedSlot
            val tint = element.hoverColor ?: 0xffffff
            fun channel(shift: Int): Int {
                val original = (base shr shift) and 255
                val filtered = (original * ((color shr shift) and 255)) / 255.0
                if (!processing) return filtered.toInt()
                val filter = ((tint shr shift) and 255) / 255.0
                return (filtered * (1 + (filter - 1) * hover) * (1 - 0.3 * press)).toInt()
            }
            return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}
