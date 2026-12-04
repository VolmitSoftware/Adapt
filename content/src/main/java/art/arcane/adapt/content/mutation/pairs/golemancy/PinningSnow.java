package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Golemancy leading Ranged, second ability: your frost golems' snowballs carry your Pinning Shot slow. */
public final class PinningSnow extends PairAbility<PinningSnow.Config> {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Golems.Cooldowns pinned = new Golems.Cooldowns();

  public PinningSnow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("snowball"));
    requires(RangedPinningShot.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    pinned.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef snowball) || !SNOWBALL.equals(snowball.type())) {
      return;
    }
    Golems.Hit hit = Golems.hit(e, false);
    if (hit == null || hit.golem().body() != GolemBody.FROST || getActiveLevel(hit.owner()) <= 0
        || !pinned.ready(hit.other().uuid(), System.currentTimeMillis())) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    RangedPinningShot pinning = PairAbility.owned(RangedPinningShot.ID, RangedPinningShot.class);
    int pinLevel = Golems.level(pinning, use.player());
    if (target == null || pinLevel <= 0 || !canPVE(use.player(), target)) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.round(pinning.getDurationTicks(pinLevel) * byLevel(getConfig().shareByLevel, use.level()));
    if (ticks <= 0) {
      return Outcome.MISSED;
    }
    pinned.start(target.uuid(), System.currentTimeMillis(), getConfig().reapplyMillis);
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, pinning.getAmplifier(pinLevel)));
    cue(target.location().add(0, 0.5D, 0), new FxCue(Id.adapt("golemancy/pin_snow"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.SNOWFLAKE, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your frost golems' snowballs carry your Pinning Shot slow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Pinning Shot slow time the snowballs carry, at levels 1, 2 and 3.", impact = "Higher values pin targets longer.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Time before snowballs can pin the same target again, in milliseconds.", impact = "Lower values refresh the slow more often.")
    long reapplyMillis = 1_000L;
  }
}
