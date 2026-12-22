package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.Enclosures;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Herbalism, third ability: a room you built whose roof is mostly glass you placed is a greenhouse.
 * While you are active near it, its crops and berry bushes get a growth pulse every two seconds, and breaking one ripe
 * crop with a hoe harvests every ripe crop in it, on every floor.
 */
public final class Greenhouse extends PairAbility<Greenhouse.Config> {
  private static final Id BERRY_BUSH = Id.minecraft("sweet_berry_bush");
  private final MutationStore.PlayerSlot<List<String>> houses = MutationStore.player(this, "houses", DataCodecs.STRING_LIST, 1024);
  private final Map<UUID, Map<String, Live>> live = playerState();
  private final Map<UUID, Mover> movers = playerState();
  private final Map<UUID, TaskHandle> sweeps = new ConcurrentHashMap<>();
  private final Random random = new Random();
  private volatile @Nullable Set<String> allowed;
  private volatile String[] allowedFrom = new String[0];

  public Greenhouse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass"));
    setInterval(2000);
  }

  /** A registered greenhouse: the open room, inclusive, and a cell inside it to start the room check from. */
  record House(UUID world, int sx, int sy, int sz, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    String encode() {
      return world + ";" + sx + ";" + sy + ";" + sz + ";" + minX + ";" + minY + ";" + minZ + ";" + maxX + ";" + maxY + ";" + maxZ;
    }

    static @Nullable House decode(String line) {
      String[] part = line.split(";");
      try {
        return part.length == 10 ? new House(UUID.fromString(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]),
            Integer.parseInt(part[3]), Integer.parseInt(part[4]), Integer.parseInt(part[5]), Integer.parseInt(part[6]),
            Integer.parseInt(part[7]), Integer.parseInt(part[8]), Integer.parseInt(part[9])) : null;
      } catch (IllegalArgumentException malformed) {
        return null;
      }
    }

    boolean holds(int x, int y, int z, int margin) {
      return x >= minX - margin && x <= maxX + margin && y >= minY - margin && y <= maxY + margin && z >= minZ - margin
          && z <= maxZ + margin;
    }

    int cells() {
      return (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
    }

    double centerX() {
      return (minX + maxX + 1) / 2D;
    }

    double centerY() {
      return (minY + maxY + 1) / 2D;
    }

    double centerZ() {
      return (minZ + maxZ + 1) / 2D;
    }
  }

  /** The crops found in a greenhouse, built a slice at a time so a big room never costs a whole tick. */
  private static final class Index {
    final List<BlockRef> crops = new ArrayList<>();
    int cursor;
  }

  /** One greenhouse's runtime state. */
  private static final class Live {
    final House house;
    @Nullable Index current;
    Index building = new Index();
    long checkedAt;
    boolean dirty;
    boolean checking;

    Live(House house, long now) {
      this.house = house;
      this.checkedAt = now;
    }
  }

  private record Mover(double x, double y, double z, long movedAt) {
  }

  private record Registration(BlockRef seed, Box bounds) {
  }

  @Override
  public void unregister() {
    for (TaskHandle task : sweeps.values()) {
      task.cancel();
    }
    sweeps.clear();
    live.clear();
    movers.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sizeXzByLevel, level) + " x " + byLevel(getConfig().sizeYByLevel, level), 1);
    statLore(v, byLevel(getConfig().pulseSpotsByLevel, level), 2);
    statLore(v, byLevel(getConfig().harvestCapByLevel, level), 3);
    statLore(v, byLevel(getConfig().greenhousesByLevel, level), 4);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        withPlayerThread(player, () -> pulse(player));
      }
    }
  }

  /** How many greenhouses the player keeps. */
  int kept(PlayerRef player) {
    return houses.getOr(player, List::of).size();
  }

  // Registration and upkeep

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled()) {
      return;
    }
    BlockRef block = e.block();
    if (!growable(block.type())) {
      touch(block);
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || ownHouseAt(player, block) != null) {
      return;
    }
    BlockRef seed = growable(block.type()) ? block : glass(block.type()) ? cropBelow(block) : null;
    if (seed != null) {
      tryRegister(player, seed, level);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.isCancelled()) {
      return;
    }
    BlockRef block = e.block();
    PlayerRef player = e.player();
    Id type = block.type();
    if (!growable(type)) {
      touch(block);
    }
    int level = getActiveLevel(player);
    ItemRef hand = player.inventory().mainHand();
    Live house = level <= 0 ? null : ownHouseAt(player, block);
    if (house == null || hand == null || !ItemKinds.isHoe(hand) || !growable(type) || !HerbalismHarvest.isMature(type, block.state())
        || sweeps.containsKey(player.uuid())) {
      return;
    }
    fire(player, null, block.center(), false, new Sweep(house, hand.copy()));
  }

  private record Sweep(Live house, ItemRef tool) {
  }

  /** A change inside or beside a greenhouse that is not a plant means the room needs checking again. */
  private void touch(BlockRef block) {
    for (Map<String, Live> lives : live.values()) {
      for (Live house : lives.values()) {
        if (house.house.world().equals(block.world().uid()) && house.house.holds(block.x(), block.y(), block.z(), 1)) {
          house.dirty = true;
        }
      }
    }
  }

  private @Nullable Live ownHouseAt(PlayerRef player, BlockRef block) {
    for (Live house : lives(player)) {
      if (house.house.world().equals(block.world().uid()) && house.house.holds(block.x(), block.y(), block.z(), 0)) {
        return house;
      }
    }
    return null;
  }

  private @Nullable BlockRef cropBelow(BlockRef roof) {
    for (int dy = 1; dy <= getConfig().seedSearchDepth; dy++) {
      BlockRef below = roof.relative(0, -dy, 0);
      if (growable(below.type())) {
        return below;
      }
      if (below.isSolid()) {
        return null;
      }
    }
    return null;
  }

  private void tryRegister(PlayerRef player, BlockRef crop, int level) {
    BlockRef seed = openCell(crop);
    if (seed == null) {
      return;
    }
    Enclosures.Rules rules = new Enclosures.Rules(maxCells(level), getConfig().cellsPerTick, true);
    Enclosures.find(player, seed, rules).thenAccept((@Nullable Enclosures.Room room) -> {
      if (room != null && qualifies(player, room, level)) {
        fire(player, null, seed.center(), false, new Registration(seed, room.bounds()));
      }
    });
  }

  /** The crop's own cell, or an open cell beside or above it when the crop counts as solid. */
  private static @Nullable BlockRef openCell(BlockRef crop) {
    if (crop.isPassable()) {
      return crop;
    }
    for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
      BlockRef next = crop.relative(face);
      if (next.isPassable() && !next.isLiquid()) {
        return next;
      }
    }
    return null;
  }

  private int maxCells(int level) {
    int xz = byLevel(getConfig().sizeXzByLevel, level);
    return xz * xz * byLevel(getConfig().sizeYByLevel, level);
  }

  /** A room within the level's size, closed mostly by your own blocks, whose roof is at least half glass you placed. */
  private boolean qualifies(PlayerRef player, Enclosures.Room room, int level) {
    Box b = room.bounds();
    int xz = byLevel(getConfig().sizeXzByLevel, level);
    if (b.maxX() - b.minX() > xz || b.maxZ() - b.minZ() > xz || b.maxY() - b.minY() > byLevel(getConfig().sizeYByLevel, level)
        || room.shell().isEmpty() || room.shellByOwner().getOrDefault(player.uuid(), 0) < room.shell().size() * getConfig().ownedShellShare) {
      return false;
    }
    int roofY = (int) b.maxY();
    int roof = 0;
    int glass = 0;
    for (BlockRef shell : room.shell()) {
      if (shell.y() != roofY) {
        continue;
      }
      roof++;
      OwnedPlacements.Mark mark = glass(shell.type()) ? OwnedPlacements.at(shell) : null;
      if (mark != null && mark.owner().equals(player.uuid())) {
        glass++;
      }
    }
    return roof > 0 && glass >= roof * getConfig().roofGlassShare;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Registration registration = context(Registration.class);
    if (registration != null) {
      return register(player, registration, use.level());
    }
    Sweep sweep = context(Sweep.class);
    if (sweep == null) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().harvestCapByLevel, use.level());
    HarvestSweep job = new HarvestSweep(player, sweep.house, sweep.tool, cap);
    Loc at = new Loc(job.world, sweep.house.house.centerX(), sweep.house.house.minY + 1D, sweep.house.house.centerZ());
    TaskHandle task = AdaptApi.scheduler().repeatAt(at, () -> {
      if (!job.step()) {
        TaskHandle self = sweeps.remove(player.uuid());
        if (self != null) {
          self.cancel();
        }
      }
    }, 1L, 1L);
    sweeps.put(player.uuid(), task);
    return Outcome.QUIET;
  }

  private Outcome register(PlayerRef player, Registration registration, int level) {
    Box b = registration.bounds();
    BlockRef seed = registration.seed();
    House house = new House(seed.world().uid(), seed.x(), seed.y(), seed.z(), (int) b.minX(), (int) b.minY(), (int) b.minZ(),
        (int) b.maxX() - 1, (int) b.maxY() - 1, (int) b.maxZ() - 1);
    List<String> kept = new ArrayList<>();
    for (String line : houses.getOr(player, List::of)) {
      House old = House.decode(line);
      if (old != null && !(old.world().equals(house.world()) && old.holds(house.sx(), house.sy(), house.sz(), 0))) {
        kept.add(line);
      }
    }
    kept.add(house.encode());
    int most = Math.max(1, byLevel(getConfig().greenhousesByLevel, level));
    while (kept.size() > most) {
      kept.remove(0);
    }
    houses.set(player, kept);
    lives(player);
    addStat(player, "architect.greenhouse.registered", 1);
    sendCue(player, house, 2, 0, null);
    return Outcome.QUIET;
  }

  /** The player's greenhouses, with the runtime state each one keeps between pulses. */
  private List<Live> lives(PlayerRef player) {
    Map<String, Live> known = live.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    List<String> lines = houses.getOr(player, List::of);
    known.keySet().removeIf((String line) -> !lines.contains(line));
    long now = AdaptApi.clock().millis();
    List<Live> out = new ArrayList<>();
    for (String line : lines) {
      House house = House.decode(line);
      if (house != null) {
        out.add(known.computeIfAbsent(line, (String key) -> new Live(house, now)));
      }
    }
    return out;
  }

  // The pulse

  private boolean active(PlayerRef player, long now) {
    Loc at = player.location();
    Mover last = movers.get(player.uuid());
    boolean moved = last == null || Math.abs(last.x() - at.x()) > 0.05D || Math.abs(last.y() - at.y()) > 0.05D
        || Math.abs(last.z() - at.z()) > 0.05D;
    movers.put(player.uuid(), new Mover(at.x(), at.y(), at.z(), moved ? now : last.movedAt()));
    long window = getConfig().activeMillis;
    return now - movers.get(player.uuid()).movedAt() < window || ActivityClock.active(player, window);
  }

  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    if (level <= 0 || !active(player, now)) {
      return;
    }
    Loc at = player.location();
    int stages = stages(player);
    for (Live live : lives(player)) {
      House h = live.house;
      double dx = at.x() - h.centerX();
      double dy = at.y() - h.centerY();
      double dz = at.z() - h.centerZ();
      if (!h.world().equals(at.world().uid()) || Math.sqrt((dx * dx) + (dy * dy) + (dz * dz)) > getConfig().ownerRange) {
        continue;
      }
      if (live.checking) {
        continue;
      }
      if (live.dirty || now - live.checkedAt > getConfig().recheckMillis) {
        recheck(player, live, level, now);
        continue;
      }
      advanceIndex(live, at.world());
      grow(player, live, level, stages);
    }
  }

  /** Wildgrowth's strength, in stages a pulse gives each spot, when the player holds Wildgrowth; else one. */
  private int stages(PlayerRef player) {
    Wildgrowth wildgrowth = owned(Wildgrowth.ID, Wildgrowth.class);
    if (wildgrowth == null || !wildgrowth.active(player)) {
      return 1;
    }
    HerbalismGrowthPulses.Aura aura = HerbalismGrowthPulses.aura(player);
    return aura == null ? 1 : Math.max(1, Math.min(getConfig().maxStages, (int) Math.round(aura.growthScale())));
  }

  /** Checks the room again; a greenhouse whose roof or walls no longer hold is dropped. */
  private void recheck(PlayerRef player, Live live, int level, long now) {
    live.checking = true;
    House h = live.house;
    WorldRef world = AdaptApi.platform().host().world(h.world());
    BlockRef seed = world.blockAt(h.sx(), h.sy(), h.sz());
    Enclosures.Rules rules = new Enclosures.Rules(maxCells(level), getConfig().cellsPerTick, true);
    Enclosures.find(player, seed, rules).thenAccept((@Nullable Enclosures.Room room) -> {
      live.checking = false;
      live.dirty = false;
      live.checkedAt = AdaptApi.clock().millis();
      if (room == null || !qualifies(player, room, level)) {
        List<String> kept = new ArrayList<>(houses.getOr(player, List::of));
        kept.remove(h.encode());
        houses.set(player, kept);
        this.live.getOrDefault(player.uuid(), Map.of()).remove(h.encode());
      }
    });
  }

  private void advanceIndex(Live live, WorldRef world) {
    House h = live.house;
    Index index = live.building;
    int dx = h.maxX() - h.minX() + 1;
    int dz = h.maxZ() - h.minZ() + 1;
    int total = h.cells();
    int end = Math.min(total, index.cursor + Math.max(1, getConfig().indexCellsPerPulse));
    for (; index.cursor < end; index.cursor++) {
      int i = index.cursor;
      int x = h.minX() + (i % dx);
      int z = h.minZ() + ((i / dx) % dz);
      int y = h.minY() + (i / (dx * dz));
      if (world.isChunkLoaded(x >> 4, z >> 4)) {
        BlockRef block = world.blockAt(x, y, z);
        if (growable(block.type())) {
          index.crops.add(block);
        }
      }
    }
    if (index.cursor >= total) {
      live.current = index;
      live.building = new Index();
    }
  }

  private void grow(PlayerRef player, Live live, int level, int stages) {
    Index index = live.current;
    if (index == null || index.crops.isEmpty()) {
      return;
    }
    int spots = Math.min(index.crops.size(), byLevel(getConfig().pulseSpotsByLevel, level));
    int grown = 0;
    int shown = 0;
    for (int pick = 0; pick < spots; pick++) {
      // Choose distinct spots without shuffling the whole bed or advancing a small bed several times.
      int other = pick + random.nextInt(index.crops.size() - pick);
      BlockRef crop = index.crops.get(other);
      index.crops.set(other, index.crops.get(pick));
      index.crops.set(pick, crop);
      if (!crop.world().isChunkLoaded(crop.x() >> 4, crop.z() >> 4)) {
        continue;
      }
      BlockStateRef state = crop.state();
      if (!growable(crop.type()) || state.age() < 0 || state.age() >= state.maxAge()) {
        continue;
      }
      if (advance(player, crop, stages)) {
        grown++;
        if (shown++ < getConfig().shownPerPulse) {
          sendCue(player, live.house, 0, 1, crop);
        }
      }
    }
    if (grown > 0) {
      addStat(player, "architect.greenhouse.grown", grown);
    }
  }

  /** One growth step on a crop; berry bushes grow on any soil, so they are stepped here instead of by the crop helper. */
  private boolean advance(PlayerRef player, BlockRef crop, int stages) {
    if (!BERRY_BUSH.equals(crop.type())) {
      return HerbalismGrowables.advance(this, player, crop, stages);
    }
    BlockStateRef state = crop.state();
    if (!HerbalismGrowthPulses.mayGrow(this, player, crop)) {
      return false;
    }
    crop.setState(state.with("age", Integer.toString(Math.min(state.maxAge(), state.age() + stages))), true);
    XpProvenance.recordBonemeal(crop);
    return true;
  }

  // The harvest

  /** Harvests the greenhouse's ripe crops floor by floor, replanting from the drops and handing the produce over. */
  private final class HarvestSweep {
    private final PlayerRef player;
    private final House house;
    private final ItemRef tool;
    private final int cap;
    private final WorldRef world;
    private final HerbalismHarvest harvest;
    private final List<ItemRef> produce = new ArrayList<>();
    private int cursor;
    private int reaped;
    private boolean cued;

    HarvestSweep(PlayerRef player, Live live, ItemRef tool, int cap) {
      this.player = player;
      this.house = live.house;
      this.tool = tool;
      this.cap = cap;
      this.world = AdaptApi.platform().host().world(house.world());
      this.harvest = new HerbalismHarvest(Greenhouse.this, HerbalismReplant.MATERIALS,
          (BlockRef paid) -> !Mutations.farmedHarvest(paid), (PlayerRef p, boolean replanted) -> {
          });
    }

    boolean step() {
      if (!player.isOnline()) {
        return false;
      }
      int dx = house.maxX() - house.minX() + 1;
      int dz = house.maxZ() - house.minZ() + 1;
      int total = house.cells();
      int end = Math.min(total, cursor + Math.max(1, getConfig().harvestCellsPerTick));
      for (; cursor < end && reaped < cap; cursor++) {
        int x = house.minX() + (cursor % dx);
        int z = house.minZ() + ((cursor / dx) % dz);
        int y = house.minY() + (cursor / (dx * dz));
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
          continue;
        }
        BlockRef block = world.blockAt(x, y, z);
        if (growable(block.type()) && HerbalismHarvest.isMature(block) && harvest.harvest(player, block, tool, produce::addAll)) {
          reaped++;
        }
      }
      if (!cued && reaped > 0) {
        cued = true;
        sendCue(player, house, 1, reaped, null);
      }
      if (cursor >= total || reaped >= cap) {
        deliver();
        addStat(player, "architect.greenhouse.harvested", reaped);
        return false;
      }
      return true;
    }

    private void deliver() {
      for (ItemRef stack : produce) {
        for (ItemRef overflow : player.inventory().addItem(stack)) {
          world.dropItemNaturally(player.location().position(), overflow);
        }
      }
      produce.clear();
    }
  }

  private void sendCue(PlayerRef player, House house, int mode, int count, @Nullable BlockRef at) {
    Loc where = at != null ? at.center().add(0D, 0.3D, 0D) : new Loc(AdaptApi.platform().host().world(house.world()),
        house.centerX(), house.minY() + 0.2D, house.centerZ());
    FxArgs args = FxArgs.builder().integer("mode", mode).number("width", house.maxX() - house.minX() + 1)
        .number("depth", house.maxZ() - house.minZ() + 1).number("height", house.maxY() - house.minY() + 1)
        .integer("count", count).build();
    cue(where, new FxCue(ArchitectDeclarations.Cues.GREENHOUSE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          if (mode == 0) {
            fallback.burst(Particles.HAPPY_VILLAGER, 3, 0.35D);
          } else if (mode == 1) {
            fallback.burst(Particles.HAPPY_VILLAGER, Math.min(24, 4 + count / 8), 2.5D)
                .sound(Sounds.BLOCK_CROP_BREAK, 0.9F, 0.9F);
          } else {
            fallback.burst(Particles.HAPPY_VILLAGER, 12, 2.0D).sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 1.2F);
          }
        });
  }

  // Type rules

  private boolean growable(Id type) {
    String[] list = getConfig().pulseAllowList;
    Set<String> cached = allowed;
    if (cached == null || allowedFrom != list) {
      cached = new HashSet<>(List.of(list));
      allowed = cached;
      allowedFrom = list;
    }
    return cached.contains(type.path());
  }

  private static boolean glass(Id type) {
    String path = type.path();
    return path.endsWith("glass") || path.endsWith("glass_pane");
  }

  @ConfigDescription("A room you built with a glass roof grows its crops while you are near and one hoe harvest empties it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest side of the greenhouse, in blocks, at levels 1, 2 and 3.", impact = "Higher values accept wider rooms.")
    int[] sizeXzByLevel = {24, 32, 48};
    @ConfigDoc(value = "Tallest the greenhouse may be, in blocks, at levels 1, 2 and 3.", impact = "Higher values accept taller rooms.")
    int[] sizeYByLevel = {12, 16, 24};
    @ConfigDoc(value = "Random growable spots given a growth step every two seconds, at levels 1, 2 and 3.", impact = "Higher values grow the greenhouse faster.")
    int[] pulseSpotsByLevel = {16, 32, 48};
    @ConfigDoc(value = "Most ripe crops one hoe harvest takes, at levels 1, 2 and 3.", impact = "Higher values empty bigger greenhouses in one stroke.")
    int[] harvestCapByLevel = {256, 512, 1024};
    @ConfigDoc(value = "Greenhouses kept at levels 1, 2 and 3; a new one past the count replaces the oldest.", impact = "Higher values keep more greenhouses.")
    int[] greenhousesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from the greenhouse's middle you must be within for it to grow.", impact = "Higher values grow it from farther away.")
    double ownerRange = 48D;
    @ConfigDoc(value = "Milliseconds after your last move, build, break or harvest that you still count as active.", impact = "Higher values keep it growing while you idle.")
    long activeMillis = 60_000L;
    @ConfigDoc(value = "Share of the roof's blocks that must be glass you placed.", impact = "Higher values demand a more glazed roof.")
    double roofGlassShare = 0.5D;
    @ConfigDoc(value = "Share of the room's closing blocks that must be your own placements.", impact = "Higher values refuse rooms you built less of.")
    double ownedShellShare = 0.5D;
    @ConfigDoc(value = "Blocks below a placed glass block searched for a crop to start the room check from.", impact = "Higher values register from taller roofs.")
    int seedSearchDepth = 12;
    @ConfigDoc(value = "Open cells the room check explores per tick.", impact = "Higher values register sooner but cost more per tick.")
    int cellsPerTick = 512;
    @ConfigDoc(value = "Milliseconds between full checks that the room still holds.", impact = "Higher values notice broken roofs later.")
    long recheckMillis = 60_000L;
    @ConfigDoc(value = "Cells read per pulse while the greenhouse's crops are listed.", impact = "Higher values list a big greenhouse sooner and cost more per pulse.")
    int indexCellsPerPulse = 8192;
    @ConfigDoc(value = "Cells read per tick while a harvest sweeps the greenhouse.", impact = "Higher values finish the harvest sooner and cost more per tick.")
    int harvestCellsPerTick = 4096;
    @ConfigDoc(value = "Most growth stages a spot gets from one pulse when Wildgrowth runs.", impact = "Higher values let Wildgrowth speed the pulse more.")
    int maxStages = 3;
    @ConfigDoc(value = "Grown spots drawn per pulse.", impact = "Higher values show more sparkles.")
    int shownPerPulse = 4;
    @ConfigDoc(value = "Plants that get the growth pulse; row crops and berry bushes only.", impact = "Remove an entry to stop pulsing it.")
    String[] pulseAllowList = {"wheat", "carrots", "potatoes", "beetroots", "nether_wart", "torchflower_crop",
        "pitcher_crop", "sweet_berry_bush"};
  }
}
