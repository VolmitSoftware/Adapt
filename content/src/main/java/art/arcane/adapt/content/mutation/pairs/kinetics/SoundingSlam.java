package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kinetics leading Discovery, first ability: sneak and use a mace on the ground and the echo outlines, for you alone,
 * every unopened generated container, spawner, vault and unbrushed suspicious block in range, and the bounds of the
 * structures it reaches. Never ores, never placed storage: a container shows only while it still holds its loot table.
 */
public final class SoundingSlam extends PairAbility<SoundingSlam.Config> {
  static final Id CUE = Id.adapt("kinetics/sounding_slam");
  private static final Set<Id> SPAWNERS = Set.of(Id.minecraft("spawner"), Id.minecraft("trial_spawner"));
  private static final Set<Id> VAULTS = Set.of(Id.minecraft("vault"));
  private static final Set<Id> SUSPICIOUS = Set.of(Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));
  private static final Id NOTE_BASS = Id.minecraft("block.note_block.basedrum");
  private static final Id SCULK_CLICK = Id.minecraft("block.sculk_sensor.clicking");
  private final Map<ChunkKey, Survey> surveys = new ConcurrentHashMap<>();

  public SoundingSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_shrieker"));
  }

  @Override
  public void unregister() {
    surveys.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().durationTicks * 50D, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || !p.isSneaking()
        || !p.isOnGround() || e.clickedBlock() == null || !ItemKinds.isMace(p.inventory().mainHand())
        || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, KineticsKit.ground(p).center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc center = KineticsKit.ground(p).center();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    cue(center, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).build()), FxPriority.GAMEPLAY,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.KINETICS_AIR, radius * 0.15D, 24, 1.2F)
            .dustRing(SkillMaterial.DISCOVERY_BRASS, radius * 0.3D, 32, 1.0F)
            .sound(NOTE_BASS, 1.0F, 0.5F)
            .sound(SCULK_CLICK, 0.8F, 0.7F));
    sweep(p, center, radius);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Walks the chunks in reach a few per tick, nearest first, outlining what each holds. */
  private void sweep(PlayerRef p, Loc center, double radius) {
    List<int[]> chunks = chunksAround(center, radius);
    AtomicInteger next = new AtomicInteger();
    AtomicInteger shown = new AtomicInteger();
    AtomicInteger structures = new AtomicInteger();
    Set<String> boxed = ConcurrentHashMap.newKeySet();
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      for (int step = 0; step < getConfig().chunksPerTick; step++) {
        int index = next.getAndIncrement();
        if (index >= chunks.size() || !p.isOnline() || !isRuntimeRegistered()) {
          stop(handle);
          return;
        }
        int[] chunk = chunks.get(index);
        Survey survey = survey(center.world(), chunk[0], chunk[1]);
        if (survey == null) {
          continue;
        }
        for (Find find : survey.finds()) {
          if (shown.get() < getConfig().maxShown && show(p, center, radius, find)) {
            shown.incrementAndGet();
          }
        }
        for (GeneratedStructure structure : survey.structures()) {
          if (structures.get() < getConfig().maxStructures && reaches(structure.bounds(), center, radius)
              && boxed.add(structure.structure() + "@" + structure.bounds())) {
            box(p, center.world(), structure.bounds(), structures.getAndIncrement());
          }
        }
      }
    }, 1L, 1L, () -> stop(handle)));
  }

  /** The loaded chunks whose blocks can fall within {@code radius} of {@code center}, nearest first. */
  static List<int[]> chunksAround(Loc center, double radius) {
    int reach = (int) Math.ceil(radius / 16D);
    int cx = center.chunkX();
    int cz = center.chunkZ();
    List<int[]> chunks = new ArrayList<>();
    for (int ring = 0; ring <= reach; ring++) {
      for (int dx = -ring; dx <= ring; dx++) {
        for (int dz = -ring; dz <= ring; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
            chunks.add(new int[]{cx + dx, cz + dz});
          }
        }
      }
    }
    return chunks;
  }

  /** What a loaded chunk holds, read once and kept for the cache time; null when the chunk is not loaded. */
  private Survey survey(WorldRef world, int chunkX, int chunkZ) {
    if (!world.isChunkLoaded(chunkX, chunkZ)) {
      return null;
    }
    long now = AdaptApi.clock().millis();
    ChunkKey key = new ChunkKey(world.name(), chunkX, chunkZ);
    Survey cached = surveys.get(key);
    if (cached != null && now - cached.at() < getConfig().cacheMillis) {
      return cached;
    }
    if (surveys.size() >= getConfig().maxCachedChunks) {
      surveys.values().removeIf((Survey old) -> now - old.at() >= getConfig().cacheMillis);
      if (surveys.size() >= getConfig().maxCachedChunks) {
        surveys.clear();
      }
    }
    LootPort loot = LootPort.current();
    List<Find> finds = new ArrayList<>();
    for (BlockRef block : world.blockEntities(chunkX, chunkZ)) {
      Kind kind = kind(block.type(), loot.lootTable(block) != null);
      if (kind != null) {
        finds.add(new Find(block.x(), block.y(), block.z(), kind));
      }
    }
    Survey survey = new Survey(now, finds, world.structuresAt(chunkX, chunkZ));
    surveys.put(key, survey);
    return survey;
  }

  /**
   * What a block entity counts as: a spawner or vault always, a suspicious block or any other container only while its
   * generated loot table is still set; null for anything else.
   */
  static Kind kind(Id type, boolean lootPending) {
    if (SPAWNERS.contains(type)) {
      return Kind.SPAWNER;
    }
    if (VAULTS.contains(type)) {
      return Kind.VAULT;
    }
    if (!lootPending) {
      return null;
    }
    return SUSPICIOUS.contains(type) ? Kind.SUSPICIOUS : Kind.LOOT;
  }

  /** Outlines one find in range, reading its loot table again so a container opened since the cache drops out. */
  private boolean show(PlayerRef p, Loc center, double radius, Find find) {
    BlockRef block = center.world().blockAt(find.x(), find.y(), find.z());
    if (block.center().distanceSquared(center) > radius * radius) {
      return false;
    }
    if ((find.kind() == Kind.LOOT || find.kind() == Kind.SUSPICIOUS) && LootPort.current().lootTable(block) == null) {
      return false;
    }
    return MarkViews.block(getId().toString(), "find-" + find.x() + ":" + find.y() + ":" + find.z(), p,
        block.location(), block.state(), SkillMaterial.DISCOVERY_BRASS, getConfig().durationTicks);
  }

  static boolean reaches(Box bounds, Loc center, double radius) {
    double dx = Math.max(bounds.minX() - center.x(), Math.max(0D, center.x() - bounds.maxX()));
    double dy = Math.max(bounds.minY() - center.y(), Math.max(0D, center.y() - bounds.maxY()));
    double dz = Math.max(bounds.minZ() - center.z(), Math.max(0D, center.z() - bounds.maxZ()));
    return (dx * dx) + (dy * dy) + (dz * dz) <= radius * radius;
  }

  /** A structure's bounds as one private box, or its twelve edges where the client draws no marks. */
  private void box(PlayerRef p, WorldRef world, Box bounds, int index) {
    String channel = getId().toString();
    String key = "structure-" + index;
    Loc min = new Loc(world, bounds.minX(), bounds.minY(), bounds.minZ());
    Vec3 size = new Vec3(bounds.widthX(), bounds.height(), bounds.widthZ());
    int ticks = getConfig().durationTicks;
    if (MarkPort.current().box(channel, key, p, min, size, MarkStyle.outline(SkillMaterial.DISCOVERY_BRASS)
        .seenThroughWalls(), ticks)) {
      return;
    }
    double[] xs = {bounds.minX(), bounds.maxX()};
    double[] ys = {bounds.minY(), bounds.maxY()};
    double[] zs = {bounds.minZ(), bounds.maxZ()};
    int edge = 0;
    for (int a = 0; a < 2; a++) {
      for (int b = 0; b < 2; b++) {
        edge = edge(p, key, edge, new Loc(world, xs[0], ys[a], zs[b]), new Loc(world, xs[1], ys[a], zs[b]), ticks);
        edge = edge(p, key, edge, new Loc(world, xs[a], ys[0], zs[b]), new Loc(world, xs[a], ys[1], zs[b]), ticks);
        edge = edge(p, key, edge, new Loc(world, xs[a], ys[b], zs[0]), new Loc(world, xs[a], ys[b], zs[1]), ticks);
      }
    }
  }

  private int edge(PlayerRef p, String key, int index, Loc from, Loc to, int ticks) {
    MarkViews.line(getId().toString(), key + "-" + index, p, from, to,
        AdaptApi.platform().host().items().blockState(Id.minecraft(getConfig().edgeBlock)),
        SkillMaterial.DISCOVERY_BRASS, getConfig().edgeThickness, ticks);
    return index + 1;
  }

  private static void stop(AtomicReference<TaskHandle> handle) {
    TaskHandle task = handle.get();
    if (task != null) {
      task.cancel();
    }
  }

  enum Kind { LOOT, SPAWNER, VAULT, SUSPICIOUS }

  record Find(int x, int y, int z, Kind kind) {
  }

  private record ChunkKey(String world, int x, int z) {
  }

  private record Survey(long at, List<Find> finds, List<GeneratedStructure> structures) {
  }

  @ConfigDescription("Sneak and use a mace on the ground to outline, for you alone, unopened generated loot, spawners, vaults, suspicious blocks and the structures in reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the pulse at levels 1, 2 and 3, in blocks.", impact = "Higher values find loot farther away.")
    double[] radiusByLevel = {32D, 48D, 64D};
    @ConfigDoc(value = "Time the outlines stay, in ticks.", impact = "Higher values leave longer to reach what was found.")
    int durationTicks = 200;
    @ConfigDoc(value = "Chunks read per tick while the pulse spreads.", impact = "Higher values finish the scan sooner at more cost per tick.")
    int chunksPerTick = 8;
    @ConfigDoc(value = "Most blocks outlined per pulse.", impact = "Higher values show more at once.")
    int maxShown = 96;
    @ConfigDoc(value = "Most structures boxed per pulse.", impact = "Higher values box more structures at once.")
    int maxStructures = 6;
    @ConfigDoc(value = "How long a chunk's read is reused, in milliseconds.", impact = "Lower values notice new finds sooner at more cost.")
    long cacheMillis = 60_000L;
    @ConfigDoc(value = "Most chunk reads kept at once.", impact = "Higher values reuse more reads and hold more memory.")
    int maxCachedChunks = 4096;
    @ConfigDoc(value = "Block drawn along structure edges where the client draws no marks.", impact = "Changes the look of the fallback box.")
    String edgeBlock = "gold_block";
    @ConfigDoc(value = "Thickness of the fallback structure edges, in blocks.", impact = "Higher values make the box easier to see.")
    double edgeThickness = 0.08D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
