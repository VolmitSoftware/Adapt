package art.arcane.adapt.mod.platform.entity;

import art.arcane.adapt.mod.platform.mixin.LivingEntityAccess;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

final class ModHealth {
    private ModHealth() {
    }

    static void sync(ServerPlayer player) {
        if (player.connection != null && !player.hasDisconnected()) {
            player.connection.send(new ClientboundSetEntityDataPacket(player.getId(), List.of(
                    SynchedEntityData.DataValue.create(LivingEntityAccess.adapt$health(), player.getHealth()))));
        }
    }
}
