package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Discovery, third ability: out of combat a held Surface Skate keeps building speed up to a cap, twice
 * as fast in a biome or structure Trailblazer had not logged when you arrived. Any fight, sneak, stop, mount or glide
 * drops it at once.
 */
public final class LongHaul extends PairAbility<LongHaul.Config> {
  static final Id CUE = Id.adapt("kinetics/long_haul");
  static final String SLOT = "long-haul";
  private static final double TICKS_PER_SECOND = 20D;
  private final Map<UUID, Haul> hauls = playerState();
  private final Map<UUID, Set<Id>> fresh = playerState();
  private final Map<UUID, Boolean> inFreshStructure = playerState();

  public LongHaul(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().buildPerSecond, 0), 2);
    statLore(v, Format.duration(getConfig().combatWindowMillis, 0), 3);
  }

  @Override
  public void unregister() {
    for (UUID id : hauls.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        drop(p);
      }
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0) {
      if (hauls.containsKey(p.uuid())) {
        drop(p);
      }
      return;
    }
    survey(p);
    Haul haul = hauls.get(p.uuid());
    if (!eligible(p)) {
      if (haul != null) {
        drop(p);
      }
      return;
    }
    if (haul == null) {
      fire(p, null, p.location(), false);
      return;
    }
    if (!e.changedPosition()) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    int level = getActiveLevel(p);
    double cap = byLevel(getConfig().capByLevel, level);
    long elapsed = Math.max(0L, Math.min(getConfig().maxStepTicks, tick - haul.lastTick()));
    double rate = getConfig().buildPerSecond * (unmapped(p) ? getConfig().newBiomeFactor : 1D);
    double built = Math.min(cap, haul.built() + rate * elapsed / TICKS_PER_SECOND);
    double applied = haul.applied();
    if (Math.abs(built - applied) >= getConfig().applyStep || (built >= cap && applied < cap)) {
      AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, built,
          AttributeOperation.ADD_MULTIPLIED_TOTAL);
      applied = built;
    }
    hauls.put(p.uuid(), new Haul(built, applied, tick));
    if (p.ticksLived() % getConfig().cueTicks == 0) {
      trail(p, e, built / Math.max(1.0E-6D, cap));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drop(e.player());
    fresh.remove(e.player().uuid());
    inFreshStructure.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    hauls.put(use.player().uuid(), new Haul(0D, 0D, AdaptApi.clock().tick()));
    return Outcome.QUIET;
  }

  /** Skating at a held sprint on natural ground, on foot, out of combat. */
  private boolean eligible(PlayerRef p) {
    if (!p.isSprinting() || p.isSneaking() || p.vehicle() != null || p.isGliding()
        || p.isSwimming() || !skating(p) || CombatTag.inCombat(p, getConfig().combatWindowMillis)) {
      return false;
    }
    return !p.isOnGround() || natural(KineticsKit.ground(p));
  }

  private static boolean skating(PlayerRef p) {
    KineticsSurfaceSkate skate = PairAbility.owned(KineticsSurfaceSkate.ID, KineticsSurfaceSkate.class);
    return skate != null && skate.skating(p);
  }

  static boolean natural(BlockRef ground) {
    return ground.isSolid() && !XpProvenance.isPlayerPlaced(ground);
  }

  /**
   * Notes the biome and structures the player stands in that Trailblazer has not logged yet. A place noted this way
   * stays new for the rest of the session, so Trailblazer logging it on arrival does not end the faster build.
   */
  private void survey(PlayerRef p) {
    Set<Id> seen = fresh.computeIfAbsent(p.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    Loc at = p.location();
    Id biome = at.world().blockAt(at).biome();
    if (biome != null && !seen.contains(biome)) {
      note(p, seen, biome);
    }
    if (p.ticksLived() % getConfig().structureCheckTicks == 0) {
      boolean inside = false;
      for (GeneratedStructure structure : FirstVisits.structuresAround(at)) {
        if (seen.contains(structure.structure()) || note(p, seen, structure.structure())) {
          inside = true;
          break;
        }
      }
      inFreshStructure.put(p.uuid(), inside);
    }
  }

  /** Whether the player stands in a place noted as new, with Trailblazer (or a fusing upgrade) learned. */
  private boolean unmapped(PlayerRef p) {
    if (KineticsKit.learned(DiscoveryTrailblazer.ID, p) <= 0) {
      return false;
    }
    Set<Id> seen = fresh.get(p.uuid());
    Loc at = p.location();
    Id biome = at.world().blockAt(at).biome();
    return (seen != null && biome != null && seen.contains(biome)) || Boolean.TRUE.equals(inFreshStructure.get(p.uuid()));
  }

  private static boolean note(PlayerRef p, Set<Id> seen, Id place) {
    if (DiscoveryTrailblazer.logged(p, place)) {
      return false;
    }
    seen.add(place);
    return true;
  }

  /** Drops the built speed and its modifier. */
  private void drop(PlayerRef p) {
    hauls.remove(p.uuid());
    AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED);
  }

  /** Dust of the ground under the heels, trailing longer as the speed builds. */
  private void trail(PlayerRef p, PlayerMoveEvent e, double share) {
    BlockRef ground = KineticsKit.ground(p);
    Vec3 travel = e.to().position().subtract(e.from().position()).withY(0D);
    int count = 2 + (int) Math.round(share * getConfig().trailParticles);
    cue(p, new FxCue(CUE, KineticsKit.args(this).id("block", ground.type()).number("share", share)
            .vector("direction", travel).build()), FxPriority.TRAIL, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(ground.state()), count, -travel.x() * 2D, 0.05D,
            -travel.z() * 2D, 0.2D + share * 0.3D, 0.05D));
  }

  private record Haul(double built, double applied, long lastTick) {
  }

  @ConfigDescription("Out of combat a held Surface Skate keeps building speed; new biomes and structures build it twice as fast; any fight resets it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Top extra movement speed at levels 1, 2 and 3, as a share.", impact = "Higher values make long trips faster.")
    double[] capByLevel = {0.6D, 0.9D, 1.2D};
    @ConfigDoc(value = "Extra speed gained each second of skating, as a share.", impact = "Higher values reach top speed sooner.")
    double buildPerSecond = 0.1D;
    @ConfigDoc(value = "How much faster the speed builds in a biome or structure Trailblazer had not logged.", impact = "Higher values reward fresh ground more.")
    double newBiomeFactor = 2D;
    @ConfigDoc(value = "A hit dealt or taken, or a hostile mob taking aim, within this time stops the build, in milliseconds.", impact = "Higher values keep the speed off longer after a fight.")
    long combatWindowMillis = 5_000L;
    @ConfigDoc(value = "Most ticks counted between two moves.", impact = "Higher values let speed build across lag spikes.")
    long maxStepTicks = 10L;
    @ConfigDoc(value = "Change in built speed before the modifier is updated, as a share.", impact = "Lower values update the speed more smoothly at more cost.")
    double applyStep = 0.02D;
    @ConfigDoc(value = "Ticks between two dust trails.", impact = "Lower values draw the trail more often.")
    int cueTicks = 5;
    @ConfigDoc(value = "Extra dust kicked up at top speed in the plain view.", impact = "Higher values draw a thicker trail.")
    int trailParticles = 6;
    @ConfigDoc(value = "Ticks between checks for a structure not yet logged.", impact = "Lower values notice structures sooner at more cost.")
    int structureCheckTicks = 20;
  }
}
