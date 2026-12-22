package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.fx.AuraBeam;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.FurnaceRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Accelerate's aura: on every pulse, random block columns around each learner are sampled, and crops grow a stage while
 * running furnaces and brewing stands skip ahead.
 */
public final class ChronosAura {
  private static final Rgb AURA_COLOR = new Rgb(230, 210, 150);
  public static final int HARD_MAX_PLAYERS_PER_PASS = 512;
  public static final int HARD_MAX_SAMPLES_PER_PASS = 8192;
  private static final int MAX_CATCH_UP_PULSES = 4;
  private static final double STATION_FACTOR = 4D;

  private final Adaptation<?> owner;
  private final Tuning tuning;
  private final Map<UUID, Long> nextPulseAt;
  private final AuraBeam beam;
  private int playerCursor;

  /** How strong the owner's aura is. {@code accelerated} runs on the player's thread after a pulse changed blocks. */
  public interface Tuning {
    long pulseIntervalMillis();

    int maxPlayersPerPass();

    int maxSamplesPerPass();

    int samples(int level);

    double radius(int level);

    /** The player's own scale on the sampled radius. */
    double radiusScale(PlayerRef player);

    double growChance(int level);

    double cookBoost(int level);

    boolean crops(PlayerRef player);

    boolean furnaces(PlayerRef player);

    boolean brewing(PlayerRef player);

    void accelerated(PlayerRef player, int count);

    /** Ticks each pulse ages the baby animals round the player by; 0 leaves them be. */
    default int babyAgeTicks(PlayerRef player) {
      return 0;
    }

    /** Most baby animals one pulse ages. */
    default int maxBabiesPerPulse() {
      return 0;
    }

    /** The tick factor a sped-up block runs at for one pulse, where blocks tick for real. */
    default double realFactor(int level) {
      return 2D + 0.5D * Math.max(0, level - 1);
    }
  }

  /** {@code nextPulseAt} comes from the owner's player state. */
  public ChronosAura(Adaptation<?> owner, Tuning tuning, Map<UUID, Long> nextPulseAt) {
    this.owner = owner;
    this.beam = new AuraBeam(owner, AURA_COLOR, 2500L);
    this.tuning = tuning;
    this.nextPulseAt = nextPulseAt;
  }

  public void forget(UUID id) {
    nextPulseAt.remove(id);
  }

  public void tick() {
    long now = System.currentTimeMillis();
    List<PlayerProfile> candidates = owner.learnedCandidates(now);
    ChronosWorkBudget.Batch batch = ChronosWorkBudget.batch(
        candidates.size(), playerCursor, tuning.maxPlayersPerPass(), HARD_MAX_PLAYERS_PER_PASS);
    AtomicInteger sampleBudget = new AtomicInteger(
        ChronosWorkBudget.bounded(tuning.maxSamplesPerPass(), 1, HARD_MAX_SAMPLES_PER_PASS));
    for (int i = 0; i < batch.count(); i++) {
      PlayerProfile adaptPlayer = candidates.get((batch.start() + i) % candidates.size());
      PlayerRef player = adaptPlayer.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> prepareAcceleration(player, now, sampleBudget));
      }
    }
    playerCursor = batch.nextCursor();
  }

  private void prepareAcceleration(PlayerRef player, long now, AtomicInteger sampleBudget) {
    if (!player.isOnline()) {
      return;
    }

    UUID playerId = player.uuid();
    int level = owner.getActiveLevel(player);
    if (level <= 0) {
      nextPulseAt.remove(playerId);
      return;
    }

    beam.hold(player, tuning.radius(level) * tuning.radiusScale(player));
    long interval = Math.max(1L, tuning.pulseIntervalMillis());
    ChronosWorkBudget.Pulse pulse = ChronosWorkBudget.pulse(
        now, nextPulseAt.get(playerId), interval, MAX_CATCH_UP_PULSES);
    nextPulseAt.put(playerId, pulse.nextAt());
    if (pulse.count() <= 0) {
      return;
    }
    ageBabies(player, level, pulse.count());

    int requested = Math.max(1, tuning.samples(level)) * pulse.count();
    int granted = claimSamples(sampleBudget, requested);
    if (granted <= 0) {
      return;
    }

    Loc center = player.location();
    WorldRef world = center.world();
    if (world == null) {
      return;
    }

    AccelerationBatch acceleration = new AccelerationBatch(player, granted);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int radius = Math.max(1, (int) Math.round(tuning.radius(level) * tuning.radiusScale(player)));
    int feet = center.blockY();
    for (int i = 0; i < granted; i++) {
      int x = center.blockX() + random.nextInt(-radius, radius + 1);
      int y = feet + random.nextInt(-2, 3);
      int z = center.blockZ() + random.nextInt(-radius, radius + 1);
      Loc target = new Loc(world, x, y, z);
      if (!AdaptApi.scheduler().runAt(target, () -> acceleration.complete(accelerateColumn(player, target, feet, level)))) {
        acceleration.complete(false);
      }
    }
  }

  /** Ages the baby animals round {@code player} toward adulthood, as a bottle does, for {@code pulses} pulses. */
  private void ageBabies(PlayerRef player, int level, int pulses) {
    int ticks = tuning.babyAgeTicks(player) * pulses;
    int left = tuning.maxBabiesPerPulse();
    if (ticks <= 0 || left <= 0) {
      return;
    }
    Loc center = player.location();
    double radius = tuning.radius(level) * tuning.radiusScale(player);
    AnimalOps animals = AdaptApi.platform().host().animals();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, 2D, radius)) {
      if (left <= 0) {
        break;
      }
      if (!entity.has(EntityTrait.ANIMAL) || owner.getActiveInteractLevel(player, entity.location()) <= 0) {
        continue;
      }
      left--;
      AdaptApi.scheduler().runEntity(entity, () -> {
        int age = animals.age(entity);
        if (!entity.isValid() || age >= 0) {
          return;
        }
        animals.setAge(entity, Math.min(0, age + ticks));
        Loc at = entity.location();
        ChronosAccelerate.cropFx(owner, at.world(), at.blockX(), at.blockY(), at.blockZ(), player);
      });
    }
  }

  /**
   * One sampled column of the aura, from two blocks above the player's feet to two below: the highest crop or station
   * in it is sped up, a crop by one stage on every server. Where blocks tick for real, a column without either runs
   * the sampled block fast instead.
   */
  private boolean accelerateColumn(PlayerRef player, Loc sampled, int feet, int level) {
    WorldRef world = sampled.world();
    if (world == null) {
      return false;
    }

    int chunkX = sampled.blockX() >> 4;
    int chunkZ = sampled.blockZ() >> 4;
    if (!AdaptApi.scheduler().owns(world, chunkX, chunkZ) || !world.isChunkLoaded(chunkX, chunkZ)) {
      return false;
    }

    for (int y = feet + 2; y >= feet - 2; y--) {
      BlockRef block = world.blockAt(sampled.blockX(), y, sampled.blockZ());
      Id type = block.type();
      if (ChronosAccelerate.FURNACE_TYPES.contains(type) || ChronosAccelerate.BREWING_STAND.equals(type)) {
        return accelerateBlock(player, block, level);
      }
      if (growable(block)) {
        return tuning.crops(player) && ThreadLocalRandom.current().nextDouble() < tuning.growChance(level)
            && advanceCrop(owner, player, block);
      }
    }
    return TimePort.current().blocksAvailable() && accelerateBlock(player, world.blockAt(sampled), level);
  }

  private boolean accelerateBlock(PlayerRef player, BlockRef block, int level) {
    Id type = block.type();
    if (block.isAir()) {
      return false;
    }
    if (TimePort.current().blocksAvailable()) {
      return accelerateReal(player, block, type, level);
    }

    WorldRef world = block.world();
    if (ChronosAccelerate.FURNACE_TYPES.contains(type)) {
      if (tuning.furnaces(player)) {
        FurnaceRef furnace = block.furnace().orElse(null);
        if (furnace != null
            && advanceFurnace(owner, player, block, furnace, (int) Math.round(furnace.cookTimeTotal() * tuning.cookBoost(level)))) {
          ChronosAccelerate.stationFx(owner, world, block.x(), block.y(), block.z(), true, player);
          return true;
        }
      }
      return false;
    }

    if (ChronosAccelerate.BREWING_STAND.equals(type) && tuning.brewing(player)) {
      BrewingStandRef stand = block.brewingStand().orElse(null);
      if (stand != null && advanceBrewingStand(owner, player, block, stand, (int) Math.round(400D * tuning.cookBoost(level)))) {
        ChronosAccelerate.stationFx(owner, world, block.x(), block.y(), block.z(), false, player);
        return true;
      }
    }
    return false;
  }

  /**
   * The aura where blocks tick for real: a sampled block entity or random-ticking block runs extra ticks for one pulse,
   * so furnace arrows and brewing bubbles visibly run fast instead of jumping ahead. Only a station doing work counts:
   * a cooking furnace or a running brew.
   */
  private boolean accelerateReal(PlayerRef player, BlockRef block, Id type, int level) {
    boolean station = ChronosAccelerate.FURNACE_TYPES.contains(type) || ChronosAccelerate.BREWING_STAND.equals(type);
    if (ChronosAccelerate.FURNACE_TYPES.contains(type) && !tuning.furnaces(player)
        || ChronosAccelerate.BREWING_STAND.equals(type) && !tuning.brewing(player)
        || !station && !tuning.crops(player)
        || !owner.canInteract(player, block.location())) {
      return false;
    }
    TimePort time = TimePort.current();
    int ticks = (int) Math.max(1L, tuning.pulseIntervalMillis() / 50L);
    boolean working = ChronosAccelerate.FURNACE_TYPES.contains(type)
        ? block.furnace().map(ChronosAura::cooking).orElse(false)
        : ChronosAccelerate.BREWING_STAND.equals(type)
        && block.brewingStand().map((BrewingStandRef stand) -> stand.brewingTime() > 0).orElse(false);
    if (time.exempt(block) || !time.accelerate(block, Math.max(1D, tuning.realFactor(level)), ticks)) {
      return false;
    }
    Loc at = block.location().add(0.5D, 1.0D, 0.5D);
    ChronosCues.play(owner, at, ChronosCues.AURA, FxArgs.builder().integer("ticks", ticks).build(), player,
        (FxEmitter fallback) -> fallback.particle(Particles.WAX_ON, 1, 0D, 0D, 0D, 0.2D, 0D));
    return working;
  }

  /** A furnace burning fuel with an item part way through its smelt. */
  private static boolean cooking(FurnaceRef furnace) {
    ItemRef smelting = furnace.smelting();
    return furnace.burnTime() > 0 && smelting != null && !smelting.isEmpty() && !smelting.type().isAir()
        && furnace.cookTimeTotal() > 0 && furnace.cookTime() < furnace.cookTimeTotal();
  }

  private static int claimSamples(AtomicInteger remaining, int requested) {
    int observed = remaining.get();
    while (observed > 0) {
      int claimed = Math.min(observed, requested);
      if (remaining.compareAndSet(observed, observed - claimed)) {
        return claimed;
      }
      observed = remaining.get();
    }
    return 0;
  }

  /** An ageable crop below its last stage and not on the growth blacklist. */
  public static boolean growable(BlockRef block) {
    BlockStateRef data = block.state();
    int age = data.age();
    return !block.isAir() && !AdaptApi.settings().isGrowthBlacklisted(block.type()) && age >= 0 && age < data.maxAge();
  }

  /** Grows a crop one stage when the player may change it there, recorded like bone meal; plays the crop effect. */
  public static boolean advanceCrop(Adaptation<?> owner, PlayerRef player, BlockRef block) {
    if (!growable(block)
        || !canAccelerateTarget(owner, player, block, false)
        || !owner.canBlockPlace(player, block.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    BlockStateRef data = block.state();
    block.setState(data.with("age", String.valueOf(data.age() + 1)), true);
    XpProvenance.recordBonemeal(block);
    ChronosAccelerate.cropFx(owner, block.world(), block.x(), block.y(), block.z(), player);
    return true;
  }

  /**
   * Where blocks tick for real, a jump of {@code ticks} becomes the same number of extra ticks spread over a short run
   * at {@value #STATION_FACTOR}x, so the arrow and flame advance smoothly instead of skipping ahead.
   */
  private static boolean runExtraTicks(BlockRef block, int ticks) {
    TimePort time = TimePort.current();
    int run = Math.max(1, (int) Math.ceil(ticks / (STATION_FACTOR - 1D)));
    return !time.exempt(block) && time.accelerate(block, STATION_FACTOR, run);
  }

  /** Moves a burning furnace's current smelt {@code ticks} ahead, never finishing it outright. */
  public static boolean advanceFurnace(Adaptation<?> owner, PlayerRef player, BlockRef block, FurnaceRef furnace, int ticks) {
    if (!cooking(furnace)) {
      return false;
    }
    int total = furnace.cookTimeTotal();
    int current = furnace.cookTime();
    if (current >= total - 1 || ticks <= 0) {
      return false;
    }
    if (TimePort.current().blocksAvailable()) {
      return canAccelerateTarget(owner, player, block, true) && runExtraTicks(block, ticks);
    }
    if (!canAccelerateTarget(owner, player, block, true)) {
      return false;
    }
    furnace.setCookTime((short) Math.min(total - 1, current + ticks));
    return true;
  }

  /** Moves a running brew {@code ticks} ahead, never finishing it outright. */
  public static boolean advanceBrewingStand(Adaptation<?> owner, PlayerRef player, BlockRef block, BrewingStandRef stand,
                                            int ticks) {
    int brewingTime = stand.brewingTime();
    if (brewingTime <= 1 || ticks <= 0) {
      return false;
    }
    if (!canAccelerateTarget(owner, player, block, true)) {
      return false;
    }
    if (TimePort.current().blocksAvailable()) {
      return runExtraTicks(block, ticks);
    }
    stand.setBrewingTime(Math.max(1, brewingTime - ticks));
    return true;
  }

  private static boolean canAccelerateTarget(Adaptation<?> owner, PlayerRef player, BlockRef block, boolean container) {
    if (!AdaptApi.scheduler().owns(player)
        || !AdaptApi.scheduler().owns(block.location())
        || !player.isOnline()
        || !owner.canInteract(player, block.location())
        || (container && !owner.canAccessChest(player, block.location()))) {
      return false;
    }
    try {
      return ProtectionProbes.attemptBlockUse(player, block);
    } catch (Throwable error) {
      AdaptApi.log().error("Chronos Accelerate could not verify target access for " + player.uuid() + ".", null);
      AdaptApi.log().error("ChronosAura failed", error);
      return false;
    }
  }

  private final class AccelerationBatch {
    private final PlayerRef player;
    private final AtomicInteger remaining;
    private final AtomicInteger accelerated;
    private final AtomicBoolean finalized;

    private AccelerationBatch(PlayerRef player, int samples) {
      this.player = player;
      remaining = new AtomicInteger(samples);
      accelerated = new AtomicInteger();
      finalized = new AtomicBoolean(false);
    }

    private void complete(boolean changed) {
      if (changed) {
        accelerated.incrementAndGet();
      }
      if (remaining.decrementAndGet() != 0 || !finalized.compareAndSet(false, true)) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, this::finish);
    }

    private void finish() {
      int count = accelerated.get();
      if (!player.isOnline() || count <= 0) {
        return;
      }
      tuning.accelerated(player, count);
    }
  }
}
