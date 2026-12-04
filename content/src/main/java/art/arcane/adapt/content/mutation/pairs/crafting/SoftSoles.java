package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.stealth.StealthTrapSense;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Stealth, second ability: boots you craft have soft soles. Wearing them, sculk sensors and shriekers
 * do not hear your steps, as at Trap Sense's top level; from level 2 your landings and swimming, and at level 3 your
 * eating, drinking and handling of items.
 */
public final class SoftSoles extends PairAbility<SoftSoles.Config> {
  private static final Map<String, Integer> HUSHED = Map.ofEntries(
      Map.entry("step", 1),
      Map.entry("hit_ground", 2), Map.entry("swim", 2), Map.entry("splash", 2), Map.entry("flap", 2),
      Map.entry("eat", 3), Map.entry("drink", 3), Map.entry("equip", 3), Map.entry("unequip", 3),
      Map.entry("item_interact_start", 3), Map.entry("item_interact_finish", 3));
  private final Map<UUID, Long> quietSince = playerState();

  public SoftSoles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_boots"));
    requires(StealthTrapSense.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, hushedAt(level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && !result.isEmpty() && result.type().path().endsWith("_boots") && getActiveLevel(e.player()) > 0) {
      ItemRef soled = result.copy();
      Forging.stamp(soled, e.player());
      ItemVariants.apply(soled, ItemVariants.SOFT_SOLES);
      e.setResult(soled);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockReceiveGameEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !e.gameEvent().isMinecraft()) {
      return;
    }
    Integer needs = HUSHED.get(e.gameEvent().path());
    int level = needs == null ? 0 : getActiveLevel(player);
    if (level < (needs == null ? 1 : needs) || !Forging.craftedBy(player.inventory().armor(EquipmentSlot.FEET), player)
        || !Parents.learned(player, StealthTrapSense.ID)) {
      return;
    }
    Long since = quietSince.get(player.uuid());
    long now = System.currentTimeMillis();
    if (since != null && now - since < getConfig().quietWindowMillis) {
      e.setCancelled(true);
    } else if (fire(player, null, player.location(), false)) {
      quietSince.put(player.uuid(), now);
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  private static int hushedAt(int level) {
    int count = 0;
    for (int needs : HUSHED.values()) {
      count += needs <= level ? 1 : 0;
    }
    return count;
  }

  @ConfigDescription("Boots you craft keep sculk sensors and shriekers from hearing you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "After a hushed vibration, how long later ones are hushed without a new cue, in milliseconds.", impact = "Higher values play the ability cue less often near sculk.")
    long quietWindowMillis = 4_000L;
  }
}
