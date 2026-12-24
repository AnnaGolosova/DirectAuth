package com.marcp.directauth.events;

import com.marcp.directauth.DirectAuth;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El vehículo en el que un jugador se desconectó ("RootVehicle" de su fichero) no vuelve al mundo
 * hasta que se autentica. Al entrar todos los jugadores están sin autenticar, así que se aparta en
 * vez de crearlo (26.1: MixinServerPlayerSave en ServerPlayer.loadAndSpawnParentVehicle)
 * y se guarda aquí; cada vez que se guarda el jugador se vuelve a escribir (MixinServerPlayerSave),
 * de modo que el autoguardado, la desconexión o un cierre inesperado dejan su fichero intacto. Así
 * quien entra con su nombre sin contraseña no puede sacar su caballo o su barca con cofre al mundo,
 * en el sitio oculto donde salió. Al autenticarse (PlayerRestrictionHandler.release, con la
 * posición ya restaurada) se crea y se monta como lo hace placeNewPlayer.
 */
public final class JailedVehicles {

    private static final String ROOT_VEHICLE = "RootVehicle";

    private static final Map<UUID, CompoundTag> stashed = new ConcurrentHashMap<>();

    private JailedVehicles() {
    }

    /**
     * ServerPlayer.loadAndSpawnParentVehicle al entrar: aparta el vehículo leído del fichero.
     * Devuelve true si había vehículo (y entonces no se crea ahora).
     */
    public static boolean take(ServerPlayer player, ValueInput playerInput) {
        var rootVehicle = playerInput.read(ROOT_VEHICLE, CompoundTag.CODEC);
        if (rootVehicle.isEmpty()) return false;
        stashed.put(player.getUUID(), rootVehicle.get());
        return true;
    }

    /**
     * Al final de ServerPlayer.addAdditionalSaveData: el fichero conserva el vehículo apartado. Si el
     * jugador ya va montado, el juego ha escrito su vehículo real y no se toca.
     */
    public static void writeBack(ServerPlayer player, ValueOutput output) {
        if (stashed.isEmpty() || player.isPassenger()) return;
        CompoundTag rootVehicle = stashed.get(player.getUUID());
        if (rootVehicle != null) output.store(ROOT_VEHICLE, CompoundTag.CODEC, rootVehicle.copy());
    }

    /** Al final de PlayerList.remove: ya se ha guardado con el vehículo. */
    public static void forget(ServerPlayer player) {
        stashed.remove(player.getUUID());
    }

    /** Al detenerse el servidor. */
    public static void clear() {
        stashed.clear();
    }

    /**
     * Recién autenticado: crea el vehículo y lo monta, como PlayerList.placeNewPlayer (en el nivel
     * del jugador; si ya hay una entidad con su UUID, addWithUUID falla y no se crea). Si está
     * muerto, el vehículo se queda donde estaba, como al morir montado.
     */
    public static void restore(ServerPlayer player) {
        CompoundTag rootVehicle = stashed.remove(player.getUUID());
        if (rootVehicle == null) return;
        ServerLevel level = player.level();
        Entity entity = EntityType.loadEntityRecursive(
            rootVehicle.getCompoundOrEmpty("Entity"), level, EntitySpawnReason.LOAD, e -> !level.addWithUUID(e) ? null : e);
        if (entity == null || !player.isAlive()) return;

        UUID attach = rootVehicle.read("Attach", UUIDUtil.CODEC).orElse(null);
        if (entity.getUUID().equals(attach)) {
            player.startRiding(entity, true, false);
        } else {
            for (Entity passenger : entity.getIndirectPassengers()) {
                if (passenger.getUUID().equals(attach)) {
                    player.startRiding(passenger, true, false);
                    break;
                }
            }
        }

        if (!player.isPassenger()) {
            DirectAuth.LOGGER.warn("Couldn't reattach entity to player");
            entity.discard();
            for (Entity passenger : entity.getIndirectPassengers()) {
                passenger.discard();
            }
        }
    }
}
