package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlintPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Enchanting, third ability: a Second Chance rewind soon after you enchant undoes the enchant. The
 * item comes back plain, the levels and lapis it cost return, and the table shows the same offers as before.
 */
public final class SecondThoughts extends RewindAbility<SecondThoughts.Config> {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  /** How long the glint takes to drain off an item held in a hand. */
  private static final int GLINT_DRAIN_TICKS = 20;
  private static final int OFF_HAND_SLOT = 40;
  private final Map<UUID, Enchanted> lastEnchant = new ConcurrentHashMap<>();

  public SecondThoughts(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && !e.enchantsToAdd().isEmpty() && getActiveLevel(player) > 0) {
      lastEnchant.put(player.uuid(), new Enchanted(e.item().type(), Map.copyOf(e.enchantsToAdd()), e.button() + 1,
          player.enchantmentSeed(), System.currentTimeMillis()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Enchanted enchanted = lastEnchant.remove(player.uuid());
    if (enchanted == null
        || System.currentTimeMillis() - enchanted.at() > byLevel(getConfig().windowMillisByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerInventoryRef inventory = player.inventory();
    List<ItemRef> contents = inventory.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && item.type().equals(enchanted.type()) && carries(item, enchanted)) {
        for (Id enchantment : enchanted.enchants().keySet()) {
          item.removeEnchantment(enchantment);
        }
        inventory.setItem(slot, item);
        drainGlint(player, inventory, slot);
        player.setLevel(player.level() + enchanted.cost());
        player.setEnchantmentSeed(enchanted.seed());
        Loc hand = player.eyeLocation().add(player.eyeLocation().direction().multiply(0.6D)).add(0D, -0.4D, 0D);
        ChronosFidelity.fly(AdaptApi.platform().host().items().create(LAPIS, enchanted.cost()), hand, player);
        ChronosFidelity.accent(this, hand, ChronosCues.SAND_POUR, FxArgs.EMPTY, player);
        for (ItemRef spill : inventory.addItem(AdaptApi.platform().host().items().create(LAPIS, enchanted.cost()))) {
          player.world().dropItem(player.location().position(), spill);
        }
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  /** A held item loses its glint over a moment, the enchant running out in reverse, instead of at once. */
  private static void drainGlint(PlayerRef player, PlayerInventoryRef inventory, int slot) {
    EquipmentSlot held = slot == inventory.heldSlot() ? EquipmentSlot.MAIN_HAND
        : slot == OFF_HAND_SLOT ? EquipmentSlot.OFF_HAND : null;
    if (held != null && GlintPort.current().available()) {
      GlintPort.current().glint(player, held, 1F, 0F, GLINT_DRAIN_TICKS);
    }
  }

  private static boolean carries(ItemRef item, Enchanted enchanted) {
    for (Map.Entry<Id, Integer> enchant : enchanted.enchants().entrySet()) {
      if (item.enchantmentLevel(enchant.getKey()) != enchant.getValue()) {
        return false;
      }
    }
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastEnchant.remove(e.player().uuid());
  }

  /** {@code seed} is the enchanting seed before the enchant, so an undo brings back the offers already seen. */
  private record Enchanted(Id type, Map<Id, Integer> enchants, int cost, int seed, long at) {
  }

  @ConfigDescription("A Second Chance rewind soon after enchanting undoes the enchant and gives back its price.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after enchanting a rewind still undoes it at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time for second thoughts.")
    long[] windowMillisByLevel = {5_000L, 8_000L, 10_000L};
  }
}
