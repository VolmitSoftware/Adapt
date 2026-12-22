package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Herbalism, second ability: a Healing or Regeneration splash you brewed ripens the crops it bursts
 * over, and a lingering one keeps them growing under its cloud. Each crop spot grows once per stamp window, and every
 * crop it grows is stamped as bone-mealed so its harvest pays no XP.
 */
public final class TonicRain extends PairAbility<TonicRain.Config> {
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private static final int WAVE_PARTICLES = 24;
  private final Map<Chunk, Map<Long, Stamp>> stamps = new ConcurrentHashMap<>();
  private final Map<UUID, TaskHandle> pulses = new ConcurrentHashMap<>();

  public TonicRain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
  }

  @Override
  public void unregister() {
    for (TaskHandle pulse : List.copyOf(pulses.values())) {
      pulse.cancel();
    }
    pulses.clear();
    stamps.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().stagesByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), TONICS)) {
      fire(thrower, null, e.potion().location(), false, new Rain(e.potion().location(), null));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(Brews.effects(e.item()), TONICS)) {
      fire(thrower, null, e.cloud().location(), false, new Rain(e.cloud().location(), e.cloud()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    TaskHandle pulse = pulses.remove(e.player().uuid());
    if (pulse != null) {
      pulse.cancel();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Rain rain = context(Rain.class);
    if (rain == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    prune();
    UUID throwId = UUID.randomUUID();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int grown = grow(player, rain.at(), radius, byLevel(getConfig().stagesByLevel, level), throwId);
    if (grown == 0) {
      return Outcome.MISSED;
    }
    addStat(player, "brewing.tonic-rain.crops", grown);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    wave(player, rain.at(), radius);
    if (rain.cloud() != null) {
      follow(player, rain.cloud(), throwId);
    }
    return Outcome.QUIET;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Grows every eligible crop within {@code radius} over three layers, 64 to a tick; returns how many were queued. */
  private int grow(PlayerRef player, Loc at, double radius, int stages, UUID throwId) {
    Config c = getConfig();
    WorldRef world = at.world();
    int reach = (int) Math.ceil(radius);
    List<BlockRef> crops = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        if (dx * dx + dz * dz > radius * radius) {
          continue;
        }
        for (int dy = -(c.layers / 2); dy <= c.layers / 2; dy++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (ripening(block) && open(block, throwId)) {
            crops.add(block);
          }
        }
      }
    }
    crops.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    for (int index = 0; index < crops.size(); index++) {
      BlockRef crop = crops.get(index);
      int batch = index / c.cropsPerTick;
      if (batch == 0) {
        advance(player, crop, stages, throwId, index < WAVE_PARTICLES);
      } else {
        AdaptApi.scheduler().runAt(crop.location(), () -> advance(player, crop, stages, throwId, false), batch);
      }
    }
    return crops.size();
  }

  private void advance(PlayerRef player, BlockRef crop, int stages, UUID throwId, boolean show) {
    BlockStateRef state = crop.state();
    if (!ripening(crop) || !HerbalismGrowthPulses.mayGrow(this, player, crop)) {
      return;
    }
    if (!HerbalismFidelity.grow(crop, stages)) {
      int age = Math.min(state.maxAge(), state.age() + stages);
      crop.setState(state.with("age", Integer.toString(age)), true);
    }
    XpProvenance.recordBonemeal(crop);
    stamps.computeIfAbsent(Chunk.of(crop), (Chunk ignored) -> new ConcurrentHashMap<>())
        .put(crop.pos().asLong(), new Stamp(AdaptApi.clock().tick(), throwId));
    if (show) {
      fx(crop.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
          .particle(Particles.HAPPY_VILLAGER, 2, 0.3D, 0.3D, 0.3D, 0D, 0D);
    }
  }

  /** Keeps a lingering cloud growing the crops under it one stage at a time until it fades. */
  private void follow(PlayerRef player, EntityRef cloud, UUID throwId) {
    Config c = getConfig();
    CloudPort port = CloudPort.current();
    int life = port.durationTicks(cloud) > 0 ? port.durationTicks(cloud) : c.cloudLifeTicks;
    long until = AdaptApi.clock().tick() + life;
    TaskHandle old = pulses.put(cloud.uuid(), AdaptApi.scheduler().repeatAt(cloud.location(), () -> {
      if (AdaptApi.clock().tick() >= until || !cloud.isValid() || !player.isOnline() || getActiveLevel(player) <= 0) {
        stop(cloud.uuid());
        return;
      }
      double radius = Math.max(1D, port.radius(cloud) > 0D ? port.radius(cloud) : c.cloudRadius);
      Loc at = cloud.location();
      if (grow(player, at, radius, c.pulseStages, throwId) > 0) {
        wave(player, at, radius);
      }
    }, c.pulseTicks, c.pulseTicks));
    if (old != null) {
      old.cancel();
    }
  }

  private void stop(UUID cloud) {
    TaskHandle pulse = pulses.remove(cloud);
    if (pulse != null) {
      pulse.cancel();
    }
  }

  private void wave(PlayerRef player, Loc at, double radius) {
    cue(at, new FxCue(BrewingDeclarations.Cues.GROWTH_PULSE, FxArgs.builder().number("radius", radius).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.HAPPY_VILLAGER, 12, radius * 0.5D, 0.3D, radius * 0.5D, 0D, 0D)
            .sound(Id.minecraft("item.bone_meal.use"), 0.6F, 1.0F));
  }

  /** Whether {@code block} is a crop that still has stages to grow. */
  private static boolean ripening(BlockRef block) {
    BlockStateRef state = block.state();
    return HerbalismGrowables.isCrop(block.type()) && HerbalismGrowables.ageIsRipeness(block.type()) && state.age() >= 0
        && state.age() < state.maxAge();
  }

  /** Whether this throw may grow the spot: no stamp, an old one, or one this same throw left. */
  private boolean open(BlockRef block, UUID throwId) {
    Map<Long, Stamp> chunk = stamps.get(Chunk.of(block));
    Stamp stamp = chunk == null ? null : chunk.get(block.pos().asLong());
    return stamp == null || stamp.throwId().equals(throwId)
        || stamp.at() + getConfig().spotLockTicks <= AdaptApi.clock().tick();
  }

  private void prune() {
    long limit = AdaptApi.clock().tick() - getConfig().spotLockTicks;
    for (Map.Entry<Chunk, Map<Long, Stamp>> chunk : stamps.entrySet()) {
      chunk.getValue().values().removeIf((Stamp stamp) -> stamp.at() < limit);
      if (chunk.getValue().isEmpty()) {
        stamps.remove(chunk.getKey(), chunk.getValue());
      }
    }
  }

  private record Rain(Loc at, EntityRef cloud) {
  }

  private record Chunk(Id world, int x, int z) {
    static Chunk of(BlockRef block) {
      return new Chunk(block.world().key(), block.x() >> 4, block.z() >> 4);
    }
  }

  private record Stamp(long at, UUID throwId) {
  }

  @ConfigDescription("Your Healing or Regeneration splash ripens the crops it bursts over; a lingering cloud keeps them growing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius crops are grown within at levels 1, 2 and 3, in blocks.", impact = "Higher values reach more of a field.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Growth stages each crop gains at levels 1, 2 and 3.", impact = "Higher values ripen crops faster.")
    int[] stagesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Layers grown, centred on the burst.", impact = "Higher values reach crops on terraces above and below.")
    int layers = 3;
    @ConfigDoc(value = "Most crops grown in one tick.", impact = "Higher values finish a big field faster at more cost.")
    int cropsPerTick = 64;
    @ConfigDoc(value = "How long a spot waits before another throw may grow it, in ticks.", impact = "Higher values slow repeated growing of one field.")
    long spotLockTicks = 12_000L;
    @ConfigDoc(value = "Ticks between the growth pulses of a lingering cloud.", impact = "Higher values grow crops under a cloud more slowly.")
    int pulseTicks = 80;
    @ConfigDoc(value = "Stages a lingering cloud grows each pulse.", impact = "Higher values grow crops under a cloud faster.")
    int pulseStages = 1;
    @ConfigDoc(value = "Radius assumed for a cloud that reports none, in blocks.", impact = "Higher values reach more crops under a cloud.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Life assumed for a cloud that reports none, in ticks.", impact = "Higher values keep the pulses going longer.")
    int cloudLifeTicks = 600;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
