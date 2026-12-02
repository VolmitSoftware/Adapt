package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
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
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Golemancy leading TragOul, third ability: a mob that hits your Guardian loses health and the golem takes it. */
public final class PainfulGuard extends PairAbility<PainfulGuard.Config> {
  private static final Id DRAIN = Id.minecraft("magic");

  public PainfulGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || hit.other() instanceof PlayerRef || !Golems.runs(hit.golem(), GolemCoreType.GUARDIAN)
        || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), Mutations.farmed(hit.owner(), hit.other()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef attacker = use.target();
    if (e == null || attacker == null || !(e.entity() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    double drain = Math.min(byLevel(getConfig().drainByLevel, use.level()), Math.max(0D, attacker.health()));
    if (drain <= 0D) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(attacker, () -> attacker.damage(drain, DRAIN));
    golem.heal(drain);
    Loc chest = golem.location().add(0, golem.height() * 0.6D, 0);
    cue(chest, GolemCues.tether(chest, attacker.location().add(0, attacker.height() * 0.6D, 0), AdaptParticles.BLOOD_MOTE.type()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob that hits one of your Guardian golems loses health, and the golem heals for what it lost.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from the attacker and given to the golem per hit, at levels 1, 2 and 3.", impact = "Higher values make Guardians harder to wear down.")
    double[] drainByLevel = {1D, 1.5D, 2D};
  }
}
