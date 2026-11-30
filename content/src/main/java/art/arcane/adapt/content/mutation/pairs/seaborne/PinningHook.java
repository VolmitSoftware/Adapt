package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;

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
    hold(hook, target, byLevel(getConfig().afterTicksByLevel, use.level()), 0);
    fx(target.location().add(0D, target.height() * 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .particle(Particles.BUBBLE, 8, 0D, 0D, 0D, 0.3D, 0.05D);
    return Outcome.INSTANT;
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
    int[] afterTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Slowness amplifier; 0 is Slowness I.", impact = "Higher values slow harder.")
    int amplifier = 2;
    @ConfigDoc(value = "Ticks between checks that the line still holds.", impact = "Lower values follow the line more closely.")
    int checkTicks = 10;
    @ConfigDoc(value = "Most ticks one hook keeps a mob slowed.", impact = "Higher values let a line hold longer.")
    int maxHoldTicks = 600;
  }
}
