package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Pickaxe, first ability: a cobblestone or cobbled deepslate from your pack can take a blocked hit's
 * shield wear, and each stone spent this way also mends the shield.
 */
public final class CobblePatch extends PairAbility<CobblePatch.Config> {
  private static final List<Id> STONE = List.of(Id.minecraft("cobblestone"), Id.minecraft("cobbled_deepslate"));

  public CobblePatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mossy_cobblestone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().repairPerStoneByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    PlayerRef p = use.player();
    if (e == null || ShieldWear.spend(p, STONE) == null) {
      return Outcome.MISSED;
    }
    e.setDamage(0);
    int repair = byLevel(getConfig().repairPerStoneByLevel, use.level());
    AdaptApi.scheduler().runEntity(p, () -> ShieldWear.mend(this, p, repair), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Cobblestone from your inventory can pay a blocked hit's shield wear and mends the shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a stone pays the wear at levels 1, 2 and 3.", impact = "Higher values save more shield durability.")
    double[] chanceByLevel = {0.33D, 0.66D, 1D};
    @ConfigDoc(value = "Durability each spent stone mends at levels 1, 2 and 3.", impact = "Higher values mend more per stone.")
    int[] repairPerStoneByLevel = {4, 7, 10};
  }
}
