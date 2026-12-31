package me.unknownskittle.saturnic.api.util;

import me.unknownskittle.saturnic.api.mixin.DuckClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public class PacketUtils {

    public static void sendSequencedPacket(PredictiveAction packetCreator) {
        if (MC.level == null || MC.getConnection() == null) {
            return;
        }

        BlockStatePredictionHandler p = ((DuckClientLevel) MC.level).getBlockStatePredictionHandler().startPredicting();

        try (p) {
            int sequence = p.currentSequence();
            MC.getConnection().send(packetCreator.predict(sequence));
        }
    }
}
