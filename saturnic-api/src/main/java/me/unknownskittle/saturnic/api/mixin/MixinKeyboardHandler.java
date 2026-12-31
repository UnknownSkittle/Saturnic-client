package me.unknownskittle.saturnic.api.mixin;

import me.unknownskittle.saturnic.api.contract.FeatureContractService;
import me.unknownskittle.saturnic.api.contract.feature.RotationsFeatureConfig;
import me.unknownskittle.saturnic.api.event.impl.KeyInputEvent;
import me.unknownskittle.saturnic.api.event.impl.KeyboardHandlerEvent;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@Mixin(value = KeyboardHandler.class)
public abstract class MixinKeyboardHandler {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void keyPress(long window, int action, KeyEvent keyEvent, CallbackInfo ci) {
        if (window != MC.getWindow().handle()) return;

        KeyboardHandlerEvent ev = new KeyboardHandlerEvent(keyEvent.key(), keyEvent.scancode(), action, keyEvent.modifiers());

        EVENT_SERVICE.post(ev);

        if (ev.isCancelled()) {
            ci.cancel();
        }
    }
}
