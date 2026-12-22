package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Hunter leading Taming, third ability: a clean kill leaves scraps; your wolves near the body heal and grow strong. */
public final class TrophyTreats extends PairAbility<TrophyTreats.Config> {
  private static final Id WOLF = Id.minecraft("wolf");

  public TrophyTreats(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().strengthTicks * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0 && HunterKit.cleanKill(e, killer)) {
      fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    LivingRef body = e.entity();
    double radius = getConfig().feedRadius;
    double heal = byLevel(getConfig().healByLevel, use.level());
    int fed = 0;
    for (EntityRef entity : body.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef wolf && WOLF.equals(wolf.type()) && use.player().uuid().equals(wolf.tameOwner())
          && !wolf.isDead()) {
        AdaptApi.scheduler().runEntity(wolf, () -> {
          wolf.setHealth(Math.min(wolf.maxHealth(), wolf.health() + heal));
          wolf.addEffect(EffectInstance.of(HunterKit.STRENGTH, getConfig().strengthTicks, 0));
          cue(wolf.location().add(0D, wolf.height(), 0D), FxCue.of(HunterFidelity.CUE_TROPHY_TREATS), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
              (FxEmitter emitter) -> emitter
              .burst(Particles.HEART, 2, 0.3D));
        });
        fed++;
      }
    }
    return fed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A clean kill feeds your wolves near the body: they heal and gain strength.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health each wolf regains at levels 1, 2 and 3.", impact = "Higher values heal the pack more.")
    double[] healByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "How long the wolves' strength lasts, in ticks.", impact = "Higher values keep the pack strong longer.")
    int strengthTicks = 100;
    @ConfigDoc(value = "How far from the body wolves eat, in blocks.", impact = "Higher values feed wolves farther from the kill.")
    double feedRadius = 8D;
  }
}
