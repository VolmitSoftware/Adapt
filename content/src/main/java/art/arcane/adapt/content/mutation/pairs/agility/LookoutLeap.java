package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.GeneratedStructureSearch;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Discovery, first ability: a Skyrunner high jump while sprinting turns the top of the jump into a
 * lookout. Structures, unopened loot chests and barrels, and cave mouths around the jumper get markers only the jumper
 * sees.
 */
public final class LookoutLeap extends PairAbility<LookoutLeap.Config> {
  private static final Id CUE = Id.adapt("agility/lookout_leap");
  private static final Id SPYGLASS = Id.minecraft("item.spyglass.use");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private final Map<UUID, Long> rising = playerState();
  private final Map<UUID, Long> sprintedAt = playerState();
  private final AgilityMoves.HighJumpSpotter jumps = new AgilityMoves.HighJumpSpotter(this, false, this::watching, this::rise);

  public LookoutLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().structureRangeByLevel, level), 0) + " blocks", 1);
    statLore(v, Format.f(byLevel(getConfig().containerRangeByLevel, level), 0) + " blocks", 2);
    statLore(v, Format.f(getConfig().caveRange, 0) + " blocks", 3);
    statLore(v, Format.duration(getConfig().markerTicks * 50L, 0), 4);
    statLore(v, Format.duration(cooldownMillis(level), 0), 5);
  }

  private boolean watching(PlayerRef player) {
    Long sprinted = sprintedAt.get(player.uuid());
    return getActiveLevel(player) > 0 && (player.isSprinting()
        || (sprinted != null && AgilityMoves.now() - sprinted <= getConfig().sprintGraceTicks));
  }

  private void rise(PlayerRef player) {
    rising.put(player.uuid(), AgilityMoves.now());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isSprinting()) {
      sprintedAt.put(player.uuid(), AgilityMoves.now());
    }
    Long jumpedAt = rising.get(player.uuid());
    if (jumpedAt == null || e.to().y() > e.from().y()) {
      return;
    }
    rising.remove(player.uuid());
    if (AgilityMoves.now() - jumpedAt <= getConfig().apexTicks && !player.isOnGround() && e.from().sameWorld(e.to())) {
      fire(player, null, e.to(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    String channel = getId().toString();
    MarkViews.clearViewer(channel, player.uuid());
    int containers = markContainers(player, byLevel(getConfig().containerRangeByLevel, level));
    int caves = markCaves(player);
    GeneratedStructureSearch.near(player, byLevel(getConfig().structureRangeByLevel, level),
        (List<GeneratedStructure> found) -> markStructures(player, found));
    Loc apex = player.location();
    cue(apex, new FxCue(CUE, FxArgs.builder().integer("loot", containers).integer("caves", caves)
            .number("reach", byLevel(getConfig().structureRangeByLevel, level)).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> fx
            .ring(Particles.DUST, getConfig().ringRadius, 16, 0.1D, new ParticleData.Dust(SkillMaterial.DISCOVERY_BRASS, 1.0F))
            .ring(Particles.DUST, getConfig().ringRadius * 0.6D, 10, 0.1D, new ParticleData.Dust(SkillMaterial.AGILITY_AIR, 0.8F))
            .sound(SPYGLASS, 1.0F, 1.0F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private void markStructures(PlayerRef player, List<GeneratedStructure> found) {
    if (!player.isOnline()) {
      return;
    }
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(Id.parse(getConfig().structureBlock));
    int shown = 0;
    for (GeneratedStructure structure : found) {
      if (shown >= getConfig().maxStructures) {
        return;
      }
      Box box = structure.bounds();
      Loc base = new Loc(player.world(), (box.minX() + box.maxX()) / 2D, box.maxY() + 1D, (box.minZ() + box.maxZ()) / 2D);
      MarkViews.line(getId().toString(), "structure-" + shown++, player, base, base.add(0D, getConfig().beaconHeight, 0D),
          glass, SkillMaterial.DISCOVERY_BRASS, getConfig().beaconThickness, getConfig().markerTicks);
    }
  }

  /** Outlines unopened generated chests and barrels in loaded chunks within {@code range}; returns how many. */
  private int markContainers(PlayerRef player, double range) {
    LootPort loot = LootPort.current();
    if (!loot.available()) {
      return 0;
    }
    Loc at = player.location();
    WorldRef world = at.world();
    Set<Id> kinds = new HashSet<>();
    for (String kind : getConfig().containerBlocks) {
      kinds.add(Id.parse(kind));
    }
    int reach = (int) Math.ceil(range / 16D);
    List<BlockRef> found = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        if (!world.isChunkLoaded(at.chunkX() + dx, at.chunkZ() + dz)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(at.chunkX() + dx, at.chunkZ() + dz)) {
          if (kinds.contains(block.type()) && block.center().distance(at) <= range && loot.lootTable(block) != null) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    int shown = 0;
    for (BlockRef block : found) {
      if (shown >= getConfig().maxContainers) {
        break;
      }
      if (MarkViews.block(getId().toString(), "loot-" + block.x() + "," + block.y() + "," + block.z(), player,
          block.location(), block.state(), SkillMaterial.DISCOVERY_GLINT, getConfig().markerTicks)) {
        shown++;
      }
    }
    return shown;
  }

  /** Marks walk-in cave mouths on the surface around the player; returns how many. */
  private int markCaves(PlayerRef player) {
    Loc at = player.location();
    WorldRef world = at.world();
    int range = (int) getConfig().caveRange;
    int step = Math.max(1, getConfig().caveStep);
    BlockStateRef marker = AdaptApi.platform().host().items().blockState(Id.parse(getConfig().caveBlock));
    List<BlockRef> mouths = new ArrayList<>();
    for (int dx = -range; dx <= range && mouths.size() < getConfig().maxCaves; dx += step) {
      for (int dz = -range; dz <= range && mouths.size() < getConfig().maxCaves; dz += step) {
        int x = at.blockX() + dx;
        int z = at.blockZ() + dz;
        if (dx * dx + dz * dz > range * range || !world.isChunkLoaded(x >> 4, z >> 4)) {
          continue;
        }
        BlockRef mouth = mouthBeside(world, x, z);
        if (mouth != null && apart(mouths, mouth)) {
          mouths.add(mouth);
        }
      }
    }
    for (BlockRef mouth : mouths) {
      Loc floor = mouth.location().add(0.5D, 0D, 0.5D);
      MarkViews.line(getId().toString(), "cave-" + mouth.x() + "," + mouth.y() + "," + mouth.z(), player, floor,
          floor.add(0D, getConfig().caveMarkerHeight, 0D), marker, SkillMaterial.DISCOVERY.accent(), getConfig().beaconThickness,
          getConfig().markerTicks);
    }
    return mouths.size();
  }

  /**
   * The first block of a walk-in opening beside the open ground at column {@code x, z}: two blocks of air under a hard
   * roof, a floor beneath, air one block further in, and more ground above it than the opening is tall.
   */
  private @Nullable BlockRef mouthBeside(WorldRef world, int x, int z) {
    int ground = world.highestBlockY(x, z);
    for (int[] side : SIDES) {
      BlockRef opening = world.blockAt(x + side[0], ground + 1, z + side[1]);
      if (opening.isAir() && opening.relative(0, 1, 0).isAir() && opening.relative(0, -1, 0).isSolid()
          && opening.relative(0, 2, 0).hardness() >= getConfig().roofHardness
          && opening.relative(side[0], 0, side[1]).isAir()
          && world.highestBlockY(opening.x(), opening.z()) >= opening.y() + getConfig().caveCover) {
        return opening;
      }
    }
    return null;
  }

  private boolean apart(List<BlockRef> mouths, BlockRef mouth) {
    for (BlockRef other : mouths) {
      int dx = other.x() - mouth.x();
      int dz = other.z() - mouth.z();
      if (dx * dx + dz * dz < getConfig().caveSpacing * getConfig().caveSpacing) {
        return false;
      }
    }
    return true;
  }

  @ConfigDescription("A Skyrunner high jump while sprinting marks nearby structures, unopened loot chests and cave mouths for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far structures are marked from the top of the jump at levels 1, 2 and 3, in blocks.", impact = "Higher values mark farther structures.")
    int[] structureRangeByLevel = {96, 128, 160};
    @ConfigDoc(value = "How far unopened loot chests and barrels are marked at levels 1, 2 and 3, in blocks.", impact = "Higher values mark farther containers.")
    double[] containerRangeByLevel = {48D, 64D, 80D};
    @ConfigDoc(value = "How far cave mouths are marked, in blocks.", impact = "Higher values look for caves farther away but cost more per jump.")
    double caveRange = 48D;
    @ConfigDoc(value = "Ticks every marker stays up.", impact = "Higher values keep the markers longer.")
    int markerTicks = 600;
    @ConfigDoc(value = "Block types that count as loot containers when their loot has not rolled.", impact = "Add a type to mark it too.")
    String[] containerBlocks = {"minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel"};
    @ConfigDoc(value = "Most structures marked by one jump.", impact = "Higher values show more beacons at once.")
    int maxStructures = 12;
    @ConfigDoc(value = "Most loot containers marked by one jump.", impact = "Higher values show more containers at once.")
    int maxContainers = 24;
    @ConfigDoc(value = "Most cave mouths marked by one jump.", impact = "Higher values show more caves at once.")
    int maxCaves = 8;
    @ConfigDoc(value = "Blocks between the ground columns checked for cave mouths.", impact = "Lower values miss fewer caves but cost more.")
    int caveStep = 2;
    @ConfigDoc(value = "Least distance between two marked cave mouths, in blocks.", impact = "Higher values mark one opening per cave.")
    int caveSpacing = 8;
    @ConfigDoc(value = "Least ground above a cave opening, in blocks, so overhangs and tree shade do not count.", impact = "Higher values only mark deeper openings.")
    int caveCover = 3;
    @ConfigDoc(value = "Least hardness of the roof above a cave opening; stone is 1.5 and leaves 0.2.", impact = "Higher values ignore softer roofs.")
    double roofHardness = 0.5D;
    @ConfigDoc(value = "Height of a structure beacon, in blocks.", impact = "Higher values show beacons from farther.")
    double beaconHeight = 48D;
    @ConfigDoc(value = "Width of a beacon or cave marker, in blocks.", impact = "Higher values draw thicker markers.")
    double beaconThickness = 0.3D;
    @ConfigDoc(value = "Height of a cave mouth marker, in blocks.", impact = "Higher values show cave markers from farther.")
    double caveMarkerHeight = 6D;
    @ConfigDoc(value = "Block a structure beacon is drawn with where the client cannot draw marks.", impact = "Changes the beacon's look on plain clients.")
    String structureBlock = "minecraft:yellow_stained_glass";
    @ConfigDoc(value = "Block a cave marker is drawn with where the client cannot draw marks.", impact = "Changes the cave marker's look on plain clients.")
    String caveBlock = "minecraft:light_blue_stained_glass";
    @ConfigDoc(value = "Ticks after the jump the top of the arc is still waited for.", impact = "Higher values allow a longer rise.")
    long apexTicks = 40L;
    @ConfigDoc(value = "Ticks after the last sprinting step a high jump still counts as a sprinting one.", impact = "Higher values forgive a sneak that broke the sprint.")
    long sprintGraceTicks = 10L;
    @ConfigDoc(value = "Radius of the ring drawn at the top of the jump on plain clients, in blocks.", impact = "Higher values draw a wider ring.")
    double ringRadius = 1.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
