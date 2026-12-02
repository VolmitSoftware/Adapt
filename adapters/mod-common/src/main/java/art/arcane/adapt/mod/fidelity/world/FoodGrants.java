package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.FoodSpec;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player food grants as both sides see them: the server holds every player's full grants, the client only its
 * own player's eating time and edibility, synced by {@link ModFoodPort}. Item use, use time, the eating animation and
 * the finished meal read them from here on either side.
 */
public final class FoodGrants {
    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");
    private static final Map<UUID, Map<Id, FoodSpec>> SERVER = new ConcurrentHashMap<>();
    private static final Map<Id, Grant> CLIENT = new ConcurrentHashMap<>();
    private static final Set<Player> EATERS = Collections.synchronizedSet(
        Collections.newSetFromMap(new IdentityHashMap<>()));

    /** What a use of a granted item needs: how long eating takes, whether a full player may eat, the meal itself. */
    public record Grant(int eatTicks, boolean alwaysEdible, FoodSpec spec) {
    }

    private FoodGrants() {
    }

    static void grant(UUID player, Id item, FoodSpec spec) {
        SERVER.computeIfAbsent(player, (UUID ignored) -> new ConcurrentHashMap<>()).put(item, spec);
    }

    static void revoke(UUID player, Id item) {
        Map<Id, FoodSpec> grants = SERVER.get(player);
        if (grants != null) {
            grants.remove(item);
            if (grants.isEmpty()) {
                SERVER.remove(player, grants);
            }
        }
    }

    static Map<Id, FoodSpec> granted(UUID player) {
        Map<Id, FoodSpec> grants = SERVER.get(player);
        return grants == null ? Map.of() : grants;
    }

    static Set<UUID> holders() {
        return SERVER.keySet();
    }

    static void clearServer() {
        SERVER.clear();
    }

    /** The local player's grant for an item, from the server's food frame; null when revoked. */
    public static void client(Id item, Grant grant) {
        if (grant == null) {
            CLIENT.remove(item);
        } else {
            CLIENT.put(item, grant);
        }
    }

    public static void clearClient() {
        CLIENT.clear();
        EATERS.clear();
    }

    /** The grant that makes this stack food for the player on the side the player lives on, or null. */
    public static Grant find(Player player, ItemStack stack) {
        if (player == null || stack.isEmpty() || (SERVER.isEmpty() && CLIENT.isEmpty())) {
            return null;
        }
        Id item = ModRefs.item(stack).type();
        if (player.level().isClientSide()) {
            return CLIENT.get(item);
        }
        Map<Id, FoodSpec> grants = SERVER.get(player.getUUID());
        FoodSpec spec = grants == null ? null : grants.get(item);
        return spec == null ? null : new Grant(Math.max(1, spec.eatTicks()), spec.alwaysEdible(), spec);
    }

    /** Whether the player may start eating the stack now; false when it is not granted food. */
    public static boolean edible(Player player, ItemStack stack) {
        Grant grant = find(player, stack);
        return grant != null && player.canEat(grant.alwaysEdible());
    }

    public static void startEating(Player player) {
        EATERS.add(player);
    }

    public static void stopEating(Player player) {
        if (!EATERS.isEmpty()) {
            EATERS.remove(player);
        }
    }

    /** Whether a player is eating this exact stack under a grant, so it shows the eating animation. */
    public static boolean eating(ItemStack stack) {
        if (EATERS.isEmpty()) {
            return false;
        }
        synchronized (EATERS) {
            Iterator<Player> players = EATERS.iterator();
            while (players.hasNext()) {
                Player player = players.next();
                if (player.isRemoved()) {
                    players.remove();
                } else if (player.getUseItem() == stack) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Finishes a granted meal: hunger, the burp, the content callback and one item used up. */
    public static ItemStack eat(Level level, Player player, ItemStack stack, Grant grant) {
        if (!level.isClientSide() && grant.spec() != null && player instanceof ServerPlayer server) {
            FoodSpec spec = grant.spec();
            player.getFoodData().eat(spec.nutrition(), spec.saturation());
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BURP,
                SoundSource.PLAYERS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            if (spec.onEaten() != null) {
                try {
                    spec.onEaten().accept(ModRefs.player(server));
                } catch (RuntimeException failure) {
                    LOGGER.error("Food callback failed for {}", ModRefs.item(stack).type(), failure);
                }
            }
        }
        stopEating(player);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return stack;
    }
}
