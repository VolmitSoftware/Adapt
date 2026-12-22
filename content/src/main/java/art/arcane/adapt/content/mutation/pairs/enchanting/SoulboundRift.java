package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.enchanting.SoulDropsEvent;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Enchanting leading Rift, second ability: when you die and lose your inventory, your enchanted items go into free
 * ender chest slots instead of the ground, best enchanted first, a level each. A death caused by a player saves half.
 */
public final class SoulboundRift extends PairAbility<SoulboundRift.Config> {
  private static final Id VANISHING = Id.minecraft("vanishing_curse");

  private final MutationStore.PlayerSlot<long[]> readyAt;

  public SoulboundRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_crystal"));
    readyAt = MutationStore.player(this, "ready_at", DataCodecs.LONG_ARRAY, 64);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int items = byLevel(getConfig().maxItemsByLevel, level);
    statLore(v, items >= getConfig().allItemsFrom ? Format.f(items) + "+" : Format.f(items), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.pc(getConfig().pvpShare, 0), 3);
  }

  /** HIGH: before Soulforged's own save, which keeps the Soul Linked item; this takes the rest. */
  @Handle(priority = EventPriority.HIGH)
  public void on(SoulDropsEvent dropsEvent) {
    PlayerDeathEvent e = dropsEvent.death();
    PlayerRef player = e.player();
    if (e.keepInventory() || getActiveDeathLevel(player) <= 0 || !ready(player) || eligible(player, e.drops()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerDeathEvent e = context(PlayerDeathEvent.class);
    InventoryRef chest = use.player().enderChest();
    if (e == null || chest == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    List<ItemRef> picks = eligible(player, e.drops());
    picks.sort(Comparator.comparingInt(SoulboundRift::enchantLevels).reversed());
    int cap = Math.min(byLevel(getConfig().maxItemsByLevel, level), affordable(player));
    if (playerCaused(e, player)) {
      cap = Math.min(cap, (int) Math.floor(picks.size() * getConfig().pvpShare));
    }
    int saved = 0;
    for (ItemRef item : picks) {
      int free = saved < cap ? emptySlot(chest) : -1;
      if (free < 0) {
        break;
      }
      chest.setItem(free, item.copy());
      e.drops().remove(item);
      saved++;
    }
    if (saved == 0) {
      return Outcome.MISSED;
    }
    pay(e, saved);
    long cooldown = cooldownMillis(level);
    readyAt.set(player, new long[]{AdaptApi.clock().millis() + cooldown});
    HudStatus.cooldown(player, this, cooldown);
    EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_SOUL_RIFT,
        FxArgs.builder().integer("items", Math.min(saved, getConfig().glyphCap)).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.particle(Particles.PORTAL, 24, 0D, 0.5D, 0D, 0.6D, 0.2D)
            .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.8F, 0.9F));
    return Outcome.QUIET;
  }

  private boolean ready(PlayerRef player) {
    long[] until = readyAt.get(player);
    return until == null || until.length == 0 || AdaptApi.clock().millis() >= until[0];
  }

  /** Enchanted gear that may go to the ender chest: no vanishing curse, and not the item Soulforged keeps. */
  private List<ItemRef> eligible(PlayerRef player, List<ItemRef> drops) {
    Soulforged forged = owned(Soulforged.ID, Soulforged.class);
    boolean forgedFirst = forged != null && forged.getActiveDeathLevel(player) > 0;
    List<ItemRef> picks = new ArrayList<>();
    for (ItemRef item : drops) {
      if (item != null && !item.isEmpty() && !item.enchantments().isEmpty() && !item.enchantments().containsKey(VANISHING)
          && !(forgedFirst && EnchantingSoulVault.linked(item))) {
        picks.add(item);
      }
    }
    return picks;
  }

  private boolean playerCaused(PlayerDeathEvent e, PlayerRef player) {
    return e.killer() != null
        || CombatTag.since(player, CombatTag.Side.TAKEN, true) <= getConfig().pvpWindowMillis;
  }

  private int affordable(PlayerRef player) {
    return Math.max(0, player.level() / Math.max(1, getConfig().costPerItem));
  }

  /** Each saved item costs levels, taken from the experience the death drops, or from the kept levels. */
  private void pay(PlayerDeathEvent e, int saved) {
    int cost = saved * getConfig().costPerItem;
    if (e.keepLevel()) {
      e.setNewLevel(Math.max(0, e.newLevel() - cost));
    } else {
      e.setDroppedExp(Math.max(0, e.droppedExp() - cost * getConfig().droppedExpPerLevel));
    }
  }

  private static int enchantLevels(ItemRef item) {
    int total = 0;
    for (Map.Entry<Id, Integer> enchant : item.enchantments().entrySet()) {
      total += enchant.getValue();
    }
    return total;
  }

  private static int emptySlot(InventoryRef chest) {
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef item = chest.item(slot);
      if (item == null || item.isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Your enchanted items go into your ender chest when you die instead of dropping.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most enchanted items saved per death at levels 1, 2 and 3.", impact = "Higher values save more of the kit.")
    int[] maxItemsByLevel = {4, 8, 41};
    @ConfigDoc(value = "Item count from which the stat line reads as everything.", impact = "Only changes how the stat line is worded.")
    int allItemsFrom = 41;
    @ConfigDoc(value = "Experience levels each saved item costs.", impact = "Higher values make saving dearer and need more levels.")
    int costPerItem = 1;
    @ConfigDoc(value = "Experience points a level counts for in the experience a death drops.", impact = "Higher values take more of the dropped experience per item.")
    int droppedExpPerLevel = 7;
    @ConfigDoc(value = "Share of the eligible items saved when a player caused the death.", impact = "Higher values save more in PvP.")
    double pvpShare = 0.5D;
    @ConfigDoc(value = "Milliseconds after a player last hurt you in which the death counts as player caused.", impact = "Higher values count more deaths as PvP.")
    long pvpWindowMillis = 10_000L;
    @ConfigDoc(value = "Most item glyph trails the death cue draws.", impact = "Higher values draw more trails.")
    int glyphCap = 6;

    public Config() {
      cooldownMillisByLevel = new long[]{900_000L, 600_000L, 300_000L};
    }
  }
}
