package art.arcane.adapt.mod.fidelity.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;

/** The level's random tick speed gamerule. */
final class RandomTicks {
    private RandomTicks() {
    }

    static int speed(ServerLevel level) {
        return level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
    }
}
