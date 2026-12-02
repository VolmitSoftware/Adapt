package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Seaborne, first ability: arrows loosed while wet keep more of their speed underwater, and from level 2
 * their hits count toward Storm Strike's lightning: every few hits on the same creature call it down.
 */
public final class WetFletching extends PairAbility<WetFletching.Config> {
  private static final ProjectileMemo<Integer> WET = ProjectileMemo.create();
  private static final int FLIGHT_LIMIT = 48;
  /** Speed a vanilla arrow loses per tick in water. */
  private static final double VANILLA_WATER_DRAG = 0.4D;
  private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();
  private final Map<UUID, Count> counts = playerState();

  public WetFletching(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().dragCutByLevel, level), 0), 1);
    statLore(v, getConfig().stormLevel, 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !flights.isEmpty();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !wet(player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Integer level = WET.get(e.damager());
    PlayerRef player = level == null || level < getConfig().stormLevel ? null : ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return;
    }
    stormHit(player, target);
  }

  /** Counts a wet arrow's hit on {@code target}; every few on the same creature calls down Storm Strike's lightning. */
  private void stormHit(PlayerRef player, LivingRef target) {
    Count before = counts.get(player.uuid());
    int hits = before != null && before.target().equals(target.uuid()) ? before.hits() + 1 : 1;
    if (hits < getConfig().hitsPerStrike) {
      counts.put(player.uuid(), new Count(target.uuid(), hits));
      return;
    }
    counts.remove(player.uuid());
    Loc at = target.location();
    at.world().strikeLightningEffect(at.position());
    target.damage(getConfig().lightningDamage, player);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = ArrowShots.arrow(shot);
    PlayerRef archer = use.player();
    int level = use.level();
    double cut = byLevel(getConfig().dragCutByLevel, level);
    Vec3 launched = arrow.velocity();
    if (RangedFidelity.adoptArrow(arrow, (BoltSpec.Builder spec) -> spec
        .waterDrag(VANILLA_WATER_DRAG * (1D - cut))
        .onHit((BoltHit hit) -> {
          if (level >= getConfig().stormLevel && hit.entity() instanceof LivingRef target && canDamageTarget(archer, target)) {
            stormHit(archer, target);
          }
        })).isPresent()) {
      cue(archer.location(), new FxCue(RangedPairCues.WET_FLETCHING, FxArgs.builder().vector("direction", launched).build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, archer, (FxEmitter emitter) -> emitter.burst(Particles.SPLASH, 6, 0.3D));
      return Outcome.INSTANT;
    }
    WET.set(arrow, use.level());
    if (flights.size() < FLIGHT_LIMIT) {
      flights.put(arrow.uuid(), new Flight(arrow, arrow.velocity().length(), byLevel(getConfig().dragCutByLevel, use.level()),
          AdaptApi.clock().tick() + getConfig().flightTicks));
    }
    cue(use.player().location(), new FxCue(RangedPairCues.WET_FLETCHING, FxArgs.builder().vector("direction", arrow.velocity()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.SPLASH, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Flight> it = flights.values().iterator();
    while (it.hasNext()) {
      Flight flight = it.next();
      if (now > flight.untilTick() || !flight.arrow().isValid() || flight.arrow().isInBlock()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(flight.arrow(), () -> keep(flight));
    }
  }

  private static void keep(Flight flight) {
    ProjectileRef arrow = flight.arrow();
    if (!arrow.isInWater()) {
      return;
    }
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    if (speed < 1.0E-3D || speed >= flight.speed()) {
      return;
    }
    double kept = speed + ((flight.speed() - speed) * flight.cut());
    arrow.setVelocity(velocity.multiply(kept / speed));
  }

  private static boolean wet(PlayerRef player) {
    Loc at = player.location();
    return player.isInWater() || at.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  private record Flight(ProjectileRef arrow, double speed, double cut, long untilTick) {
  }

  private record Count(UUID target, int hits) {
  }

  @ConfigDescription("Arrows loosed while wet keep their speed underwater, and their hits call down Storm Strike's lightning.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of water drag taken away at levels 1, 2 and 3.", impact = "Higher values keep underwater arrows faster.")
    double[] dragCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Level from which wet arrow hits count toward lightning.", impact = "Lower values unlock the lightning sooner.")
    int stormLevel = 2;
    @ConfigDoc(value = "Wet arrow hits on the same creature that call lightning.", impact = "Lower values call lightning more often.")
    int hitsPerStrike = 3;
    @ConfigDoc(value = "Damage of the lightning.", impact = "Higher values make the strike hit harder.")
    double lightningDamage = 5D;
    @ConfigDoc(value = "Ticks an arrow keeps its water speed after it leaves the bow.", impact = "Higher values help longer shots.")
    int flightTicks = 100;
  }
}
