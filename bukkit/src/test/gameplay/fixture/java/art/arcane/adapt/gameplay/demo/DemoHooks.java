package art.arcane.adapt.gameplay.demo;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.PiglinBarterEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Objective;

import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Studio hooks for effects no console command reads: the final enchanting table offers a player was shown, and an
 * entity's invisible and glowing flags. Two switches skip waits the abilities under test do not depend on: a known
 * piglin barter outcome and a short fishing bite. Both switches end on their own after {@link #SWITCH_MILLIS}, so a
 * row that sets one cannot leak it into later takes.
 */
public final class DemoHooks implements Listener {
    private static final long SWITCH_MILLIS = 120_000L;
    private static final double FLAG_RANGE = 64.0D;
    private static final int LURE_TICKS = 20;
    private static final NamespacedKey BREWER = new NamespacedKey("adapt", "brewed_by");
    private final Map<UUID, String> offers = new ConcurrentHashMap<>();
    private volatile ItemStack barterOutcome;
    private volatile long barterUntil;
    private volatile int biteTicks;
    private volatile long biteUntil;

    /**
     * A cancelled prepare shows no offers. Paper fires one right after every enchant, pre-cancelled because the item is
     * now enchanted, and it must not replace the offers the enchant was taken from.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(PrepareItemEnchantEvent event) {
        offers.put(event.getEnchanter().getUniqueId(), describe(event.getOffers()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void on(PiglinBarterEvent event) {
        ItemStack outcome = barterOutcome;
        if (outcome != null && System.currentTimeMillis() < barterUntil) {
            event.getOutcome().clear();
            event.getOutcome().add(outcome.clone());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void on(PlayerFishEvent event) {
        int ticks = biteTicks;
        if (ticks > 0 && System.currentTimeMillis() < biteUntil && event.getState() == PlayerFishEvent.State.FISHING) {
            FishHook hook = event.getHook();
            hook.setWaitTime(ticks, ticks);
            hook.setLureTime(LURE_TICKS, LURE_TICKS);
        }
    }

    /** The offers the player's last table preview ended with: cost:enchantment:level per slot, "-" for an empty slot. */
    public String offers(Player player) {
        return "ADAPT_QA DEMO OFFERS " + offers.getOrDefault(player.getUniqueId(), "none");
    }

    /** Forgets the player's shown offers and ends both switches, so nothing an earlier take left can satisfy a later one. */
    public void reset(Player player) {
        offers.remove(player.getUniqueId());
        barterOutcome = null;
        biteTicks = 0;
    }

    /** Sets every piglin barter outcome to {@code amount} of {@code item} for a while; "off" ends it. */
    public String barter(String item, int amount) {
        if (item.equals("off")) {
            barterOutcome = null;
            return "ADAPT_QA DEMO BARTER off";
        }
        Material material = Objects.requireNonNull(Material.matchMaterial(item), "Unknown item " + item);
        barterOutcome = new ItemStack(material, amount);
        barterUntil = System.currentTimeMillis() + SWITCH_MILLIS;
        return "ADAPT_QA DEMO BARTER " + material.getKey().getKey() + " " + amount;
    }

    /** Marks the item in the player's main hand as brewed by the player, the stamp a brewing stand they own writes. */
    public String brewStamp(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        ItemMeta meta = hand.getItemMeta();
        if (hand.getType().isAir() || meta == null) {
            throw new IllegalArgumentException(player.getName() + " holds nothing to stamp");
        }
        meta.getPersistentDataContainer().set(BREWER, PersistentDataType.STRING, player.getUniqueId().toString());
        hand.setItemMeta(meta);
        player.getInventory().setItemInMainHand(hand);
        return "ADAPT_QA DEMO BREW_STAMP " + player.getName();
    }

    /** Makes a cast hook bite after {@code ticks} for a while; 0 ends it. */
    public String bite(int ticks) {
        biteTicks = Math.max(0, ticks);
        biteUntil = System.currentTimeMillis() + SWITCH_MILLIS;
        return "ADAPT_QA DEMO BITE " + biteTicks;
    }

    /**
     * Invisible and glowing flags of the entity nearest the player that carries {@code tag}. With an objective, the
     * invisible flag is also kept as the score of "#{@code tag}" (1 or 0), so a mid-take command beat can store it for
     * the read after the take.
     */
    public String flags(Player player, String tag, String objective) {
        Entity entity = player.getWorld().getNearbyEntities(player.getLocation(), FLAG_RANGE, FLAG_RANGE, FLAG_RANGE).stream()
                .filter((Entity candidate) -> candidate.getScoreboardTags().contains(tag))
                .min(Comparator.comparingDouble((Entity candidate) -> candidate.getLocation().distanceSquared(player.getLocation())))
                .orElse(null);
        if (entity == null) {
            return "ADAPT_QA DEMO FLAGS " + tag + " none";
        }
        boolean potion = entity instanceof LivingEntity living && living.hasPotionEffect(PotionEffectType.INVISIBILITY);
        boolean invisible = entity.isInvisible() || potion;
        if (objective != null) {
            Objective board = Objects.requireNonNull(Bukkit.getScoreboardManager().getMainScoreboard().getObjective(objective),
                    "No scoreboard objective " + objective);
            board.getScore("#" + tag).setScore(invisible ? 1 : 0);
        }
        return "ADAPT_QA DEMO FLAGS " + tag + " invisible=" + invisible + " glowing=" + entity.isGlowing();
    }

    private static String describe(EnchantmentOffer[] offers) {
        StringJoiner joined = new StringJoiner(" ");
        for (EnchantmentOffer offer : offers) {
            joined.add(offer == null ? "-" : offer.getCost() + ":" + offer.getEnchantment().getKey().getKey() + ":" + offer.getEnchantmentLevel());
        }
        return joined.toString();
    }
}
