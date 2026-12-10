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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Brewing, second ability: an arrow that meets a thrown splash potion in the air, yours or a witch's,
 * breaks it there with a wider cloud.
 */
public final class ShatteringShot extends PairAbility<ShatteringShot.Config> {
  private static final Set<Id> THROWN_POTIONS = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"),
      Id.minecraft("potion"));
  private static final int TRACKED_LIMIT = 48;
  private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();

  public ShatteringShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusScaleByLevel, level), 2), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !flights.isEmpty();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (e.isCancelled() || player == null || flights.size() >= TRACKED_LIMIT || getActiveLevel(player) <= 0) {
      return;
    }
    flights.put(e.projectile().uuid(), new Flight(e.projectile(), player, AdaptApi.clock().tick() + getConfig().flightTicks,
        e.projectile().location().position()));
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Flight> it = flights.values().iterator();
    while (it.hasNext()) {
      Flight flight = it.next();
      if (now > flight.untilTick() || !flight.arrow().isValid() || flight.arrow().isInBlock() || !flight.owner().isOnline()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(flight.arrow(), () -> sweep(flight));
    }
  }

  /**
   * Looks for a potion along the whole path the arrow flew since the last sweep, not only where it is now: an arrow
   * covers about three blocks a tick, so a potion between two sweeps would otherwise be passed through unseen.
   */
  private void sweep(Flight flight) {
    ProjectileRef arrow = flight.arrow();
    Vec3 from = flight.lastSeen();
    Vec3 to = arrow.location().position();
    double reach = getConfig().catchRadius + (arrow.velocity().length() * 0.5D);
    Box path = new Box(from.x(), from.y(), from.z(), to.x(), to.y(), to.z()).expand(reach);
    for (EntityRef entity : arrow.world().entitiesIn(path, (EntityRef candidate) -> THROWN_POTIONS.contains(candidate.type()))) {
      if (entity instanceof ProjectileRef potion && potion.isValid()
          && distanceToPath(potion.location().position(), from, to) <= reach) {
        flights.remove(arrow.uuid());
        AdaptApi.scheduler().runEntity(flight.owner(), () -> fire(flight.owner(), null, potion.location(), false, potion));
        return;
      }
    }
    flights.replace(arrow.uuid(), flight, new Flight(arrow, flight.owner(), flight.untilTick(), to));
  }

  private static double distanceToPath(Vec3 point, Vec3 from, Vec3 to) {
    Vec3 step = to.subtract(from);
    double length = step.lengthSquared();
    double along = length <= 0D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(step) / length));
    return point.distance(from.add(step.multiply(along)));
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef potion = context(ProjectileRef.class);
    if (potion == null || !potion.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef item = potion.item();
    Optional<PotionContents> contents = item == null ? Optional.empty() : item.potionContents();
    if (contents.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc at = potion.location();
    potion.remove();
    double radius = getConfig().splashRadius * byLevel(getConfig().radiusScaleByLevel, use.level());
    PotionDoses.splash(this, use.player(), at, PotionDoses.effects(contents.get()), radius, 1D);
    cue(at, new FxCue(RangedFidelity.CUE_SHATTERING_SHOT, FxArgs.builder().number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.WITCH, 20, radius * 0.5D));
    return Outcome.INSTANT;
  }

  private record Flight(ProjectileRef arrow, PlayerRef owner, long untilTick, Vec3 lastSeen) {
  }

  @ConfigDescription("An arrow that meets a thrown splash potion in the air breaks it there with a wider cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "How many times a normal splash radius the burst reaches at levels 1, 2 and 3.", impact = "Higher values spread the potion wider.")
    double[] radiusScaleByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Radius of a normal splash, in blocks.", impact = "Higher values widen every burst.")
    double splashRadius = 4D;
    @ConfigDoc(value = "Blocks from the arrow within which a potion counts as hit.", impact = "Higher values make potions easier to shoot.")
    double catchRadius = 0.75D;
    @ConfigDoc(value = "Ticks an arrow is watched for potions after it leaves the bow.", impact = "Higher values catch potions on longer shots.")
    int flightTicks = 60;
  }
}
