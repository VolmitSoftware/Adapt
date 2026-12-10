package art.arcane.adapt.gameplay.proof;

import com.google.gson.JsonObject;
import org.bukkit.entity.Player;

import java.util.Arrays;

/**
 * {@code /adaptqa proof golem <player> unblock <group,action,args...> <token>}: state a live item case needs and no player
 * gesture inside one test reaches, set or read through the product's own code. Each group owns one class.
 */
final class ProofUnblock {
    private ProofUnblock() {
    }

    static JsonObject run(Player actor, String spec) {
        String[] parts = spec.split(",", -1);
        if (parts.length < 2) {
            throw new IllegalArgumentException("unblock needs <group,action,...>: " + spec);
        }
        String[] rest = Arrays.copyOfRange(parts, 2, parts.length);
        return switch (parts[0]) {
            case "item" -> ProofUnblockItems.run(actor, parts[1], rest);
            default -> throw new IllegalArgumentException("Unknown proof unblock group " + parts[0]);
        };
    }
}
