package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsCrescentGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/** Swords leading Golemancy, second ability: a sword kill gives your nearest golem a share of Crescent Guard's absorption. */
public final class SharedCrescent extends PairAbility<SharedCrescent.Config> {
  private static final Id ABSORPTION = Id.minecraft("absorption");

  public SharedCrescent(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    requires(SwordsCrescentGuard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().radius, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || crescentGuard(killer) == null) {
      return;
    }
    LivingRef golem = FallenKills.nearestGolem(killer, killer.location(), getConfig().radius);
    if (golem != null) {
      fire(killer, golem, golem.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef golem = use.target();
    SwordsCrescentGuard guard = crescentGuard(player);
    if (golem == null || guard == null) {
      return Outcome.MISSED;
    }
    int guardLevel = guard.getActiveLevel(player);
    double points = SwordsCrescentGuard.absorptionPoints(guard.getAbsorptionAmplifier(guardLevel))
        * byLevel(getConfig().shareByLevel, use.level());
    if (points <= 0D) {
      return Outcome.MISSED;
    }
    int amplifier = Math.max(0, (int) Math.ceil(points / 4D) - 1);
    golem.addEffect(EffectInstance.of(ABSORPTION, guard.getDurationTicks(guardLevel), amplifier).withAmbient(true));
    golem.setAbsorption(Math.max(golem.absorption(), points));
    cue(golem.location().add(0, 1.5D, 0), new FxCue(SwordsDeclarations.CUE_SHARED_CRESCENT, FxArgs.builder()
        .vector("from", player.location().add(0, 1, 0).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.HEART, 3, 0.4D, 0.4D, 0.4D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  private static @Nullable SwordsCrescentGuard crescentGuard(PlayerRef player) {
    SwordsCrescentGuard guard = PairAbility.owned(SwordsCrescentGuard.ID, SwordsCrescentGuard.class);
    return guard == null || !guard.isEnabled() || guard.getActiveLevel(player) <= 0 ? null : guard;
  }

  @ConfigDescription("A sword kill gives your nearest golem a share of the Crescent Guard absorption you get.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Crescent Guard absorption the golem gets, at levels 1, 2 and 3.", impact = "Higher values shield your golem more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far from you a golem may stand to get the share, in blocks.", impact = "Higher values reach golems farther away.")
    double radius = 12D;
  }
}
