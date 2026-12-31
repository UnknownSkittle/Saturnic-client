package me.unknownskittle.saturnic.api.event.impl;

import me.unknownskittle.saturnic.api.event.Event;
import net.minecraft.world.level.chunk.LevelChunk;

public class ChunkDataEvent extends Event {
    private final LevelChunk chunk;

    public ChunkDataEvent(LevelChunk chunk) {
        this.chunk = chunk;
    }

    public LevelChunk getChunk() {
        return chunk;
    }
}
