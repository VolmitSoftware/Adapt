package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics leading Hunter, second ability: Dead Zone reaches farther the lower your health is. */
public final class DesperateZone extends PairAbility<DesperateZone.Config> {
  private static final Id CUE_ZONE = Id.adapt("kinetics/desperate_zone");
  /** The shove lands on the attacker's next tick: a hit with knockback slows its attacker right after the damage event. */
  private static final long SHOVE_DELAY_TICKS = 1L;
  private static final double SHOVE_DAMPING = 0.2D;

  public DesperateZone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(KineticsDeadZone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraRangeByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !ItemKinds.isSpear(p.inventory().mainHand())) {
      return;
    }
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    int zoneLevel = KineticsKit.learned(KineticsDeadZone.ID, p);
    if (zone == null || zoneLevel <= 0) {
      return;
    }
    double base = zone.getDeadZoneRange(zoneLevel);
    double distance = p.location().distance(attacker.location());
    if (distance <= base || distance > base + extraRange(p, getActiveLevel(p))) {
      return;
    }
    fire(p, attacker, p.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    int zoneLevel = KineticsKit.learned(KineticsDeadZone.ID, p);
    if (attacker == null || zone == null || zoneLevel <= 0 || !canDamageTarget(p, attacker)) {
      return Outcome.MISSED;
    }
    Vec3 shove = KineticsDeadZone.shoveVector(p.location().position(), attacker.location().position(),
        zone.getShoveForce(zoneLevel));
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid()) {
        attacker.setVelocity(attacker.velocity().multiply(SHOVE_DAMPING).add(shove));
      }
    }, SHOVE_DELAY_TICKS);
    double missing = 1D - Math.max(0D, Math.min(1D, p.health() / Math.max(1D, p.maxHealth())));
    Vec3 toward = attacker.location().position().subtract(p.location().position());
    double yaw = Math.toDegrees(Math.atan2(-toward.x(), toward.z()));
    Rgb tint = new Rgb(200, (int) Math.round(200D * (1D - missing)), (int) Math.round(200D * (1D - missing)));
    cue(p.location().add(0, 1, 0), new FxCue(CUE_ZONE, KineticsKit.args(this).number("yaw", yaw)
        .number("span", 40D + (100D * missing)).number("radius", p.location().distance(attacker.location()))
        .color("tint", tint).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0));
    return Outcome.INSTANT;
  }

  private double extraRange(PlayerRef p, int level) {
    double max = p.maxHealth();
    double missing = max <= 0D ? 0D : Math.max(0D, Math.min(1D, 1D - (p.health() / max)));
    return byLevel(getConfig().extraRangeByLevel, level) * missing;
  }

  @ConfigDescription("Dead Zone's shove reaches farther the more health you are missing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra Dead Zone reach at levels 1, 2 and 3 when you are nearly dead, in blocks.", impact = "Higher values keep attackers farther off when you are hurt.")
    double[] extraRangeByLevel = {1D, 1.5D, 2D};

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
