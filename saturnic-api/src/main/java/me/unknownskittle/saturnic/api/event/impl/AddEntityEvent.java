package me.unknownskittle.saturnic.api.event.impl;

import me.unknownskittle.saturnic.api.event.Event;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;

public class AddEntityEvent extends Event {

    private final ClientboundAddEntityPacket packet;

    public AddEntityEvent(ClientboundAddEntityPacket packet) {
        this.packet = packet;
    }

    public ClientboundAddEntityPacket getPacket() {
        return packet;
    }
}
