package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/** Hunter leading Seaborne, second ability: a hit taken while swimming throws you forward in a burst of swim speed. */
public final class SharkBurst extends PairAbility<SharkBurst.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");

  public SharkBurst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && (player.isSwimming() || player.isInWater())) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.eyeLocation().direction();
    if (look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().speedByLevel, use.level());
    if (!HunterFidelity.arm(player, HunterFidelity.KERNEL_SHARK_BURST, use.level(),
        Map.of("speed", getConfig().swimSpeed * speed))) {
      player.setVelocity(look.normalize().multiply(getConfig().swimSpeed * speed));
    }
    player.addEffect(EffectInstance.of(DOLPHINS_GRACE, getConfig().burstTicks, 0));
    cue(player, new FxCue(HunterFidelity.CUE_SHARK_BURST, FxArgs.builder().vector("direction", look).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.BUBBLE, 10, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A hit taken while swimming throws you forward in a burst of swim speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times normal swim speed the burst reaches at levels 1, 2 and 3.", impact = "Higher values throw you farther.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Normal swim speed the burst multiplies, in blocks per tick.", impact = "Higher values make every burst faster.")
    double swimSpeed = 0.4D;
    @ConfigDoc(value = "How long the burst keeps you gliding through water, in ticks.", impact = "Higher values keep the burst going longer.")
    int burstTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
