package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Architect, second ability: four living palettes for Wrecking Hand's replace brush. Meadow greens
 * dirt tops and dots grass with flowers, Moss lays moss on stone tops and glow lichen in the dark, Overgrown hangs vines
 * and leaf sprigs from walls and mosses tops, Ruin turns stone bricks and cobble mossy or cracked in a noise pattern.
 * Paid in bone meal per block changed; Wrecking Hand paces, checks, journals and undoes the stroke.
 */
public final class Overgrowth extends PairAbility<Overgrowth.Config> {
  static final String CUE = "overgrowth";
  static final List<Id> PALETTES = List.of(Id.adapt("herbalism/palette/meadow"), Id.adapt("herbalism/palette/moss"),
      Id.adapt("herbalism/palette/overgrown"), Id.adapt("herbalism/palette/ruin"));
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");
  private static final Id GRASS_BLOCK = Id.minecraft("grass_block");
  private static final Id MOSS_BLOCK = Id.minecraft("moss_block");
  private static final Id MOSS_CARPET = Id.minecraft("moss_carpet");
  private static final Id GLOW_LICHEN = Id.minecraft("glow_lichen");
  private static final Id VINE = Id.minecraft("vine");
  private static final Id MOSS_SOUND = Id.minecraft("block.moss.place");
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
  private static final List<BlockFace> FACES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST);
  private static final Map<BlockFace, String> FACING_BACK = Map.of(BlockFace.NORTH, "south", BlockFace.SOUTH, "north",
      BlockFace.EAST, "west", BlockFace.WEST, "east", BlockFace.UP, "down", BlockFace.DOWN, "up");
  private final Map<UUID, Stroke> strokes = playerState();
  private final List<Subscription> registered = new ArrayList<>();

  public Overgrowth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
    requires(WreckingHand.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerBoneMealByLevel, level), 1);
    statLore(v, byLevel(getConfig().depthByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    for (int index = 0; index < PALETTES.size(); index++) {
      registered.add(WreckingHand.palette(new Palette(PALETTES.get(index), index)));
    }
  }

  @Override
  public void unregister() {
    for (Subscription subscription : registered) {
      subscription.cancel();
    }
    registered.clear();
    strokes.clear();
    super.unregister();
  }

  /**
   * Sneak and right-click the air with bone meal to step through the living palettes and back to the off-hand block.
   * Runs before Wrecking Hand's undo click, which the same gesture would otherwise reach.
   */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || held == null || held.isEmpty() || !BONE_MEAL.equals(held.type()) || getActiveLevel(player) <= 0
        || !requirementsMet(player)) {
      return;
    }
    e.setCancelled(true);
    WreckingHand.PaletteHook chosen = WreckingHand.chosenPalette(player);
    int index = chosen == null ? -1 : PALETTES.indexOf(chosen.id());
    Id next = index + 1 < PALETTES.size() ? PALETTES.get(index + 1) : null;
    WreckingHand.choosePalette(player, next);
    String name = next == null ? "palette_off" : "palette_" + next.path().substring(next.path().lastIndexOf('/') + 1);
    HudStatus.show(player, TextFormat.GREEN + Text.key(getLocalizationKey() + "." + name).resolve());
  }

  /** What palette {@code index} makes of {@code block} for {@code player}, or null to leave it. */
  @Nullable BlockChange transform(int index, PlayerRef player, BlockRef block, long seed) {
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player) || block.isAir()) {
      return null;
    }
    BlockChange change = switch (index) {
      case 0 -> meadow(block, seed);
      case 1 -> moss(block, seed);
      case 2 -> overgrown(block, seed);
      default -> ruin(block, seed, level);
    };
    if (change == null || !canBlockBreak(player, change.block().location()) || !canBlockPlace(player, change.block().location())) {
      return null;
    }
    Stroke stroke = strokes.get(player.uuid());
    long now = AdaptApi.clock().millis();
    if (stroke == null || now - stroke.started > getConfig().strokeMillis) {
      stroke = new Stroke(index, now);
      strokes.put(player.uuid(), stroke);
    }
    stroke.changes.add(new Change(change.block(), change.block().state(), change.state()));
    return change;
  }

  private @Nullable BlockChange meadow(BlockRef block, long seed) {
    BlockRef above = block.relative(BlockFace.UP);
    if (!above.isAir()) {
      return null;
    }
    if (getConfig().meadowSoil.contains(block.type().path())) {
      return new BlockChange(block, state(GRASS_BLOCK));
    }
    if (!GRASS_BLOCK.equals(block.type()) || noise(seed, block, 1) >= getConfig().meadowFlowerDensity) {
      return null;
    }
    boolean grass = hash(seed, block, 2) < getConfig().meadowGrassShare;
    Id plant = grass ? Id.minecraft("short_grass") : pick(flowers(block.biome()), hash(seed, block, 3));
    return plant == null ? null : new BlockChange(above, state(plant));
  }

  private @Nullable BlockChange moss(BlockRef block, long seed) {
    if (!getConfig().stoneTops.contains(block.type().path())) {
      return null;
    }
    BlockRef above = block.relative(BlockFace.UP);
    if (above.isAir()) {
      return noise(seed, block, 4) < getConfig().mossBlockShare ? new BlockChange(block, state(MOSS_BLOCK))
          : new BlockChange(above, state(MOSS_CARPET));
    }
    for (BlockFace face : FACES) {
      BlockRef side = block.relative(face);
      if (side.isAir() && side.lightLevel() <= getConfig().darkLight && noise(seed, side, 5) < getConfig().lichenDensity) {
        return new BlockChange(side, state(GLOW_LICHEN).with(FACING_BACK.get(face), "true"));
      }
    }
    return null;
  }

  private @Nullable BlockChange overgrown(BlockRef block, long seed) {
    if (!block.isSolid()) {
      return null;
    }
    BlockRef above = block.relative(BlockFace.UP);
    if (above.isAir() && noise(seed, block, 6) < getConfig().overgrownTopDensity) {
      return new BlockChange(above, state(MOSS_CARPET));
    }
    for (BlockFace face : SIDES) {
      BlockRef side = block.relative(face);
      if (!side.isAir() || noise(seed, side, 7) >= getConfig().vineDensity) {
        continue;
      }
      if (hash(seed, side, 8) < getConfig().sprigShare) {
        return new BlockChange(side, state(Id.minecraft(getConfig().sprigLeaves)).with("persistent", "true"));
      }
      return new BlockChange(side, state(VINE).with(FACING_BACK.get(face), "true"));
    }
    return null;
  }

  private @Nullable BlockChange ruin(BlockRef block, long seed, int level) {
    String path = block.type().path();
    for (String entry : getConfig().ruinSwaps) {
      int split = entry.indexOf('=');
      if (split <= 0 || !entry.substring(0, split).equals(path)) {
        continue;
      }
      if (!exposed(block, byLevel(getConfig().depthByLevel, level)) || noise(seed, block, 9) >= byLevel(getConfig().ruinDensityByLevel, level)) {
        return null;
      }
      String[] choices = entry.substring(split + 1).split(",");
      String to = choices[(int) Math.min(choices.length - 1, Math.floor(hash(seed, block, 10) * choices.length))];
      BlockStateRef swapped = state(Id.minecraft(to));
      for (Map.Entry<String, String> property : block.state().properties().entrySet()) {
        if (swapped.property(property.getKey()) != null || swapped.properties().isEmpty()) {
          swapped = swapped.with(property.getKey(), property.getValue());
        }
      }
      return new BlockChange(block, swapped);
    }
    return null;
  }

  /** Whether an air cell lies within {@code depth} blocks of {@code block} along any axis. */
  private static boolean exposed(BlockRef block, int depth) {
    for (BlockFace face : FACES) {
      for (int step = 1; step <= depth; step++) {
        BlockRef next = block.relative(face, step);
        if (next.isAir()) {
          return true;
        }
        if (!next.isSolid()) {
          break;
        }
      }
    }
    return false;
  }

  private List<String> flowers(Id biome) {
    String path = biome.path();
    for (String entry : getConfig().biomeFlowers) {
      int split = entry.indexOf('=');
      if (split > 0 && entry.substring(0, split).equals(path)) {
        return List.of(entry.substring(split + 1).split(","));
      }
    }
    return getConfig().meadowFlowers;
  }

  private static @Nullable Id pick(List<String> choices, double roll) {
    if (choices.isEmpty()) {
      return null;
    }
    return Id.minecraft(choices.get((int) Math.min(choices.size() - 1, Math.floor(roll * choices.size()))).trim());
  }

  private static BlockStateRef state(Id type) {
    return AdaptApi.platform().host().items().blockState(type);
  }

  /** Bone meal a stroke of {@code changed} blocks costs, and the stroke's fire when the player carries it. */
  int cost(PlayerRef player, int changed) {
    int level = Math.max(1, getActiveLevel(player));
    int cost = (int) Math.ceil(changed / (double) Math.max(1, byLevel(getConfig().blocksPerBoneMealByLevel, level)));
    Stroke stroke = strokes.remove(player.uuid());
    if (stroke != null && carried(player) >= cost) {
      stroke.cost = cost;
      fire(player, null, stroke.center(player), false, stroke);
    }
    return cost;
  }

  private static int carried(PlayerRef player) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      count += item != null && !item.isEmpty() && BONE_MEAL.equals(item.type()) ? item.amount() : 0;
    }
    return count;
  }

  @Override
  public Outcome run(BlockUse use) {
    Stroke stroke = context(Stroke.class);
    PlayerRef player = use.player();
    if (stroke == null || stroke.changes.isEmpty()) {
      return Outcome.MISSED;
    }
    addStat(player, "herbalism.overgrowth.blocks", stroke.changes.size());
    addStat(player, "herbalism.overgrowth.bone-meal", stroke.cost);
    Loc center = stroke.center(player);
    Vec3 half = stroke.halfSize();
    int blocks = stroke.changes.size();
    FxArgs args = FxArgs.builder().integer("palette", stroke.palette).integer("blocks", blocks).vector("size", half).build();
    HerbalismFidelity.cue(this, center, CUE, args, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.COMPOSTER, Math.min(getConfig().fallbackPuffs, 4 + blocks / 3), half.x(), half.y(), half.z(), 0D, 0.01D)
            .particle(Particles.SPORE_BLOSSOM_AIR, Math.min(getConfig().fallbackPuffs, 2 + blocks / 6), half.x(), half.y(), half.z(), 0D, 0.01D)
            .sound(MOSS_SOUND, 0.8F, 1.0F));
    List<Change> changes = List.copyOf(stroke.changes);
    AdaptApi.scheduler().runAt(center, () -> record(player, changes), changes.size() + 2L);
    return Outcome.QUIET;
  }

  /**
   * Records each change that took as an Architect build in {@link GrownLedger}: a block grown into an empty cell gives
   * nothing back when erased, and a block changed in place gives back the block it was, never the weathered one.
   */
  private void record(PlayerRef player, List<Change> changes) {
    for (Change change : changes) {
      BlockRef block = change.block();
      if (!block.type().equals(change.after().type()) || GrownLedger.build(block) != null) {
        continue;
      }
      Id before = change.before().isAir() ? null : change.before().placementItem();
      List<ItemRef> paid = before == null ? List.of() : List.of(AdaptApi.platform().host().items().create(before, 1));
      GrownLedger.recordBuild(block, player.uuid(), getId(), paid);
    }
  }

  /** Smooth 3D value noise in [0, 1) at the block, so weathering comes in patches rather than a grid. */
  double noise(long seed, BlockRef block, int channel) {
    double scale = Math.max(0.5D, getConfig().noiseScale);
    double x = block.x() / scale;
    double y = block.y() / scale;
    double z = block.z() / scale;
    int x0 = (int) Math.floor(x);
    int y0 = (int) Math.floor(y);
    int z0 = (int) Math.floor(z);
    double fx = smooth(x - x0);
    double fy = smooth(y - y0);
    double fz = smooth(z - z0);
    long salted = seed + channel * 0x632BE59BD9B4E019L;
    double total = 0D;
    for (int corner = 0; corner < 8; corner++) {
      int dx = corner & 1;
      int dy = (corner >> 1) & 1;
      int dz = (corner >> 2) & 1;
      double weight = (dx == 1 ? fx : 1D - fx) * (dy == 1 ? fy : 1D - fy) * (dz == 1 ? fz : 1D - fz);
      total += weight * lattice(salted, x0 + dx, y0 + dy, z0 + dz);
    }
    return total;
  }

  private static double hash(long seed, BlockRef block, int channel) {
    return lattice(seed + channel * 0x632BE59BD9B4E019L, block.x(), block.y(), block.z());
  }

  private static double smooth(double t) {
    return t * t * (3D - 2D * t);
  }

  private static double lattice(long seed, int x, int y, int z) {
    long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
    h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
    h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
    h ^= h >>> 33;
    return (h >>> 11) * 0x1.0p-53;
  }

  /** One planned change: the block, what it held when planned and what the palette puts there. */
  private record Change(BlockRef block, BlockStateRef before, BlockStateRef after) {
  }

  /** The changes one stroke planned, for its cost, cue and ledger records. */
  private static final class Stroke {
    private final int palette;
    private final long started;
    private final List<Change> changes = new ArrayList<>();
    private int cost;

    Stroke(int palette, long started) {
      this.palette = palette;
      this.started = started;
    }

    Loc center(PlayerRef player) {
      if (changes.isEmpty()) {
        return player.location();
      }
      double x = 0D;
      double y = 0D;
      double z = 0D;
      for (Change change : changes) {
        x += change.block().x() + 0.5D;
        y += change.block().y() + 0.5D;
        z += change.block().z() + 0.5D;
      }
      int count = changes.size();
      return new Loc(changes.getFirst().block().world(), x / count, y / count, z / count);
    }

    Vec3 halfSize() {
      int minX = Integer.MAX_VALUE;
      int minY = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxY = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;
      for (Change change : changes) {
        BlockRef block = change.block();
        minX = Math.min(minX, block.x());
        minY = Math.min(minY, block.y());
        minZ = Math.min(minZ, block.z());
        maxX = Math.max(maxX, block.x());
        maxY = Math.max(maxY, block.y());
        maxZ = Math.max(maxZ, block.z());
      }
      return new Vec3((maxX - minX + 1) / 2D, (maxY - minY + 1) / 2D, (maxZ - minZ + 1) / 2D);
    }
  }

  private final class Palette implements WreckingHand.PaletteHook {
    private final Id id;
    private final int index;

    Palette(Id id, int index) {
      this.id = id;
      this.index = index;
    }

    @Override
    public Id id() {
      return id;
    }

    @Override
    public @Nullable BlockChange transform(PlayerRef player, BlockRef block, long noiseSeed) {
      return Overgrowth.this.transform(index, player, block, noiseSeed);
    }

    @Override
    public int cost(PlayerRef player, int changed) {
      return Overgrowth.this.cost(player, changed);
    }
  }

  @ConfigDescription("Living palettes for Wrecking Hand's replace brush that weather a build, paid in bone meal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks changed per bone meal at levels 1, 2 and 3.", impact = "Higher values make weathering cheaper.")
    int[] blocksPerBoneMealByLevel = {4, 6, 8};
    @ConfigDoc(value = "Share of exposed stone bricks and cobble Ruin swaps at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values ruin more of a wall per stroke.")
    double[] ruinDensityByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "How deep into a wall Ruin reaches from an open face at levels 1, 2 and 3, in blocks.", impact = "Higher values weather thick walls through.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Size of the weathering patches, in blocks.", impact = "Higher values give larger, softer patches.")
    double noiseScale = 3D;
    @ConfigDoc(value = "Blocks Meadow turns to grass when their top is open.", impact = "Adding blocks lets more soils green over.")
    List<String> meadowSoil = new ArrayList<>(List.of("dirt", "coarse_dirt", "rooted_dirt"));
    @ConfigDoc(value = "Share of open grass tops Meadow plants, from 0 to 1.", impact = "Higher values make denser meadows.")
    double meadowFlowerDensity = 0.45D;
    @ConfigDoc(value = "Share of Meadow plantings that are short grass rather than flowers, from 0 to 1.", impact = "Higher values give grassier meadows.")
    double meadowGrassShare = 0.5D;
    @ConfigDoc(value = "Flowers Meadow plants where no biome entry matches.", impact = "Changes the default meadow mix.")
    List<String> meadowFlowers = new ArrayList<>(List.of("dandelion", "poppy", "oxeye_daisy", "azure_bluet", "cornflower"));
    @ConfigDoc(value = "Flowers per biome, as biome=flower,flower. Only flowers bone meal can make.", impact = "Makes meadows match their biome.")
    List<String> biomeFlowers = new ArrayList<>(List.of(
        "flower_forest=allium,azure_bluet,cornflower,lily_of_the_valley,oxeye_daisy,red_tulip,orange_tulip,white_tulip,pink_tulip",
        "meadow=allium,azure_bluet,cornflower,dandelion,oxeye_daisy,poppy",
        "swamp=blue_orchid", "plains=dandelion,poppy,azure_bluet,oxeye_daisy,cornflower",
        "sunflower_plains=dandelion,poppy,azure_bluet,oxeye_daisy,cornflower", "forest=dandelion,poppy,lily_of_the_valley"));
    @ConfigDoc(value = "Blocks Moss treats as stone and cobble tops.", impact = "Adding blocks lets moss cover more materials.")
    List<String> stoneTops = new ArrayList<>(List.of("stone", "cobblestone", "stone_bricks", "mossy_cobblestone",
        "mossy_stone_bricks", "cracked_stone_bricks", "andesite", "diorite", "granite", "deepslate", "cobbled_deepslate",
        "tuff", "smooth_stone"));
    @ConfigDoc(value = "Share of open stone tops Moss turns into moss blocks instead of carpeting, from 0 to 1.", impact = "Higher values give thicker moss.")
    double mossBlockShare = 0.35D;
    @ConfigDoc(value = "Brightest light a face may have for Moss to grow glow lichen on it.", impact = "Higher values put lichen in brighter spots.")
    int darkLight = 7;
    @ConfigDoc(value = "Share of dark faces Moss grows glow lichen on, from 0 to 1.", impact = "Higher values light dark walls more.")
    double lichenDensity = 0.5D;
    @ConfigDoc(value = "Share of open tops Overgrown carpets with moss, from 0 to 1.", impact = "Higher values moss more of the tops.")
    double overgrownTopDensity = 0.5D;
    @ConfigDoc(value = "Share of open wall faces Overgrown hangs growth on, from 0 to 1.", impact = "Higher values hang more vines.")
    double vineDensity = 0.55D;
    @ConfigDoc(value = "Share of hung growth that is a leaf sprig instead of a vine, from 0 to 1.", impact = "Higher values give leafier walls.")
    double sprigShare = 0.2D;
    @ConfigDoc(value = "Leaves used for sprigs, placed persistent so they never decay.", impact = "Changes the sprig look.")
    String sprigLeaves = "azalea_leaves";
    @ConfigDoc(value = "Ruin swaps, as block=choice,choice; a choice keeps the block's shape.", impact = "Adding entries lets Ruin weather more blocks.")
    List<String> ruinSwaps = new ArrayList<>(List.of("stone_bricks=mossy_stone_bricks,cracked_stone_bricks",
        "cobblestone=mossy_cobblestone", "stone_brick_stairs=mossy_stone_brick_stairs",
        "stone_brick_slab=mossy_stone_brick_slab", "stone_brick_wall=mossy_stone_brick_wall",
        "cobblestone_stairs=mossy_cobblestone_stairs", "cobblestone_slab=mossy_cobblestone_slab",
        "cobblestone_wall=mossy_cobblestone_wall", "deepslate_bricks=cracked_deepslate_bricks",
        "deepslate_tiles=cracked_deepslate_tiles", "polished_blackstone_bricks=cracked_polished_blackstone_bricks"));
    @ConfigDoc(value = "How long after its first block a stroke is still gathering blocks, in milliseconds.", impact = "Only guards against a stroke that never reached its cost.")
    long strokeMillis = 1_000L;
    @ConfigDoc(value = "Most growth particles the plain view shows per stroke.", impact = "Higher values show big strokes more busily.")
    int fallbackPuffs = 24;
  }
}
