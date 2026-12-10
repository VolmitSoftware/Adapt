package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.signature.RunedReforge;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;

/**
 * Reads for the item cases: which stacks carry a Masterwork bonus ({@link CraftingMasterwork#bonus}) and what a Runed
 * Book holds, so a case can find the piece a real craft rolled and see the bonus move.
 */
final class ProofUnblockItems {
    private static final int OFF_HAND = 40;

    private ProofUnblockItems() {
    }

    static JsonObject run(Player actor, String action, String[] args) {
        return switch (action) {
            case "gear" -> gear(actor);
            default -> throw new IllegalArgumentException("Unknown proof unblock item action " + action);
        };
    }

    /** Every inventory slot (Bukkit numbering, 40 = off hand) with its Masterwork bonus or Runed Book share. */
    private static JsonObject gear(Player actor) {
        PlayerInventoryRef inventory = BukkitRefs.player(actor).inventory();
        JsonArray slots = new JsonArray();
        for (int slot = 0; slot <= OFF_HAND; slot++) {
            ItemRef item = inventory.item(slot);
            if (item == null || item.isEmpty()) {
                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("slot", slot);
            entry.addProperty("type", item.type().toString());
            CraftingMasterwork.Bonus bonus = CraftingMasterwork.bonus(item);
            if (bonus != null) {
                entry.addProperty("bonusShare", bonus.durabilityShare());
                entry.addProperty("bonusEdge", bonus.edge());
            }
            if (RunedReforge.RunedBook.ITEM.is(item)) {
                RunedReforge.RunedBook.Data data = RunedReforge.RunedBook.ITEM.read(item).orElse(null);
                entry.addProperty("runedBook", true);
                Object share = data == null ? null : field(data, "share");
                entry.addProperty("bookShare", share instanceof Number number ? number.doubleValue() : null);
            }
            slots.add(entry);
        }
        JsonObject result = new JsonObject();
        result.add("slots", slots);
        result.addProperty("heldSlot", inventory.heldSlot());
        return result;
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(owner.getClass().getSimpleName() + "." + name + " is not readable", failure);
        }
    }
}
