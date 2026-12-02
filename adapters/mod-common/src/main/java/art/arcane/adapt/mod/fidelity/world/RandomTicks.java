package art.arcane.adapt.mod.fidelity.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;

/** The level's random tick speed gamerule. */
final class RandomTicks {
    private RandomTicks() {
    }

    static int speed(ServerLevel level) {
        return level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
    }
}
