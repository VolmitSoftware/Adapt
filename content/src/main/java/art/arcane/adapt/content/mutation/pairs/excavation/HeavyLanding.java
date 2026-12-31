package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Kinetics, first ability: mobs Earth Mover launches come down hard, taking fall damage as if from
 * higher up. From level 2 each lands with a Windburst that throws the mobs around it.
 */
public final class HeavyLanding extends PairAbility<HeavyLanding.Config> {
  private static final int MAX_TRACKED = 256;
  private final Launches launches = new Launches();
  private final Map<UUID, Fall> falling = new ConcurrentHashMap<>();

  private record Fall(UUID owner, double multiplier, boolean burst, long until) {
  }

  public HeavyLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ExcavationEarthMover.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().fallMultiplierByLevel, level), 2), 1);
    statLore(v, level >= getConfig().burstLevel ? Format.f(getConfig().burstRadius, 1) : "0", 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef mob)) {
      return;
    }
    Fall fall = falling.remove(mob.uuid());
    if (fall == null || fall.until() < System.currentTimeMillis()) {
      return;
    }
    e.setDamage(e.damage() * fall.multiplier());
    if (fall.burst()) {
      burst(mob, fall.owner());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || falling.size() >= MAX_TRACKED) {
      return Outcome.MISSED;
    }
    falling.put(target.uuid(), new Fall(use.player().uuid(), byLevel(getConfig().fallMultiplierByLevel, use.level()),
        use.level() >= getConfig().burstLevel, System.currentTimeMillis() + getConfig().fallWindowMillis));
    AdaptApi.scheduler().runEntity(target, () -> target.setFallDistance(Math.max(target.fallDistance(),
        (float) getConfig().minimumFallBlocks)), 2L);
    return Outcome.INSTANT;
  }

  /** Throws the hostiles around a heavy landing outward, Windburst style. */
  private void burst(LivingRef landed, UUID ownerId) {
    double radius = getConfig().burstRadius;
    PlayerRef owner = null;
    for (PlayerRef online : landed.world().players()) {
      if (online.uuid().equals(ownerId)) {
        owner = online;
      }
    }
    for (EntityRef entity : landed.world().nearbyEntities(landed.location().position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef other) || other.uuid().equals(landed.uuid()) || !Digging.hostile(other)
          || (owner != null && !canDamageTarget(owner, other))) {
        continue;
      }
      Vec3 away = other.location().position().subtract(landed.location().position()).withY(0D);
      Vec3 push = away.lengthSquared() < 0.01D ? new Vec3(0D, getConfig().burstLift, 0D)
          : away.normalize().multiply(getConfig().burstForce).withY(getConfig().burstLift);
      other.setVelocity(push);
    }
    if (!ExcavationFidelity.shock(landed.location(), radius, getConfig().burstForce, 6, owner)) {
      TradeLooks.heave(this, landed.location(), 0.5D, radius, 0.3D, TradeLooks.ground(landed.location()), 12,
          FxKind.AESTHETIC, owner);
      fx(landed.location(), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
          .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 1.4F);
    }
  }

  @ConfigDescription("Mobs Earth Mover launches take heavier fall damage, and land with a burst from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fall damage multiplier on launched mobs at levels 1, 2 and 3.", impact = "Higher values make launched mobs land harder.")
    double[] fallMultiplierByLevel = {1.5D, 1.75D, 2.25D};
    @ConfigDoc(value = "Level from which a launched mob's landing throws the mobs around it.", impact = "Lower values add the burst sooner; above 3 turns it off.")
    int burstLevel = 2;
    @ConfigDoc(value = "Blocks around the landing the burst reaches.", impact = "Higher values throw more of a crowd.")
    double burstRadius = 3D;
    @ConfigDoc(value = "Outward speed of the burst.", impact = "Higher values throw mobs farther.")
    double burstForce = 0.7D;
    @ConfigDoc(value = "Upward speed of the burst.", impact = "Higher values toss mobs higher.")
    double burstLift = 0.35D;
    @ConfigDoc(value = "Fall height in blocks a launched mob counts at least, so a low arc still lands hard.", impact = "Higher values make even short launches hurt on landing.")
    double minimumFallBlocks = 4D;
    @ConfigDoc(value = "Milliseconds after the launch a fall still counts as the heavy landing.", impact = "Higher values keep long falls counted.")
    long fallWindowMillis = 4000L;
  }
}
