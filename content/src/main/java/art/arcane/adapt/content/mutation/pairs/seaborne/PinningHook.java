package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Ranged, second ability: a mob you hook with your rod is slowed as by Pinning Shot while the line holds. */
public final class PinningHook extends PairAbility<PinningHook.Config> {
  private static final Id BOBBER = Id.minecraft("fishing_bobber");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public PinningHook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().afterTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef hook = e.projectile();
    if (!BOBBER.equals(hook.type()) || !(hook.shooter() instanceof PlayerRef player)
        || !(e.hitEntity() instanceof LivingRef target) || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, hook);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef hook = context(ProjectileRef.class);
    LivingRef target = use.target();
    if (hook == null || target == null) {
      return Outcome.MISSED;
    }
    int afterTicks = byLevel(getConfig().afterTicksByLevel, use.level());
    if (HoldPort.current().available()) {
      double length = Math.max(getConfig().minimumLine, use.player().location().distance(target.location()));
      tether(hook, use.player(), target, length, afterTicks, 0);
    } else {
      hold(hook, target, afterTicks, 0);
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.PIN_SNAG, FxArgs.builder().entity("source", use.player().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.BUBBLE, 8, 0D, 0D, 0D, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private void tether(ProjectileRef hook, PlayerRef player, LivingRef target, double length, int afterTicks, int held) {
    if (target.isDead() || !target.isValid()) {
      return;
    }
    if (!hook.isValid() || hook.isDead() || !player.isOnline() || held >= getConfig().maxHoldTicks
        || !player.location().sameWorld(target.location())) {
      target.addEffect(EffectInstance.of(SLOWNESS, afterTicks, getConfig().amplifier));
      return;
    }
    Vec3 out = target.location().position().subtract(player.location().position());
    double distance = Math.sqrt(out.lengthSquared());
    if (distance > length && distance > 1.0E-6D) {
      Vec3 radial = out.multiply(1D / distance);
      Vec3 velocity = target.velocity();
      double outward = velocity.x() * radial.x() + velocity.y() * radial.y() + velocity.z() * radial.z();
      double pull = Math.min(getConfig().maxPull, (distance - length) * 0.5D);
      target.setVelocity(velocity.subtract(radial.multiply(Math.max(0D, outward) + pull)));
    }
    AdaptApi.scheduler().runEntity(target, () -> tether(hook, player, target, length, afterTicks, held + 1), 1);
  }

  private void hold(ProjectileRef hook, LivingRef target, int afterTicks, int held) {
    if (target.isDead() || !target.isValid()) {
      return;
    }
    if (!hook.isValid() || hook.isDead() || held >= getConfig().maxHoldTicks) {
      target.addEffect(EffectInstance.of(SLOWNESS, afterTicks, getConfig().amplifier));
      return;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, getConfig().checkTicks + 5, getConfig().amplifier));
    AdaptApi.scheduler().runEntity(target, () -> hold(hook, target, afterTicks, held + getConfig().checkTicks),
        getConfig().checkTicks);
  }

  @ConfigDescription("A mob you hook with your fishing rod is slowed while the line holds it, and for a moment after.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the slow lasts after the hook lets go at levels 1, 2 and 3.", impact = "Higher values keep hooked mobs slow longer.")
    int[] afterTicksByLevel = {60, 90, 120};
    @ConfigDoc(value = "Slowness amplifier; 0 is Slowness I.", impact = "Higher values slow harder.")
    int amplifier = 2;
    @ConfigDoc(value = "Ticks between checks that the line still holds.", impact = "Lower values follow the line more closely.")
    int checkTicks = 10;
    @ConfigDoc(value = "Most ticks one hook keeps a mob slowed.", impact = "Higher values let a line hold longer.")
    int maxHoldTicks = 600;
    @ConfigDoc(value = "Shortest line a hooked mob is tethered on, in blocks.", impact = "Higher values give hooked mobs more room.")
    double minimumLine = 3D;
    @ConfigDoc(value = "Strongest pull back toward you per tick when a hooked mob strains past the line.", impact = "Higher values snap mobs back harder.")
    double maxPull = 0.6D;
  }
}
