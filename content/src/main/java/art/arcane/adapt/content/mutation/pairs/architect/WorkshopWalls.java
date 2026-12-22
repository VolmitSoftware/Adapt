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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.crafting.Workshop;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.content.mutation.pairs.Enclosures;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Crafting, third ability: a crafting table placed inside a closed room you built makes that room a
 * workshop. The containers you placed inside it feed recipe book crafts from anywhere in range, and pay Builder's Wand,
 * chalk fills and template stamps after your inventory and carried containers.
 */
public final class WorkshopWalls extends PairAbility<WorkshopWalls.Config> {
  private static final Id KEY = Id.adapt("architect/workshop_walls");
  private static final Id CRAFTING_TABLE = Id.minecraft("crafting_table");
  private static final BlockFace[] SEEDS = {BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final MutationStore.PlayerSlot<List<String>> sites = MutationStore.player(this, "sites", DataCodecs.STRING_LIST, 1024);
  private final Map<UUID, Scan> scans = playerState();

  public WorkshopWalls(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  /** A workshop: its table and the open cells of its room, inclusive. */
  record Site(UUID world, int x, int y, int z, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    String encode() {
      return world + ";" + x + ";" + y + ";" + z + ";" + minX + ";" + minY + ";" + minZ + ";" + maxX + ";" + maxY + ";" + maxZ;
    }

    static @Nullable Site decode(String line) {
      String[] part = line.split(";");
      try {
        return part.length == 10 ? new Site(UUID.fromString(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]),
            Integer.parseInt(part[3]), Integer.parseInt(part[4]), Integer.parseInt(part[5]), Integer.parseInt(part[6]),
            Integer.parseInt(part[7]), Integer.parseInt(part[8]), Integer.parseInt(part[9])) : null;
      } catch (IllegalArgumentException malformed) {
        return null;
      }
    }

    boolean holds(BlockRef block) {
      return block.x() >= minX && block.x() <= maxX && block.y() >= minY && block.y() <= maxY && block.z() >= minZ
          && block.z() <= maxZ;
    }
  }

  private record Scan(long until, List<BlockRef> containers) {
  }

  @Override
  protected void onRuntimeActivated() {
    ArchitectSupplyPayment.addSource(KEY, this::supply);
  }

  @Override
  public void unregister() {
    ArchitectSupplyPayment.removeSource(KEY);
    scans.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().containersByLevel, level), 1);
    int range = byLevel(getConfig().rangeByLevel, level);
    statLore(v, range < 0 ? "Same world" : Format.f(range, 0), 2);
    statLore(v, byLevel(getConfig().workshopsByLevel, level), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !CRAFTING_TABLE.equals(e.block().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef seed = seed(e.block());
    if (seed == null) {
      return;
    }
    Enclosures.Rules rules = new Enclosures.Rules(getConfig().maxRoomCells, getConfig().cellsPerTick, true);
    Enclosures.find(player, seed, rules).thenAccept((@Nullable Enclosures.Room room) -> {
      if (room != null && builtBy(player, room)) {
        fire(player, null, e.block().center(), false, new Registration(e.block(), room.bounds()));
      }
    });
  }

  private record Registration(BlockRef table, Box bounds) {
  }

  private static @Nullable BlockRef seed(BlockRef table) {
    for (BlockFace face : SEEDS) {
      BlockRef next = table.relative(face);
      if (next.isPassable() && !next.isLiquid()) {
        return next;
      }
    }
    return null;
  }

  /** The room's closing blocks are mostly the player's own placements, so a room someone else built never counts. */
  private boolean builtBy(PlayerRef player, Enclosures.Room room) {
    int owned = room.shellByOwner().getOrDefault(player.uuid(), 0);
    return !room.shell().isEmpty() && owned >= room.shell().size() * getConfig().ownedShellShare;
  }

  @Override
  public Outcome run(BlockUse use) {
    Registration registration = context(Registration.class);
    PlayerRef player = use.player();
    if (registration == null || !CRAFTING_TABLE.equals(registration.table().type())) {
      return Outcome.MISSED;
    }
    BlockRef table = registration.table();
    Box room = registration.bounds();
    Site site = new Site(table.world().uid(), table.x(), table.y(), table.z(), (int) room.minX(), (int) room.minY(),
        (int) room.minZ(), (int) room.maxX() - 1, (int) room.maxY() - 1, (int) room.maxZ() - 1);
    List<String> kept = new ArrayList<>();
    for (String line : sites.getOr(player, List::of)) {
      Site old = Site.decode(line);
      if (old != null && !(old.world().equals(site.world()) && old.x() == site.x() && old.y() == site.y()
          && old.z() == site.z())) {
        kept.add(line);
      }
    }
    kept.add(site.encode());
    int most = Math.max(1, byLevel(getConfig().workshopsByLevel, use.level()));
    while (kept.size() > most) {
      kept.remove(0);
    }
    sites.set(player, kept);
    scans.remove(player.uuid());
    addStat(player, "architect.workshop-walls.registered", 1);
    cue(table.center(), new FxCue(ArchitectDeclarations.Cues.WORKSHOP_WALLS, FxArgs.builder().flag("set", true).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(table.state()), 8, 0.4D)
            .sound(Sounds.BLOCK_BARREL_CLOSE, 0.6F, 1.2F));
    return Outcome.QUIET;
  }

  /** A recipe book click pulls what the recipe lacks from the workshop's containers into the inventory. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRecipeBookClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.recipe() == null || level <= 0) {
      return;
    }
    RecipeView recipe = AdaptApi.platform().recipes().recipe(e.recipe()).orElse(null);
    List<BlockRef> containers = recipe == null ? List.of() : containers(player, level);
    if (containers.isEmpty()) {
      return;
    }
    List<Workshop.Move> moves = Workshop.pullFrom(player, recipe, e.makeAll(), containers);
    int pulled = 0;
    for (Workshop.Move move : moves) {
      pulled += move.item().amount();
      if (move.at() != null) {
        FidelityKit.fly(move.item(), move.at(), player);
      }
    }
    if (pulled > 0) {
      addStat(player, "architect.workshop-walls.pulled", pulled);
      cue(player.location().add(0D, 1D, 0D), new FxCue(ArchitectDeclarations.Cues.WORKSHOP_WALLS,
              FxArgs.builder().integer("count", Math.min(moves.size(), 8)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
          player, (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_BUNDLE_INSERT, 0.5F, 1.3F));
    }
  }

  /** What Builder's Wand, chalk fills and stamps may draw on after the inventory: the workshop's containers. */
  private @Nullable BuildPayment supply(PlayerRef player, ItemRef unit) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return null;
    }
    List<BlockRef> containers = containers(player, level);
    return containers.isEmpty() ? null : new Hall(player, containers);
  }

  /** Takes from the first workshop container that holds the item and lets its owner open it. */
  private final class Hall implements BuildPayment {
    private final PlayerRef player;
    private final List<BlockRef> containers;
    private final Map<ItemRef, BuildPayment> from = new IdentityHashMap<>();

    private Hall(PlayerRef player, List<BlockRef> containers) {
      this.player = player;
      this.containers = containers;
    }

    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      for (BlockRef block : containers) {
        InventoryRef inventory = block.container();
        if (inventory == null || !inventory.containsAtLeast(unit, 1) || !mayOpen(player, block)) {
          continue;
        }
        BuildPayment payment = BuildPayment.container(inventory, player);
        ItemRef taken = payment.take(unit);
        if (taken != null) {
          from.put(taken, payment);
          return taken;
        }
      }
      return null;
    }

    @Override
    public void giveBack(ItemRef taken) {
      BuildPayment payment = from.remove(taken);
      if (payment != null) {
        payment.giveBack(taken);
      } else {
        BuildPayment.give(player, List.of(taken));
      }
    }
  }

  private boolean mayOpen(PlayerRef player, BlockRef block) {
    List<BlockRef> halves = block.containerHalves();
    return !halves.isEmpty() && Workshop.mayOpen(player, halves, this);
  }

  /**
   * The containers the player placed inside a workshop they can reach, nearest the table first, up to the level's cap.
   * Chunks that are not loaded, or that another region owns, are skipped; nothing is loaded.
   */
  List<BlockRef> containers(PlayerRef player, int level) {
    long now = System.currentTimeMillis();
    Scan cached = scans.get(player.uuid());
    if (cached != null && cached.until() > now) {
      return cached.containers();
    }
    List<BlockRef> found = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    int cap = byLevel(getConfig().containersByLevel, level);
    for (Site site : reachable(player, level)) {
      WorldRef world = AdaptApi.platform().host().world(site.world());
      List<BlockRef> inside = new ArrayList<>();
      for (int cx = site.minX() >> 4; cx <= site.maxX() >> 4; cx++) {
        for (int cz = site.minZ() >> 4; cz <= site.maxZ() >> 4; cz++) {
          if (!world.isChunkLoaded(cx, cz) || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(world, cx, cz))) {
            continue;
          }
          for (BlockRef block : world.blockEntities(cx, cz)) {
            OwnedPlacements.Mark mark = site.holds(block) && NodeRules.isContainer(block.type()) ? OwnedPlacements.at(block) : null;
            if (mark != null && mark.owner().equals(player.uuid())) {
              inside.add(block);
            }
          }
        }
      }
      BlockRef table = world.blockAt(site.x(), site.y(), site.z());
      inside.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(table.center())));
      for (BlockRef block : inside) {
        List<BlockRef> halves = block.containerHalves();
        if (found.size() < cap && !halves.isEmpty() && seen.add(halves.getFirst().pos().toString())) {
          found.add(block);
        }
      }
    }
    scans.put(player.uuid(), new Scan(now + getConfig().scanMillis, List.copyOf(found)));
    return found;
  }

  /** The player's workshops whose table still stands, in the player's world and within the level's range. */
  private List<Site> reachable(PlayerRef player, int level) {
    List<Site> reachable = new ArrayList<>();
    int range = byLevel(getConfig().rangeByLevel, level);
    Loc at = player.location();
    int allowed = Math.max(1, byLevel(getConfig().workshopsByLevel, level));
    for (String line : sites.getOr(player, List::of)) {
      Site site = Site.decode(line);
      if (site == null || !site.world().equals(at.world().uid()) || !at.world().isChunkLoaded(site.x() >> 4, site.z() >> 4)
          || !CRAFTING_TABLE.equals(at.world().blockAt(site.x(), site.y(), site.z()).type())) {
        continue;
      }
      double dx = at.x() - (site.x() + 0.5D);
      double dy = at.y() - (site.y() + 0.5D);
      double dz = at.z() - (site.z() + 0.5D);
      if ((range < 0 || Math.sqrt((dx * dx) + (dy * dy) + (dz * dz)) <= range) && reachable.size() < allowed) {
        reachable.add(site);
      }
    }
    return reachable;
  }

  @ConfigDescription("A crafting table in a room you built makes its chests feed recipe book crafts and your build tools.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most containers a workshop feeds from at levels 1, 2 and 3.", impact = "Higher values reach bigger storage halls.")
    int[] containersByLevel = {16, 32, 64};
    @ConfigDoc(value = "Blocks from the table a workshop reaches at levels 1, 2 and 3; below zero means anywhere in the same world.", impact = "Higher values reach farther from the base.")
    int[] rangeByLevel = {64, 256, -1};
    @ConfigDoc(value = "Workshops kept at levels 1, 2 and 3; a new one past the cap replaces the oldest.", impact = "Higher values keep more rooms.")
    int[] workshopsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Largest room, in open cells, that counts as a workshop.", impact = "Higher values accept bigger halls.")
    int maxRoomCells = 4096;
    @ConfigDoc(value = "Open cells the room check explores per tick.", impact = "Higher values register a workshop sooner but cost more per tick.")
    int cellsPerTick = 128;
    @ConfigDoc(value = "Share of the room's closing blocks that must be your own placements.", impact = "Higher values refuse rooms you built less of.")
    double ownedShellShare = 0.5D;
    @ConfigDoc(value = "Milliseconds a list of workshop containers is reused before it is read again.", impact = "Higher values cost less per build block but notice new chests later.")
    long scanMillis = 1_000L;
  }
}
