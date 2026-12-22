package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Architect, second ability: with a Time in a Bottle in the off hand, a Builder's Wand face or a chalk
 * fill lays copies lent from the future. They cost stored time instead of blocks, drop nothing, break in one hit and
 * fold away from the top down when their time is up.
 */
public final class LentMasonry extends PairAbility<LentMasonry.Config> {
  static final Id CUE = Id.adapt("chronos/lent_masonry");
  static final String JOURNAL = "chronos-architect-lent-masonry";
  private static final int HOTBAR = 9;

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);

  public LentMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().secondsPerBlockByLevel, level), 2), 1);
    statLore(v, Format.duration(lifeMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    terrain.stop();
    super.unregister();
  }

  /** A wand face: the placed block's neighbours along the face get lent copies before the wand pays for real ones. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (!e.canBuild() || !bottled(player)) {
      return;
    }
    ArchitectPlacement wand = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    BlockRef against = e.against();
    BlockFace face = faceBetween(against, e.block());
    if (wand == null || face == null || wand.getActiveLevel(player) <= 0 || !ArchitectPlacement.holding(player)
        || !against.type().equals(e.itemInHand().type()) || !eligible(against.state())) {
      return;
    }
    List<BlockRef> cells = new ArrayList<>(wand.faceCells(player, against, face, against.type(), room(player)));
    cells.remove(e.block());
    lend(player, cells, against.state());
  }

  /** A chalk fill gesture with the bottle in the off hand lends the guide instead of paying for it. */
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ChalkWandItem.WandData wand = ChalkWandItem.read(player.inventory().mainHand());
    if (wand == null || wand.plan().points().isEmpty() || !bottled(player) || !fillHeld(player)) {
      return;
    }
    if (e.hand() == Hand.OFF_HAND) {
      e.setCancelled(true);
      return;
    }
    if (e.hand() != Hand.MAIN_HAND
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)) {
      return;
    }
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (builder == null || chalk == null || builder.getActiveLevel(player) <= 0
        || chalk.getActiveLevel(player) < wand.mode().requiredLevel() || chalk.guide(player, wand).isEmpty()) {
      return;
    }
    e.setCancelled(true);
    BlockStateRef state = hotbarBlock(player);
    if (state == null) {
      ChronosSoundFX.playClockReject(this, player);
      return;
    }
    List<ChalkWandItem.Point> points = ArchitectChalkFill.fill(wand.mode(), wand.plan(),
        builder.preference(player, MasterBuilder.SHAPE), getConfig().wallHeight, 1, chalk.arcRadiusLimit());
    lend(player, ArchitectBuilds.openSpots(player.world(), points, room(player)), state);
  }

  /** Anyone breaks a lent block in one hit; the break still answers to protections, and it drops nothing. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    if (terrain.owns(e.block())) {
      e.setInstaBreak(true);
    }
  }

  private void lend(PlayerRef player, List<BlockRef> cells, BlockStateRef state) {
    int level = getActiveLevel(player);
    double cost = byLevel(getConfig().secondsPerBlockByLevel, level);
    int affordable = cost <= 0D ? cells.size() : (int) Math.floor((AuraKit.stored(player, Hand.OFF_HAND) / cost) + 1.0E-9D);
    int count = Math.min(cells.size(), affordable);
    if (count <= 0) {
      if (!cells.isEmpty()) {
        ChronosSoundFX.playClockReject(this, player);
      }
      return;
    }
    fire(player, null, cells.get(0).location(), false, new Loan(cells.subList(0, count), state, cost));
  }

  @Override
  public Outcome run(BlockUse use) {
    Loan loan = context(Loan.class);
    if (loan == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int lifeTicks = (int) (lifeMillis(use.level()) / 50L);
    int fadeTicks = Math.max(1, getConfig().fadeTicksPerLayer);
    TreeMap<Integer, List<TemporaryTerrain.Lease>> layers = new TreeMap<>(Comparator.reverseOrder());
    Map<Integer, List<BlockRef>> byY = new TreeMap<>();
    for (BlockRef cell : loan.cells()) {
      byY.computeIfAbsent(cell.y(), (Integer ignored) -> new ArrayList<>()).add(cell);
    }
    int laid = 0;
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, getConfig().playerGap, true, false, null);
    int margin = (byY.size() + 2) * fadeTicks;
    for (Map.Entry<Integer, List<BlockRef>> layer : byY.entrySet()) {
      List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
      for (BlockRef cell : layer.getValue()) {
        changes.add(new TemporaryTerrain.BlockChange(cell, loan.state()));
      }
      TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks + margin, rules);
      if (lease != null) {
        layers.computeIfAbsent(layer.getKey(), (Integer ignored) -> new ArrayList<>()).add(lease);
        laid += lease.cells().size();
      }
    }
    if (laid <= 0) {
      return Outcome.MISSED;
    }
    AuraKit.spend(player, Hand.OFF_HAND, loan.cost() * laid);
    addStat(player, "chronos.lent-masonry.blocks", laid);
    placedFx(player, loan, laid);
    Loc anchor = loan.cells().get(0).location();
    shimmer(player, anchor, layers);
    AdaptApi.scheduler().runAt(anchor, () -> fold(player, anchor, layers, true), lifeTicks);
    return Outcome.QUIET;
  }

  private void placedFx(PlayerRef player, Loan loan, int laid) {
    Loc at = loan.cells().get(0).center();
    Id sound = ArchitectBuilds.setSound(loan.state());
    cue(at, new FxCue(CUE, FxArgs.builder().id("sound", sound).number("count", laid).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.6F), 4, 0D, 0.5D, 0D, 0.4D, 0D)
            .sound(sound, 0.8F, 1F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_STEP, 0.3F, 1.2F));
    ChronosCues.packCard(this, at.add(0D, 0.55D, 0D), player, PackLook.SAND_SMALL, SkillMaterial.CHRONOS_AMETHYST,
        0.5D, Quat.IDENTITY, 8);
  }

  /** One lent block in eight catches a faint amethyst glint, refreshed while the loan stands. */
  private void shimmer(PlayerRef player, Loc anchor, TreeMap<Integer, List<TemporaryTerrain.Lease>> layers) {
    boolean live = false;
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (List<TemporaryTerrain.Lease> leases : layers.values()) {
      for (TemporaryTerrain.Lease lease : leases) {
        if (!lease.live()) {
          continue;
        }
        live = true;
        for (BlockRef cell : lease.cells()) {
          if (random.nextInt(Math.max(1, getConfig().shimmerOneIn)) == 0) {
            Fx.now(this, cell.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
                .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.5F), 1, 0D, 0.5D, 0D, 0.3D, 0D);
          }
        }
      }
    }
    if (live) {
      AdaptApi.scheduler().runAt(anchor, () -> shimmer(player, anchor, layers), Math.max(1, getConfig().shimmerTicks));
    }
  }

  /** The top layer goes first, each block in its own break dust, with one soft chime for the whole loan. */
  private void fold(PlayerRef player, Loc anchor, TreeMap<Integer, List<TemporaryTerrain.Lease>> layers,
                    boolean first) {
    Map.Entry<Integer, List<TemporaryTerrain.Lease>> top = layers.pollFirstEntry();
    if (top == null) {
      return;
    }
    if (first) {
      Fx.now(this, anchor, FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 0.8F);
    }
    for (TemporaryTerrain.Lease lease : top.getValue()) {
      for (BlockRef cell : lease.cells()) {
        Fx.now(this, cell.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
            .particle(Particles.blockCrack(cell.state()), 4, 0D, 0D, 0D, 0.3D, 0.02D);
      }
      lease.release();
    }
    if (!layers.isEmpty()) {
      AdaptApi.scheduler().runAt(anchor, () -> fold(player, anchor, layers, false), Math.max(1, getConfig().fadeTicksPerLayer));
    }
  }

  private boolean bottled(PlayerRef player) {
    return ChronoTimeBottle.isBindableItem(player.inventory().offHand()) && getActiveLevel(player) > 0
        && AuraKit.bottles(player);
  }

  /** Master Builder's fill gesture: its binding where keys are reported, else sneaking. */
  private static boolean fillHeld(PlayerRef player) {
    return !BindingRoute.vanilla(player, ArchitectDeclarations.BIND_CHALK_FILL)
        ? BindingRoute.down(player, ArchitectDeclarations.BIND_CHALK_FILL) : player.isSneaking();
  }

  private int room(PlayerRef player) {
    return Math.max(0, byLevel(getConfig().maxStandingByLevel, getActiveLevel(player)) - terrain.live(player));
  }

  /** The leftmost hotbar stack that may be lent. */
  private @Nullable BlockStateRef hotbarBlock(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      BlockStateRef state = item == null || item.isEmpty() ? null : ArchitectBuilds.placedState(item);
      if (state != null && eligible(state)) {
        return state;
      }
    }
    return null;
  }

  /**
   * A full, solid, opaque building block of ordinary hardness that cannot fall, tick, grow, spread, be sheared or be
   * harvested, and holds no block entity.
   */
  boolean eligible(BlockStateRef state) {
    Id type = state.type();
    ItemOps items = AdaptApi.platform().host().items();
    float hardness = items.blockHardness(type);
    if (state.isAir() || !state.isSolid() || !items.isOccluding(type) || hardness <= 0F
        || hardness >= getConfig().maxHardness || items.hasBlockEntity(type)) {
      return false;
    }
    String path = type.path();
    for (String refused : getConfig().refusedBlocks) {
      if (path.equals(refused)) {
        return false;
      }
    }
    for (String part : getConfig().refusedParts) {
      if (path.contains(part)) {
        return false;
      }
    }
    return true;
  }

  private static @Nullable BlockFace faceBetween(BlockRef from, BlockRef to) {
    for (BlockFace face : BlockFace.values()) {
      if (face.dx() == to.x() - from.x() && face.dy() == to.y() - from.y() && face.dz() == to.z() - from.z()) {
        return face;
      }
    }
    return null;
  }

  private long lifeMillis(int level) {
    return (long) (byLevel(getConfig().lifetimeMinutesByLevel, level) * 60_000D);
  }

  private record Loan(List<BlockRef> cells, BlockStateRef state, double cost) {
  }

  @ConfigDescription("With a Time in a Bottle in the off hand, Architect placements lay lent blocks that cost stored time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored bottle seconds each lent block costs at levels 1, 2 and 3.", impact = "Lower values lend more blocks per bottle.")
    double[] secondsPerBlockByLevel = {0.5D, 0.35D, 0.25D};
    @ConfigDoc(value = "How long lent blocks stand at levels 1, 2 and 3, in minutes.", impact = "Higher values keep bridges and walls up longer.")
    double[] lifetimeMinutesByLevel = {2D, 4D, 8D};
    @ConfigDoc(value = "Most lent blocks standing at once at levels 1, 2 and 3.", impact = "Higher values allow larger lent builds.")
    int[] maxStandingByLevel = {256, 512, 1024};
    @ConfigDoc(value = "No lent block is laid this close to another player, in blocks.", impact = "Higher values keep lent walls farther from other players.")
    int playerGap = 4;
    @ConfigDoc(value = "Blocks this hard or harder are never lent.", impact = "Higher values allow tougher blocks to be lent.")
    float maxHardness = 50F;
    @ConfigDoc(value = "Layers a chalk wall fill stacks when lent.", impact = "Higher values lend taller walls.")
    int wallHeight = 4;
    @ConfigDoc(value = "Ticks between two layers folding away when a loan ends.", impact = "Higher values fold slower.")
    int fadeTicksPerLayer = 4;
    @ConfigDoc(value = "Ticks between two amethyst glints on standing lent blocks.", impact = "Lower values glint more often.")
    int shimmerTicks = 60;
    @ConfigDoc(value = "One standing lent block in this many glints each time.", impact = "Lower values glint more blocks.")
    int shimmerOneIn = 8;
    @ConfigDoc(value = "Block ids never lent: they fall, tick, grow, spread, can be sheared or harvested, or store items.", impact = "Remove an id to allow lending it.")
    String[] refusedBlocks = {"sand", "red_sand", "gravel", "anvil", "chipped_anvil", "damaged_anvil",
        "dragon_egg", "grass_block", "mycelium", "podzol", "moss_block", "pumpkin", "carved_pumpkin", "melon",
        "beehive", "bee_nest", "sugar_cane", "bamboo", "cactus", "kelp", "dried_kelp_block", "hay_block", "farmland",
        "budding_amethyst", "crimson_nylium", "warped_nylium", "sculk", "sculk_catalyst", "snow_block", "slime_block",
        "honey_block", "bone_block", "tnt", "note_block", "redstone_lamp", "observer", "piston", "sticky_piston",
        "target", "iron_block", "gold_block", "diamond_block", "emerald_block", "lapis_block", "redstone_block",
        "coal_block", "netherite_block", "raw_iron_block", "raw_gold_block", "raw_copper_block", "quartz_block",
        "amethyst_block", "glowstone", "sea_lantern", "magma_block", "bedrock", "barrier", "obsidian", "crying_obsidian",
        "reinforced_deepslate", "end_portal_frame"};
    @ConfigDoc(value = "Parts of block ids never lent: ores, copper, powders, leaves, saplings, ice and the like.", impact = "Remove a part to allow lending those blocks.")
    String[] refusedParts = {"_ore", "copper", "concrete_powder", "leaves", "sapling", "ice", "suspicious",
        "shulker", "infested", "_wart_block", "mushroom_block"};
  }
}
