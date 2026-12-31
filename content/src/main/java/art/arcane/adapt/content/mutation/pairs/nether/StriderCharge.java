package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.mutation.pairs.MountPace;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Kinetics, third ability: spear hits from a strider's back carry its speed as Mounted Shock does, and
 * spear hits from a strider or while striding over lava add fire damage. The striding branch adds no speed bonus,
 * since Charge Lance already scales on-foot spear hits by speed.
 */
public final class StriderCharge extends PairAbility<StriderCharge.Config> {
  /** Stands in for entity.breeze.wind_burst, which 1.20.1 does not have. */
  private static final Id RUSH = Id.minecraft("block.piston.extend");

  private final MountPace pace = new MountPace(playerState());

  public StriderCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fireDamageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.player().vehicle() != null && getActiveLevel(e.player()) > 0) {
      pace.sample(e.player());
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSpear);
    if (hit == null) {
      return;
    }
    if (NetherKit.strider(hit.attacker()) != null || NetherKit.striding(hit.attacker())
        || (hit.attacker().isSprinting() && NetherKit.kindled(hit.attacker()))) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    LivingRef strider = NetherKit.strider(use.player());
    Vec3 stride = strider == null ? null : pace.velocity(use.player(), strider).withY(0D);
    double speed = stride == null ? 0D : Math.min(getConfig().maxSpeedShare, stride.length() / getConfig().fullSpeed);
    e.setDamage((e.damage() * (1D + (speed * getConfig().speedDamageShare))) + byLevel(getConfig().fireDamageByLevel, use.level()));
    NetherMagmaRetort.burn(target, getConfig().burnTicks);
    Vec3 direction = chargeDirection(stride, use.player().eyeLocation().direction());
    cue(target.location(), new FxCue(NetherDeclarations.Cues.STRIDER_CHARGE, FxArgs.builder()
            .number("speed", speed).vector("direction", direction).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> {
          fx.particle(Particles.FLAME, 8, 0D, 1.0D, 0D, 0.4D, 0.03D)
              .particle(Particles.SWEEP_ATTACK, 1, 0D, 1.0D, 0D, 0D, 0.0D)
              .sound(Sounds.ITEM_FIRECHARGE_USE, 0.7F, 0.9F);
          if (speed > 0D) {
            fx.sound(RUSH, (float) (0.3D * speed), 1.2F);
          }
        });
    return Outcome.INSTANT;
  }

  /** The flat way the charge runs: the strider's flat velocity, or the rider's flat look when it is still. */
  static Vec3 chargeDirection(Vec3 striderVelocity, Vec3 look) {
    Vec3 flat = striderVelocity == null ? Vec3.ZERO : striderVelocity.withY(0D);
    if (flat.lengthSquared() > 1.0E-6D) {
      return flat.normalize();
    }
    Vec3 gaze = look.withY(0D);
    return gaze.lengthSquared() > 1.0E-6D ? gaze.normalize() : new Vec3(0D, 0D, 1D);
  }

  @ConfigDescription("Sprint with a spear in the Nether or under Fire Resistance to ignite your target. Lava strides work at any speed, and a strider adds its momentum.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire damage added to each hit, at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] fireDamageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Strider speed in blocks per tick that counts as full speed.", impact = "Lower values reach the full speed bonus sooner.")
    double fullSpeed = 0.3D;
    @ConfigDoc(value = "Damage added at full strider speed, as a share of the hit.", impact = "Higher values reward fast charges more.")
    double speedDamageShare = 0.5D;
    @ConfigDoc(value = "Most of full speed counted, so a launched strider cannot multiply a hit without limit.", impact = "Higher values allow bigger charge hits.")
    double maxSpeedShare = 1.5D;
    @ConfigDoc(value = "How long a struck target burns, in ticks.", impact = "Higher values burn longer.")
    int burnTicks = 40;
  }
}
