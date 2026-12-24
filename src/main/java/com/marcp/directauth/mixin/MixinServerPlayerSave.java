package com.marcp.directauth.mixin;

import com.marcp.directauth.events.JailedVehicles;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El vehículo del jugador no vuelve al mundo hasta que se autentica (JailedVehicles).
 * 26.1: el jugador ya se lee antes de PlayerList.placeNewPlayer y el vehículo se crea en
 * ServerPlayer.loadAndSpawnParentVehicle (llamado desde PrepareSpawnTask): ahí se aparta.
 */
@Mixin(ServerPlayer.class)
public abstract class MixinServerPlayerSave {

    @Inject(method = "loadAndSpawnParentVehicle", at = @At("HEAD"), cancellable = true)
    private void directAuth$stashVehicle(ValueInput playerInput, CallbackInfo ci) {
        if (JailedVehicles.take((ServerPlayer) (Object) this, playerInput)) ci.cancel();
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void directAuth$writeBackVehicle(ValueOutput output, CallbackInfo ci) {
        JailedVehicles.writeBack((ServerPlayer) (Object) this, output);
    }
}
