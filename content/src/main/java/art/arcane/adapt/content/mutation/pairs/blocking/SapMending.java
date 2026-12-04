package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Herbalism, second ability: Tempered Guard's repair roll on a blocked hit can feed on bone meal or
 * seeds from your pack and mend the shield more.
 */
public final class SapMending extends PairAbility<SapMending.Config> {
  private static final List<Id> BONE_MEAL = List.of(Id.minecraft("bone_meal"));
  private static final List<Id> SEEDS = List.of(Id.minecraft("wheat_seeds"), Id.minecraft("beetroot_seeds"),
      Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"), Id.minecraft("torchflower_seeds"));

  public SapMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().boneMealRepairByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().seedRepairByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().rollChance, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0 && ThreadLocalRandom.current().nextDouble() < getConfig().rollChance) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int repair;
    if (ShieldWear.spend(p, BONE_MEAL) != null) {
      repair = byLevel(getConfig().boneMealRepairByLevel, use.level());
    } else if (ShieldWear.spend(p, SEEDS) != null) {
      repair = byLevel(getConfig().seedRepairByLevel, use.level());
    } else {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(p, () -> ShieldWear.mend(this, p, repair, BlockingDeclarations.CUE_SAP), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A shield repair roll on a blocked hit eats bone meal or seeds and mends more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the repair roll happens when a blocked hit wears the shield; Tempered Guard's middle-level odds.", impact = "Higher values mend more often.")
    double rollChance = ShieldWear.TEMPER_CHANCE;
    @ConfigDoc(value = "Durability one bone meal mends at levels 1, 2 and 3.", impact = "Higher values mend more per bone meal.")
    int[] boneMealRepairByLevel = {10, 15, 20};
    @ConfigDoc(value = "Durability one seed mends at levels 1, 2 and 3.", impact = "Higher values mend more per seed.")
    int[] seedRepairByLevel = {2, 3, 4};
  }
}
