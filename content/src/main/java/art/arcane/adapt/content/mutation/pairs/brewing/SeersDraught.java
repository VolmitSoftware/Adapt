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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.content.adaptation.discovery.GeneratedStructureSearch;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Brewing leading Discovery, first ability: for the whole length of a Night Vision potion you brewed and drank, every
 * container that still holds its generated loot, every spawner, trial spawner and vault, and every suspicious block
 * with a relic left in it is outlined through walls for you alone, and the nearest generated structure is named on
 * your action bar with its distance and direction.
 */
public final class SeersDraught extends PairAbility<SeersDraught.Config> {
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Set<String> CONTAINERS = Set.of("chest", "trapped_chest", "barrel", "decorated_pot");
  private static final Set<String> SPAWNERS = Set.of("spawner", "trial_spawner", "vault");
  private static final Set<String> RELICS = Set.of("suspicious_sand", "suspicious_gravel");
  private static final String[] DIRECTIONS = {"north", "north_east", "east", "south_east", "south", "south_west", "west",
      "north_west"};
  private final Map<UUID, Sight> sights = new ConcurrentHashMap<>();
  private final Map<ChunkKey, List<Candidate>> candidates = new ConcurrentHashMap<>();
  private final Map<ChunkKey, Lookup> structures = new ConcurrentHashMap<>();

  public SeersDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lootRangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().structureRangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player) && nightVisionTicks(e) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    forgetBlock(e.location());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      forgetBlock(e.block().location());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    ChunkKey key = new ChunkKey(e.world().uid(), e.chunk().x(), e.chunk().z());
    candidates.remove(key);
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      structures.keySet().removeIf((ChunkKey cached) -> cached.sameChunk(key));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID viewer : List.copyOf(sights.keySet())) {
      end(viewer);
    }
    candidates.clear();
    structures.clear();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    int ticks = e == null ? 0 : nightVisionTicks(e);
    if (ticks <= 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    end(player.uuid());
    int level = use.level();
    Sight sight = new Sight(level, AdaptApi.clock().tick() + ticks);
    sights.put(player.uuid(), sight);
    // The potion gives its effect only after this event.
    sight.task = AdaptApi.scheduler().repeatEntity(player, () -> refresh(player, sight), 1L,
        getConfig().refreshTicks, () -> sights.remove(player.uuid(), sight));
    HudStatus.duration(player.uuid(), this, AdaptApi.clock().millis(), ticks * 50L);
    Rgb color = BrewFx.color(e.item());
    cue(player, new FxCue(BrewingDeclarations.Cues.SEERS_DRAUGHT, FxArgs.builder().color("color", color)
            .number("range", byLevel(getConfig().lootRangeByLevel, level)).number("yaw", 0D).flag("named", false).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.DUST, 1.2D, 14, 0.1D, new ParticleData.Dust(color, 0.8F))
            .ring(Particles.DUST, 0.7D, 8, 0.1D, new ParticleData.Dust(SkillMaterial.DISCOVERY_BRASS, 0.7F)));
    return Outcome.QUIET;
  }

  private static int nightVisionTicks(PlayerItemConsumeEvent e) {
    int ticks = 0;
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (NIGHT_VISION.equals(effect.type()) && !effect.isInfinite()) {
        ticks = Math.max(ticks, effect.durationTicks());
      }
    }
    return ticks;
  }

  private void end(UUID viewer) {
    Sight sight = sights.remove(viewer);
    if (sight != null && sight.task != null) {
      sight.task.cancel();
    }
    MarkViews.clearViewer(getId().toString(), viewer);
  }

  private void refresh(PlayerRef player, Sight sight) {
    if (!player.isOnline() || AdaptApi.clock().tick() >= sight.until || player.effect(NIGHT_VISION) == null
        || getActiveLevel(player) <= 0) {
      end(player.uuid());
      return;
    }
    outline(player, byLevel(getConfig().lootRangeByLevel, sight.level));
    sense(player, sight);
  }

  /** Outlines the nearest unlooted containers, spawners and relics in range, up to the marker cap. */
  private void outline(PlayerRef player, double range) {
    Loc at = player.location();
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    LootPort loot = LootPort.current();
    int reach = (int) Math.ceil(range / 16D);
    double rangeSquared = range * range;
    List<Candidate> seen = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        int cx = at.chunkX() + dx;
        int cz = at.chunkZ() + dz;
        if (!world.isChunkLoaded(cx, cz)) {
          continue;
        }
        List<Candidate> chunk = candidates.computeIfAbsent(new ChunkKey(world.uid(), cx, cz),
            (ChunkKey key) -> scan(world, cx, cz, loot));
        for (Candidate candidate : chunk) {
          if (candidate.at().distanceSquared(at) <= rangeSquared) {
            seen.add(candidate);
          }
        }
      }
    }
    seen.sort(Comparator.comparingDouble((Candidate candidate) -> candidate.at().distanceSquared(at)));
    int shown = 0;
    int ticks = getConfig().refreshTicks + getConfig().outlineOverlapTicks;
    for (Candidate candidate : seen) {
      if (shown >= getConfig().maxMarkers) {
        return;
      }
      BlockRef block = world.blockAt(candidate.at());
      if (!candidate.type().equals(block.type()) || (candidate.kind() != Kind.SPAWNER && loot.lootTable(block) == null)) {
        forgetBlock(candidate.at());
        continue;
      }
      if (!reachable(player, candidate)) {
        continue;
      }
      if (MarkViews.block(getId().toString(), key(candidate.at()), player, block.location(), block.state(),
          color(candidate.kind()), ticks)) {
        shown++;
      }
    }
  }

  /** One block-entity read of a chunk: the containers still holding a loot table, spawners, vaults and unbrushed relics. */
  private static List<Candidate> scan(WorldRef world, int cx, int cz, LootPort loot) {
    List<Candidate> found = new ArrayList<>();
    for (BlockRef block : world.blockEntities(cx, cz)) {
      Kind kind = kind(block.type());
      if (kind == null || (kind != Kind.SPAWNER && (!loot.available() || loot.lootTable(block) == null))) {
        continue;
      }
      found.add(new Candidate(new Loc(world, block.x(), block.y(), block.z()), block.type(), kind));
    }
    return new CopyOnWriteArrayList<>(found);
  }

  private static @Nullable Kind kind(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    if (CONTAINERS.contains(type.path())) {
      return Kind.CONTAINER;
    }
    if (SPAWNERS.contains(type.path())) {
      return Kind.SPAWNER;
    }
    return RELICS.contains(type.path()) ? Kind.RELIC : null;
  }

  private boolean reachable(PlayerRef player, Candidate candidate) {
    return candidate.kind() == Kind.CONTAINER ? canAccessChest(player, candidate.at()) : canInteract(player, candidate.at());
  }

  private static Rgb color(Kind kind) {
    return switch (kind) {
      case CONTAINER -> SkillMaterial.DISCOVERY_BRASS;
      case SPAWNER -> SkillMaterial.HUNTER_BLOOD;
      case RELIC -> SkillMaterial.CHRONOS_SAND;
    };
  }

  private void forgetBlock(Loc at) {
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    List<Candidate> chunk = candidates.get(new ChunkKey(world.uid(), at.chunkX(), at.chunkZ()));
    if (chunk != null) {
      chunk.removeIf((Candidate candidate) -> candidate.at().blockX() == at.blockX()
          && candidate.at().blockY() == at.blockY() && candidate.at().blockZ() == at.blockZ());
    }
    String key = key(at);
    for (UUID viewer : sights.keySet()) {
      MarkViews.clearViewerKey(getId().toString(), key, viewer);
    }
  }

  private static String key(Loc at) {
    return "loot-" + at.blockX() + "," + at.blockY() + "," + at.blockZ();
  }

  /** Names the nearest structure; a new search runs at most once per interval for each chunk, so standing still costs nothing. */
  private void sense(PlayerRef player, Sight sight) {
    Loc at = player.location();
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    int range = (int) byLevel(getConfig().structureRangeByLevel, sight.level);
    long now = AdaptApi.clock().millis();
    boolean moved = sight.lookedFrom == null || !world.equals(sight.lookedFrom.world())
        || sight.lookedFrom.distanceSquared(at) >= getConfig().lookupMoveBlocks * getConfig().lookupMoveBlocks;
    ChunkKey chunk = new ChunkKey(world.uid(), at.chunkX(), at.chunkZ(), range);
    Lookup cached = structures.get(chunk);
    if (cached != null && now - cached.atMillis() < getConfig().lookupMillis) {
      sight.nearest = cached.nearest();
    } else if (!sight.searching && (moved || now - sight.lookedAtMillis >= getConfig().lookupMillis)) {
      sight.searching = true;
      sight.lookedFrom = at;
      sight.lookedAtMillis = now;
      GeneratedStructureSearch.near(player, range, (List<GeneratedStructure> found) -> {
        sight.searching = false;
        GeneratedStructure nearest = found.isEmpty() ? null : found.getFirst();
        structures.put(chunk, new Lookup(nearest, AdaptApi.clock().millis()));
        sight.nearest = nearest;
        name(player, sight);
      });
      return;
    }
    name(player, sight);
  }

  private void name(PlayerRef player, Sight sight) {
    GeneratedStructure nearest = sight.nearest;
    if (nearest == null || !player.isOnline() || !sights.containsKey(player.uuid())) {
      return;
    }
    Box box = nearest.bounds();
    Loc at = player.location();
    double dx = (box.minX() + box.maxX()) / 2D - at.x();
    double dz = (box.minZ() + box.maxZ()) / 2D - at.z();
    double distance = Math.sqrt(dx * dx + dz * dz);
    double yaw = Math.toDegrees(Math.atan2(-dx, dz));
    String key = PairMessages.signatureKey(getSlot());
    String direction = Text.key(key + "." + DIRECTIONS[Math.floorMod((int) Math.round(compass(dx, dz) / 45D), 8)]).resolve(player);
    HudStatus.show(player, this, Text.key(key + ".found")
        .with("structure", Format.capitalizeWords(nearest.structure().path().replace('_', ' ')))
        .with("distance", Format.f(distance, 0)).with("direction", direction));
    if (nearest.structure().equals(sight.named)) {
      return;
    }
    sight.named = nearest.structure();
    cue(player, new FxCue(BrewingDeclarations.Cues.SEERS_DRAUGHT, FxArgs.builder().color("color", SkillMaterial.BREWING_GLASS)
            .number("range", distance).number("yaw", yaw).flag("named", true).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.35F, 1.3F));
  }

  /** Compass bearing of a flat offset, clockwise from north, 0 to 360. */
  static double compass(double dx, double dz) {
    return Math.floorMod((long) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) * 1000D), 360_000L) / 1000D;
  }

  private enum Kind {
    CONTAINER,
    SPAWNER,
    RELIC
  }

  private record Candidate(Loc at, Id type, Kind kind) {
  }

  private record ChunkKey(UUID world, int x, int z, int range) {
    ChunkKey(UUID world, int x, int z) {
      this(world, x, z, 0);
    }

    boolean sameChunk(ChunkKey other) {
      return world.equals(other.world) && x == other.x && z == other.z;
    }
  }

  private record Lookup(@Nullable GeneratedStructure nearest, long atMillis) {
  }

  private static final class Sight {
    private final int level;
    private final long until;
    private TaskHandle task;
    private volatile Loc lookedFrom;
    private volatile long lookedAtMillis;
    private volatile boolean searching;
    private volatile GeneratedStructure nearest;
    private volatile Id named;

    private Sight(int level, long until) {
      this.level = level;
      this.until = until;
    }
  }

  @ConfigDescription("Your Night Vision brew outlines unlooted chests, spawners, vaults and relics through walls and names the nearest structure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far unlooted containers, spawners, vaults and relics are outlined at levels 1, 2 and 3, in blocks.", impact = "Higher values show loot farther away.")
    double[] lootRangeByLevel = {24D, 32D, 48D};
    @ConfigDoc(value = "How far the nearest generated structure is found at levels 1, 2 and 3, in blocks.", impact = "Higher values name structures farther away.")
    double[] structureRangeByLevel = {64D, 96D, 128D};
    @ConfigDoc(value = "How often the outlines refresh while the Night Vision runs, in ticks.", impact = "Lower values follow you more closely and cost more.")
    int refreshTicks = 60;
    @ConfigDoc(value = "Extra ticks each outline stays past the next refresh, so outlines never blink.", impact = "Higher values let opened chests linger a little longer.")
    int outlineOverlapTicks = 10;
    @ConfigDoc(value = "Most outlines shown at once.", impact = "Higher values show more of a crowded area and cost more.")
    int maxMarkers = 64;
    @ConfigDoc(value = "Shortest time between two structure searches from the same spot, in milliseconds.", impact = "Lower values update the name sooner and cost more.")
    long lookupMillis = 60_000L;
    @ConfigDoc(value = "How far you must move before a new structure search runs early, in blocks.", impact = "Lower values update the name sooner while travelling.")
    double lookupMoveBlocks = 64D;
  }
}
