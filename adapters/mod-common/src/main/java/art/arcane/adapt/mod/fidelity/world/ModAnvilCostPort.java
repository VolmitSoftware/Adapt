package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.AnvilCostPort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.state.ClientStates;
import art.arcane.adapt.platform.entity.PlayerRef;

/** The vanilla and reduced anvil costs, sent to the player whose anvil screen draws both. */
public final class ModAnvilCostPort implements AnvilCostPort {
    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean show(PlayerRef player, int vanillaCost, int reducedCost) {
        if (player == null || !player.isOnline() || !FidelityChannels.has(player.uuid(), FidelityProtocol.WORLD_UI)
                || vanillaCost < reducedCost || reducedCost < 0) {
            return false;
        }
        FxArgs args = FxArgs.builder().number(ClientStates.VANILLA, vanillaCost)
            .number(ClientStates.REDUCED, reducedCost).build();
        FidelityChannels.send(player.uuid(), new FxFrame.ClientState(ClientStates.ANVIL_COST, args),
            FxPriority.GAMEPLAY);
        return true;
    }
}
