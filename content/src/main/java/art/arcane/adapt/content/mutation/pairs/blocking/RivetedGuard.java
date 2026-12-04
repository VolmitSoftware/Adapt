package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.BatchRoll;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Crafting, first ability: a plank, iron nugget or ingot from your pack can take a blocked hit's wear,
 * as a crafting repair would; on a Masterwork shield each one also restores durability. Shields you craft roll
 * Masterwork as other crafted gear does.
 */
public final class RivetedGuard extends PairAbility<RivetedGuard.Config> {
  private static final List<Id> RIVETS = List.of(Id.minecraft("iron_nugget"), Id.minecraft("oak_planks"),
      Id.minecraft("spruce_planks"), Id.minecraft("birch_planks"), Id.minecraft("jungle_planks"), Id.minecraft("acacia_planks"),
      Id.minecraft("dark_oak_planks"), Id.minecraft("mangrove_planks"), Id.minecraft("cherry_planks"),
      Id.minecraft("pale_oak_planks"), Id.minecraft("bamboo_planks"), Id.minecraft("crimson_planks"),
      Id.minecraft("warped_planks"), Id.minecraft("iron_ingot"));
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef shield) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, shield, 1D, ThreadLocalRandom.current()::nextDouble) : shield);

  public RivetedGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().masterworkRestoreByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (BlockingShields.isShield(e.currentItem()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    PlayerRef p = use.player();
    if (e == null || ShieldWear.spend(p, RIVETS) == null) {
      return Outcome.MISSED;
    }
    e.setDamage(0);
    if (Forging.isMasterwork(e.item())) {
      int restore = byLevel(getConfig().masterworkRestoreByLevel, use.level());
      AdaptApi.scheduler().runEntity(p, () -> ShieldWear.mend(this, p, restore), 1);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A plank, iron nugget or ingot can take a blocked hit's shield wear; a Masterwork shield also mends, and shields you craft roll Masterwork.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a material takes the wear at levels 1, 2 and 3.", impact = "Higher values save more shield durability.")
    double[] chanceByLevel = {0.25D, 0.4D, 0.55D};
    @ConfigDoc(value = "Durability a Masterwork shield regains per spent material at levels 1, 2 and 3.", impact = "Higher values mend Masterwork shields faster.")
    int[] masterworkRestoreByLevel = {5, 10, 20};
  }
}
