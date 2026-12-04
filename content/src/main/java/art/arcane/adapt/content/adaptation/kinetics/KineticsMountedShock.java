package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

public class KineticsMountedShock extends SimpleAdaptation<KineticsMountedShock.Config> {
  public static final Id ID = Id.adapt("kinetics/mounted_shock");
  /** Ticks a mount sample stays fresh enough to score a hit. */
  private static final long FRESH_TICKS = 2L;
  private final Cooldowns chargeCooldown = cooldowns();
  private final Map<UUID, MountSample> mountSamples = playerState();
  private final KineticsShockwave shockwave = new KineticsShockwave(this);

  public KineticsMountedShock() {
    super(ID);
    needs(PlatformNeed.item("iron_spear"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("saddle"));
    setInterval(9999);
    pulseOwners(() -> 50L, this::sampleMount);
  }

  /**
   * Remembers where the mount moved this tick. A rider-steered mount keeps no server velocity, so its speed is read
   * from how far it moved.
   */
  private void sampleMount(PlayerRef p) {
    EntityRef vehicle = p.vehicle();
    if (vehicle == null) {
      mountSamples.remove(p.uuid());
      return;
    }
    Loc at = vehicle.location();
    long tick = AdaptApi.clock().tick();
    MountSample previous = mountSamples.get(p.uuid());
    double speed = 0D;
    if (previous != null && previous.vehicle().equals(vehicle.uuid()) && at.world() != null
        && at.world().equals(previous.at().world()) && tick > previous.tick()) {
      speed = Math.hypot(at.x() - previous.at().x(), at.z() - previous.at().z()) / (tick - previous.tick());
    }
    mountSamples.put(p.uuid(), new MountSample(vehicle.uuid(), at, tick, speed));
  }

  /** Blocks per tick the mount moved horizontally on its latest fresh sample, 0 without one. */
  double mountSpeed(PlayerRef p, EntityRef vehicle) {
    MountSample sample = mountSamples.get(p.uuid());
    if (sample == null || !sample.vehicle().equals(vehicle.uuid())
        || AdaptApi.clock().tick() - sample.tick() > FRESH_TICKS) {
      return 0D;
    }
    return sample.speed();
  }

  private record MountSample(UUID vehicle, Loc at, long tick, double speed) {
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getMountSpeedFactor(level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    EntityRef vehicle = p.vehicle();
    if (vehicle == null) {
      return;
    }

    if (!chargeCooldown.isReady(p.uuid(), getConfig().cooldownMs)) {
      return;
    }

    double bonus = mountedBonus(mountSpeed(p, vehicle), getMountSpeedFactor(combat.level()), getBonusCap(combat.level()));
    if (bonus <= 0D) {
      return;
    }

    chargeCooldown.mark(p.uuid(), getConfig().cooldownMs);
    e.setDamage(e.damage() * (1D + bonus));
    addStat(p, "kinetics.mounted.charges", 1);
    if (masterworked(p)) {
      shockwave.release(new KineticsShockwave.Wave(p, combat.target().location(), getConfig().masterworkShockRadius,
          getConfig().masterworkShockForce, 0D, true, (LivingRef target) -> { }));
    }
    cue(combat.target().location().add(0, 0.8D, 0), FxCue.of(KineticsMotionIds.CUE_HOOF_IMPACT), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
        .particle(Particles.CRIT, 6, 0.2D, 0.1D, 0.2D, 0.2D, 0.05D)
        .chord(Sounds.ENTITY_HORSE_GALLOP, 0.4F, 1.2F, Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.5F, 1.1F));
  }

  static double mountedBonus(double mountSpeed, double speedFactor, double cap) {
    if (!Double.isFinite(mountSpeed) || !Double.isFinite(speedFactor) || !Double.isFinite(cap)) {
      return 0D;
    }

    double bonus = Math.max(0D, mountSpeed) * Math.max(0D, speedFactor);
    return Math.max(0D, Math.min(cap, bonus));
  }

  private double getMountSpeedFactor(int level) {
    return getConfig().mountSpeedFactorBase + (getLevelPercent(level) * getConfig().mountSpeedFactorFactor);
  }

  private double getBonusCap(int level) {
    return getConfig().bonusCapBase + (getLevelPercent(level) * getConfig().bonusCapFactor);
  }

  @ConfigDescription("Spear charges from the saddle hit harder the faster your mount moves.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base multiplier converting mount speed into bonus spear damage.", impact = "Higher values pay more damage per unit of mount speed; this stacks with Taming Mounted Tactics, so keep it modest.")
    double mountSpeedFactorBase = 1.0;
    @ConfigDoc(value = "Additional mount-speed multiplier granted at max level.", impact = "Higher values widen the speed-scaling gain from leveling; stacks with Taming Mounted Tactics mounted damage.")
    double mountSpeedFactorFactor = 1.5;
    @ConfigDoc(value = "Base hard cap on the mounted damage bonus.", impact = "Lower values keep charges tame even on fast mounts and limit stacking with Taming Mounted Tactics.")
    double bonusCapBase = 0.4;
    @ConfigDoc(value = "Additional damage-bonus cap granted at max level.", impact = "Higher values let leveled charges keep more of their speed bonus.")
    double bonusCapFactor = 0.6;
    @ConfigDoc(value = "Minimum milliseconds between boosted mounted charges.", impact = "Higher values space out boosted charges; lower values trigger them more often.")
    long cooldownMs = 2000;
    @ConfigDoc(value = "Masterwork: radius in blocks of the shockwave a mounted charge hit releases around its target.", impact = "Higher values throw hostiles aside from farther away.")
    double masterworkShockRadius = 3;
    @ConfigDoc(value = "Masterwork: push force of the mounted charge shockwave.", impact = "Higher values throw nearby hostiles farther.")
    double masterworkShockForce = 0.7;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
