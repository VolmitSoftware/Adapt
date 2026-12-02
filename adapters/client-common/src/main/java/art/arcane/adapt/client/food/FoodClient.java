package art.arcane.adapt.client.food;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.world.FoodGrants;
import art.arcane.adapt.mod.fidelity.world.ModFoodPort;
import art.arcane.adapt.platform.value.Id;

/** The local player's food grants from the server, so a right click on a granted item starts eating at once. */
public final class FoodClient {
    private FoodClient() {
    }

    public static void accept(FxFrame.ClientState frame) {
        if (!ModFoodPort.KIND.equals(frame.kind())) {
            return;
        }
        FxArgs args = frame.args();
        Id item = args.id(ModFoodPort.ITEM, null);
        if (item == null) {
            return;
        }
        FoodGrants.client(item, args.flag(ModFoodPort.GRANTED)
            ? new FoodGrants.Grant(Math.max(1, args.integer(ModFoodPort.TICKS, 32)), args.flag(ModFoodPort.ALWAYS),
                null)
            : null);
    }

    public static void reset() {
        FoodGrants.clearClient();
    }
}
