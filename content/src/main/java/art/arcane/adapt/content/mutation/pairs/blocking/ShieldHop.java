package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Agility, first ability: a hit your raised shield stops springs you back, as Kip-Up throws you
 * after a hit. Start sprinting soon after and you are at full speed at once, as a wound-up Wind Up.
 */
public final class ShieldHop extends ShieldAbility<ShieldHop.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private final Map<UUID, Long> hopped = playerState();

  public ShieldHop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hopBlocksByLevel, level), 0), 1);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    fire(defender, attacker, null, false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    Vec3 away = p.location().position().subtract(hit.damager().location().position()).withY(0);
    Vec3 back = away.lengthSquared() < 1.0E-6D ? p.location().direction().withY(0).multiply(-1D) : away;
    if (back.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().hopBlocksByLevel, use.level()) * getConfig().speedPerBlock;
    if (!GuardFx.fire(p, BlockingDeclarations.KERNEL_HOP, use.level())) {
      AdaptApi.scheduler().runEntity(p, () -> p.setVelocity(back.normalize().multiply(speed).withY(getConfig().lift)), 1);
    }
    hopped.put(p.uuid(), System.currentTimeMillis() + getConfig().sprintWindowMillis);
    cue(p.location(), new FxCue(BlockingDeclarations.CUE_HOP_SPRING, FxArgs.builder().vector("direction", back).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.particle(Particles.CLOUD, 6, 0, 0.3D, 0.1D, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void sprint(PlayerToggleSprintEvent e) {
    PlayerRef p = e.player();
    Long until = hopped.get(p.uuid());
    if (!e.isSprinting() || until == null) {
      return;
    }
    hopped.remove(p.uuid());
    if (System.currentTimeMillis() <= until && getActiveLevel(p) > 0 && usable()) {
      p.addEffect(EffectInstance.of(SPEED, getConfig().windUpTicks, getConfig().windUpAmplifier).withParticles(false));
    }
  }

  @ConfigDescription("A blocked hit springs you back, and sprinting soon after starts at full speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the hop carries you at levels 1, 2 and 3.", impact = "Higher values put more room behind you.")
    int[] hopBlocksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Hop speed per block.", impact = "Higher values hop harder.")
    double speedPerBlock = 0.18D;
    @ConfigDoc(value = "Upward speed of the hop.", impact = "Higher values hop higher.")
    double lift = 0.42D;
    @ConfigDoc(value = "Time after the hop that sprinting starts at full speed, in milliseconds.", impact = "Higher values give more time.")
    long sprintWindowMillis = 3_000L;
    @ConfigDoc(value = "Ticks of the full-speed sprint, as Wind Up at its peak.", impact = "Higher values keep the speed longer.")
    int windUpTicks = 60;
    @ConfigDoc(value = "Speed amplifier of the full-speed sprint.", impact = "Higher values run faster.")
    int windUpAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
