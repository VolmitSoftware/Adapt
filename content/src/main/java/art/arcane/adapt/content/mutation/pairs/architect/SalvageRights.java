package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Discovery, first ability: the first time you enter a generated structure, its generated blocks
 * break instantly for a while and come back as themselves, a whole touching run of one type at a time. Blocks anyone
 * placed, block entities, infested blocks and blocks no tool can obtain break as vanilla.
 */
public final class SalvageRights extends PairAbility<SalvageRights.Config> {
  private static final String INFESTED = "infested_";
  private static final Id SPYGLASS = Id.minecraft("item.spyglass.use");
  private static final int WINDOW_BYTES = 4096;
  private final MutationStore.PlayerSlot<long[]> windows;
  private final Map<UUID, Long> scanned = playerState();

  public SalvageRights(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_stone_bricks"));
    windows = MutationStore.player(this, "windows", DataCodecs.LONG_ARRAY, WINDOW_BYTES);
  }

  /** An open salvage: the struck block and the structure it lies in. */
  private record Salvage(BlockRef block, Box bounds) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().runByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.changedBlock() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = scanned.get(player.uuid());
    if (last != null && now - last < getConfig().scanMillis) {
      return;
    }
    scanned.put(player.uuid(), now);
    visit(player, e.to(), now);
  }

  /** Opens a window for each structure around {@code at} the player has never stood in. */
  void visit(PlayerRef player, Loc at, long now) {
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    long[] known = windows.getOr(player, () -> new long[0]);
    long[] updated = known;
    for (GeneratedStructure structure : FirstVisits.structuresAround(at)) {
      long key = key(world, structure);
      if (openedAt(updated, key) != null) {
        continue;
      }
      updated = remember(updated, key, now);
      long window = byLevel(getConfig().windowMillisByLevel, getActiveLevel(player));
      HudStatus.duration(player.uuid(), this, now, window);
      Box box = structure.bounds();
      Loc corner = new Loc(world, box.minX(), box.minY(), box.minZ());
      cue(corner, new FxCue(ArchitectDeclarations.Cues.SALVAGE_RIGHTS, FxArgs.builder().text("mode", "open")
              .vector("size", new Vec3(box.widthX(), box.height(), box.widthZ())).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.only(player).particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), 6,
              0D, 0.2D, 0D, 0.4D, 0D).sound(SPYGLASS, 0.5F, 1.1F));
    }
    if (updated != known) {
      windows.set(player, updated);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef block = e.block();
    Box bounds = openWindow(player, block);
    if (bounds != null && salvageable(player, block, bounds)) {
      fire(player, null, block.center(), false, new Salvage(block, bounds));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Salvage salvage = context(Salvage.class);
    if (salvage == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef origin = salvage.block();
    Id type = origin.type();
    BlockStateRef state = origin.state();
    List<BlockRef> run = ArchitectBuilds.connected(origin, byLevel(getConfig().runByLevel, use.level()) - 1,
        (BlockRef next) -> type.equals(next.type()) && salvageable(player, next, salvage.bounds()));
    if (!Erasing.erase(player, origin)) {
      return Outcome.MISSED;
    }
    cue(origin.center(), new FxCue(ArchitectDeclarations.Cues.SALVAGE_RIGHTS, FxArgs.builder().text("mode", "run")
            .id("block", type).integer("count", run.size() + 1).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.blockCrack(state), 8, 0D, 0D, 0D, 0.4D, 0D).particle(Particles.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F),
            1, 0D, 0D, 0D, 0D, 0D).sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 1.0F));
    addStat(player, "architect.salvage-rights.blocks", 1);
    peel(player, salvage.bounds(), type, run, 0);
    return Outcome.QUIET;
  }

  /** Takes the next blocks of the run, under the per-tick pace, rechecking each one as it goes. */
  private void peel(PlayerRef player, Box bounds, Id type, List<BlockRef> run, int from) {
    int end = Math.min(run.size(), from + Math.max(1, getConfig().blocksPerTick));
    int taken = 0;
    for (int index = from; index < end; index++) {
      BlockRef block = run.get(index);
      if (player.isOnline() && type.equals(block.type()) && salvageable(player, block, bounds) && Erasing.erase(player, block)) {
        taken++;
      }
    }
    if (taken > 0) {
      addStat(player, "architect.salvage-rights.blocks", taken);
    }
    if (end < run.size()) {
      AdaptApi.scheduler().runAt(run.get(end).location(), () -> peel(player, bounds, type, run, end), 1);
    }
  }

  /** The bounds of a structure holding {@code block} whose window is open for the player, or null. */
  @Nullable Box openWindow(PlayerRef player, BlockRef block) {
    long[] known = windows.get(player);
    if (known == null || known.length == 0) {
      return null;
    }
    long now = AdaptApi.clock().millis();
    long window = byLevel(getConfig().windowMillisByLevel, getActiveLevel(player));
    for (GeneratedStructure structure : FirstVisits.structuresAround(block.center())) {
      Long opened = openedAt(known, key(block.world(), structure));
      if (opened != null && now - opened < window) {
        return structure.bounds();
      }
    }
    return null;
  }

  /** Whether the block is a generated block of the structure that a tool could take and the player may break here. */
  boolean salvageable(PlayerRef player, BlockRef block, Box bounds) {
    if (block.isAir() || block.isLiquid() || !bounds.contains(block.center().position())) {
      return false;
    }
    Id type = block.type();
    Id item = block.state().placementItem();
    return !type.path().startsWith(INFESTED) && !getConfig().excluded.contains(type.toString())
        && block.hardness() >= 0F && item != null && AdaptApi.platform().host().items().isItem(item)
        && !XpProvenance.wasPlaced(block) && !Erasing.keeps(block) && canBlockBreak(player, block.location());
  }

  private static @Nullable Long openedAt(long[] known, long key) {
    for (int index = 0; index + 1 < known.length; index += 2) {
      if (known[index] == key) {
        return known[index + 1];
      }
    }
    return null;
  }

  /** Adds the structure with its opening time, dropping the oldest entry once the list is full. */
  private long[] remember(long[] known, long key, long now) {
    List<Long> kept = new ArrayList<>(known.length + 2);
    int start = known.length / 2 >= Math.min(getConfig().rememberedStructures, WINDOW_BYTES / 16) ? 2 : 0;
    for (int index = start; index < known.length; index++) {
      kept.add(known[index]);
    }
    kept.add(key);
    kept.add(now);
    long[] out = new long[kept.size()];
    for (int index = 0; index < out.length; index++) {
      out[index] = kept.get(index);
    }
    return out;
  }

  /** One structure instance: its world, registry key and lower corner. */
  static long key(WorldRef world, GeneratedStructure structure) {
    long hash = world.uid().getMostSignificantBits() * 31L + world.uid().getLeastSignificantBits();
    hash = hash * 31L + structure.structure().toString().hashCode();
    hash = hash * 31L + (long) Math.floor(structure.bounds().minX());
    hash = hash * 31L + (long) Math.floor(structure.bounds().minY());
    return hash * 31L + (long) Math.floor(structure.bounds().minZ());
  }

  @ConfigDescription("A structure you enter for the first time lets you take its generated blocks instantly, a run at a time, for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a structure stays open to salvage after your first visit at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to strip it.")
    long[] windowMillisByLevel = {600_000L, 1_200_000L, 1_800_000L};
    @ConfigDoc(value = "Most touching blocks of one type one break takes at levels 1, 2 and 3, the struck block included.", impact = "Higher values take longer runs.")
    int[] runByLevel = {16, 32, 64};
    @ConfigDoc(value = "Blocks a run takes per tick.", impact = "Higher values finish runs sooner at more cost per tick.")
    int blocksPerTick = 8;
    @ConfigDoc(value = "Milliseconds between looks for structures around a moving player.", impact = "Lower values notice a structure sooner at more cost.")
    long scanMillis = 1000L;
    @ConfigDoc(value = "Structures remembered per player, at most 256; the oldest is forgotten past this.", impact = "Higher values keep old structures closed longer.")
    int rememberedStructures = 256;
    @ConfigDoc(value = "Blocks never salvaged: spawners, vaults, loot containers, suspicious blocks and blocks no tool can obtain.", impact = "Adding a block leaves it to vanilla breaking.")
    List<String> excluded = new ArrayList<>(List.of("minecraft:spawner", "minecraft:trial_spawner", "minecraft:vault",
        "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:dispenser", "minecraft:dropper",
        "minecraft:hopper", "minecraft:decorated_pot", "minecraft:suspicious_sand", "minecraft:suspicious_gravel",
        "minecraft:bedrock", "minecraft:end_portal_frame", "minecraft:end_portal", "minecraft:end_gateway",
        "minecraft:reinforced_deepslate", "minecraft:budding_amethyst", "minecraft:barrier", "minecraft:light",
        "minecraft:structure_block", "minecraft:structure_void", "minecraft:jigsaw", "minecraft:command_block",
        "minecraft:nether_portal", "minecraft:petrified_oak_slab"));
  }
}
