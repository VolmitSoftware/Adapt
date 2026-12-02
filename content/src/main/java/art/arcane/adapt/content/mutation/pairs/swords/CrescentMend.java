package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Swords leading Blocking, third ability: sword kills repair the shield in your off hand and shorten its cooldown. */
public final class CrescentMend extends PairAbility<CrescentMend.Config> {
  private static final Id SHIELD = Id.minecraft("shield");

  public CrescentMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_apple"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().cooldownCutMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = SwordsKit.swordKiller(e);
    if (player == null || getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand())) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), Mutations.farmed(player, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef shield = player.inventory().offHand();
    if (!BlockingShields.isShield(shield)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    boolean mended = false;
    if (shield.damage() > 0) {
      shield.setDamage(Math.max(0, shield.damage() - byLevel(getConfig().repairByLevel, level)));
      player.inventory().setOffHand(shield);
      mended = true;
    }
    int left = player.cooldownTicks(SHIELD);
    if (left > 0) {
      player.setCooldown(SHIELD, (int) Math.max(0L, left - byLevel(getConfig().cooldownCutMillisByLevel, level) / 50L));
      mended = true;
    }
    if (!mended) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.CRESCENT_MEND, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter
        .particle(Particles.WAX_ON, 6, 0.3D, 0.3D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword kills repair the shield in your off hand and shorten its cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield durability repaired per kill at levels 1, 2 and 3.", impact = "Higher values mend more.")
    int[] repairByLevel = {5, 10, 15};
    @ConfigDoc(value = "Shield cooldown taken off per kill at levels 1, 2 and 3, in milliseconds.", impact = "Higher values ready the shield sooner.")
    long[] cooldownCutMillisByLevel = {1_000L, 2_000L, 3_000L};
  }
}
