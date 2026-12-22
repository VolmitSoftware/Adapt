package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Architect, third ability: blocks you laid with an Architect tool that an explosion, fire or a mob
 * destroys drop nothing and grow back in place after a delay. Living blocks regrow free; every other block takes one of
 * itself from your Master Builder supply. Each block is tracked as a {@link GrownLedger} build record, which a player
 * allowed to break the block ends for good.
 */
public final class LivingMortar extends PairAbility<LivingMortar.Config> {
  static final String CUE = "living_mortar";
  private static final Set<Id> BUILDERS = Set.of(ArchitectPlacement.ID, MasterBuilder.ID, ArchitectChalkLine.ID,
      Skyhook.ID, WreckingHand.ID);
  private static final Id AIR = Id.minecraft("air");
  private final MutationStore.PlayerSlot<Integer> tracked = MutationStore.player(this, "tracked", DataCodecs.INT, 8);
  private final Map<UUID, Double> nextSlot = new ConcurrentHashMap<>();
  private final Map<BlockRef, UUID> breaking = new ConcurrentHashMap<>();
  private Subscription placed = Subscription.NONE;

  public LivingMortar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mossy_stone_bricks"));
    requires(MasterBuilder.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().regrowMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().trackedCapByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    placed = BuildBatches.onPlaced(this::placed);
  }

  @Override
  public void unregister() {
    placed.cancel();
    placed = Subscription.NONE;
    nextSlot.clear();
    breaking.clear();
    super.unregister();
  }

  /** Tracks what a paid Architect tool batch laid for a player with this ability, up to their cap. */
  private void placed(BuildBatch batch, BuildResult result) {
    PlayerRef player = batch.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !batch.paid() || !BUILDERS.contains(batch.owner().getId()) || !requirementsMet(player)) {
      return;
    }
    int count = tracked.getOr(player, () -> 0);
    int cap = byLevel(getConfig().trackedCapByLevel, level);
    for (BlockRef block : result.blocks()) {
      if (count >= cap) {
        break;
      }
      BlockStateRef state = block.state();
      Id item = state.placementItem();
      if (block.isAir() || item == null || excluded(block, state) || GrownLedger.build(block) != null) {
        continue;
      }
      GrownLedger.recordBuild(block, player.uuid(), batch.owner().getId(),
          List.of(AdaptApi.platform().host().items().create(item, 1)));
      count++;
    }
    tracked.set(player, count);
  }

  /** Whether a block never regrows: containers, two-block pieces, redstone parts and the configured list. */
  boolean excluded(BlockRef block, BlockStateRef state) {
    String path = state.type().path();
    if (block.container() != null || state.property("half") != null || state.property("part") != null
        || getConfig().excludedBlocks.contains(path)) {
      return true;
    }
    for (String suffix : getConfig().excludedSuffixes) {
      if (path.endsWith(suffix)) {
        return true;
      }
    }
    return false;
  }

  /** Whether a block regrows free, as a plant would. */
  boolean living(Id type) {
    String path = type.path();
    if (HerbalismParts.isPlant(type) || getConfig().livingBlocks.contains(path)) {
      return true;
    }
    for (String suffix : getConfig().livingSuffixes) {
      if (path.endsWith(suffix) && !path.startsWith("stripped_")) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    if (!e.isCancelled()) {
      e.blocks().removeAll(destroy(e.blocks(), e.location(), slow(e.entity())));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    if (!e.isCancelled()) {
      e.blocks().removeAll(destroy(e.blocks(), e.block().center(), false));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBurnEvent e) {
    if (!e.isCancelled() && !destroy(List.of(e.block()), e.block().center(), false).isEmpty()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent e) {
    if (!e.isCancelled() && e.entity() instanceof LivingRef && !(e.entity() instanceof PlayerRef) && e.to().isAir()
        && !destroy(List.of(e.block()), e.block().center(), slow(e.entity())).isEmpty()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void breaking(BlockBreakEvent e) {
    GrownLedger.Build build = GrownLedger.build(e.block());
    if (build != null) {
      breaking.put(e.block(), build.owner());
    }
  }

  /** A player allowed to break a tracked block ends it for good: the vanilla break stands and the record is gone. */
  @Handle(priority = EventPriority.MONITOR)
  public void broken(BlockBreakEvent e) {
    UUID owner = breaking.remove(e.block());
    if (owner == null || e.isCancelled()) {
      return;
    }
    GrownLedger.forget(e.block());
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player != null && player.isOnline()) {
      untrack(player);
    }
  }

  private void untrack(PlayerRef player) {
    tracked.set(player, Math.max(0, tracked.getOr(player, () -> 0) - 1));
  }

  private boolean slow(@Nullable EntityRef entity) {
    return entity != null && getConfig().slowSources.contains(entity.type().path());
  }

  /**
   * Takes every tracked block of an online owner out of {@code blocks}: each is cleared without drops and queued to
   * regrow, edges first. Returns the blocks taken.
   */
  List<BlockRef> destroy(List<BlockRef> blocks, Loc center, boolean slow) {
    List<Regrowth> taken = new ArrayList<>();
    for (BlockRef block : blocks) {
      GrownLedger.Build build = GrownLedger.build(block);
      if (build == null || block.isAir()) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(build.owner());
      BlockStateRef state = block.state();
      if (owner == null || !owner.isOnline() || !owner.world().uid().equals(block.world().uid())
          || getActiveLevel(owner) <= 0 || !requirementsMet(owner) || excluded(block, state)) {
        continue;
      }
      taken.add(new Regrowth(block, state, owner.uuid(), build.tool(), build.paid(), living(state.type()), slow,
          block.center().distanceSquared(center)));
    }
    taken.sort(Comparator.comparingDouble(Regrowth::distance).reversed());
    List<BlockRef> cleared = new ArrayList<>(taken.size());
    for (Regrowth regrowth : taken) {
      BlockRef block = regrowth.block();
      GrownLedger.forget(block);
      block.setType(AIR, false);
      XpProvenance.forgetPlacement(block);
      cleared.add(block);
      PlayerRef owner = AdaptApi.platform().host().player(regrowth.owner());
      if (owner != null) {
        queue(owner, regrowth, delayTicks(owner, regrowth));
      }
    }
    return cleared;
  }

  /** The wait before a destroyed block first tries to grow back, in ticks. */
  private double delayTicks(PlayerRef owner, Regrowth regrowth) {
    int level = Math.max(1, getActiveLevel(owner));
    return byLevel(getConfig().regrowMillisByLevel, level) / 50D * (regrowth.slow() ? getConfig().slowFactor : 1D);
  }

  /** Schedules a regrowth after {@code delay} ticks, spaced so one owner regrows at most {@code perSecond} a second. */
  private void queue(PlayerRef owner, Regrowth regrowth, double delay) {
    double now = AdaptApi.clock().tick();
    double due = Math.max(now + delay, nextSlot.getOrDefault(owner.uuid(), 0D));
    nextSlot.put(owner.uuid(), due + 20D / Math.max(1, getConfig().perSecond));
    long ticks = Math.max(1L, (long) Math.ceil(due - now));
    AdaptApi.scheduler().runEntity(owner, () -> regrow(owner, regrowth), ticks);
  }

  private void regrow(PlayerRef owner, Regrowth regrowth) {
    if (!owner.isOnline() || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, regrowth.block().center(), false, regrowth);
  }

  @Override
  public Outcome run(BlockUse use) {
    Regrowth regrowth = context(Regrowth.class);
    PlayerRef owner = use.player();
    if (regrowth == null) {
      return Outcome.MISSED;
    }
    BlockRef block = regrowth.block();
    if (!owner.world().uid().equals(block.world().uid()) || !open(block)) {
      return Outcome.MISSED;
    }
    ItemRef paid = null;
    if (!regrowth.living()) {
      MasterBuilder builder = PairAbility.owned(MasterBuilder.ID, MasterBuilder.class);
      Id item = regrowth.state().placementItem();
      paid = builder == null || item == null ? null : builder.supply(owner, item);
      if (paid == null) {
        retry(owner, regrowth);
        return Outcome.MISSED;
      }
    }
    addStat(owner, "herbalism.living-mortar.regrown", 1);
    show(owner, regrowth);
    ItemRef spent = paid;
    AdaptApi.scheduler().runAt(block.location(), () -> place(owner, regrowth, spent), getConfig().growTicks);
    return Outcome.QUIET;
  }

  /** Waits for the supply to hold the block, then gives up and lets the record go. */
  private void retry(PlayerRef owner, Regrowth regrowth) {
    if (regrowth.attempts() + 1 >= getConfig().supplyAttempts) {
      untrack(owner);
      return;
    }
    queue(owner, regrowth.retried(), getConfig().supplyRetryTicks);
  }

  private void place(PlayerRef owner, Regrowth regrowth, @Nullable ItemRef paid) {
    BlockRef block = regrowth.block();
    if (!owner.isOnline() || !open(block) || !canBlockPlace(owner, block.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(owner, block)) {
      if (paid != null) {
        BuildPayment.give(owner, List.of(paid));
      }
      untrack(owner);
      return;
    }
    block.setState(regrowth.state(), false);
    XpProvenance.recordPlacement(block, owner);
    GrownLedger.recordBuild(block, owner.uuid(), regrowth.tool(), regrowth.paid());
  }

  private static boolean open(BlockRef block) {
    return block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4) && (block.isAir() || block.isReplaceable());
  }

  /** The block grows from its centre: a scaling block on the mod tier, a growing block display on the others. */
  private void show(PlayerRef owner, Regrowth regrowth) {
    BlockRef block = regrowth.block();
    Id type = regrowth.state().type();
    Id sound = placeSound(regrowth.state());
    int grow = (int) getConfig().growTicks;
    FxArgs args = FxArgs.builder().id("block", type).id("sound", sound).integer("ticks", grow).build();
    HerbalismFidelity.cue(this, block.center(), CUE, args, FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.dust(SkillMaterial.HERBALISM_ROOT, 0.8F), 3, 0D, -0.45D, 0D, 0.35D, 0.01D)
              .particle(Particles.blockCrack(regrowth.state()), 4, 0D, 0D, 0D, 0.25D, 0.02D)
              .sound(sound, 0.8F, 1.0F);
          DisplayRig rig = DisplayRig.open(this, block.location(), getConfig().rigReach, grow + 4, FxKind.AESTHETIC, owner,
              DisplayRig::fallbackViewer);
          if (rig == null) {
            return;
          }
          BlockDisplayRef part = rig.block(type, grown(0.1D), null);
          rig.reveal();
          rig.later(1, () -> rig.pose(part, grown(1D), Math.max(1, grow - 1)));
          rig.later(grow + 2, rig::close);
        });
  }

  private static Transform grown(double scale) {
    double inset = (1D - scale) / 2D;
    return new Transform(new Vec3(inset, inset, inset), Quat.IDENTITY, new Vec3(scale, scale, scale), Quat.IDENTITY);
  }

  /** The block's own place sound, taken from its break sound. */
  private static Id placeSound(BlockStateRef state) {
    Id breaks = state.breakSound();
    return breaks == null ? Id.minecraft("block.stone.place") : breaks.withPath(breaks.path().replace(".break", ".place"));
  }

  /** One destroyed block waiting to grow back, with the record it carried. */
  record Regrowth(BlockRef block, BlockStateRef state, UUID owner, Id tool, List<ItemRef> paid, boolean living,
                  boolean slow, double distance, int attempts) {
    Regrowth(BlockRef block, BlockStateRef state, UUID owner, Id tool, List<ItemRef> paid, boolean living, boolean slow,
             double distance) {
      this(block, state, owner, tool, List.copyOf(paid), living, slow, distance, 0);
    }

    Regrowth retried() {
      return new Regrowth(block, state, owner, tool, paid, living, slow, distance, attempts + 1);
    }
  }

  @ConfigDescription("Blocks of your builds destroyed by explosions, fire or mobs grow back, paid from your building supply.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a destroyed block waits before it grows back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values close breaches faster.")
    long[] regrowMillisByLevel = {20_000L, 12_000L, 6_000L};
    @ConfigDoc(value = "Most placed blocks tracked per player at levels 1, 2 and 3.", impact = "Higher values protect bigger builds.")
    int[] trackedCapByLevel = {8_192, 32_768, 131_072};
    @ConfigDoc(value = "Most blocks one player's builds regrow per second.", impact = "Lower values spread the work over more ticks.")
    int perSecond = 64;
    @ConfigDoc(value = "How much longer wither and dragon damage waits to regrow.", impact = "Higher values let boss damage stand longer.")
    double slowFactor = 2D;
    @ConfigDoc(value = "Entities whose damage regrows slowly.", impact = "Adding entities slows their damage's regrowth.")
    List<String> slowSources = new ArrayList<>(List.of("wither", "wither_skull", "ender_dragon"));
    @ConfigDoc(value = "Ticks a block takes to grow from its centre before it stands.", impact = "Higher values show a slower growth.")
    long growTicks = 10L;
    @ConfigDoc(value = "Times a block that waits for supply is tried before it is given up.", impact = "Higher values wait longer for a restock.")
    int supplyAttempts = 30;
    @ConfigDoc(value = "Ticks between supply tries for a block the supply lacks.", impact = "Lower values notice a restock sooner.")
    long supplyRetryTicks = 200L;
    @ConfigDoc(value = "Blocks that regrow free as plants, besides crops and flowers.", impact = "Adding blocks makes them free to regrow.")
    List<String> livingBlocks = new ArrayList<>(List.of("grass_block", "moss_block", "moss_carpet", "vine", "glow_lichen",
        "short_grass", "fern", "azalea", "flowering_azalea", "mushroom_stem", "brown_mushroom_block", "red_mushroom_block"));
    @ConfigDoc(value = "Block id endings that regrow free as plants.", impact = "Adding endings makes more blocks free to regrow.")
    List<String> livingSuffixes = new ArrayList<>(List.of("_leaves", "_log", "_wood", "_hyphae", "_sapling", "_wart_block"));
    @ConfigDoc(value = "Blocks that never regrow.", impact = "Adding blocks keeps them from regrowing.")
    List<String> excludedBlocks = new ArrayList<>(List.of("tnt", "redstone_wire", "redstone_torch", "redstone_wall_torch",
        "repeater", "comparator", "observer", "piston", "sticky_piston", "piston_head", "lever", "daylight_detector",
        "target", "tripwire", "tripwire_hook", "note_block", "redstone_lamp", "redstone_block", "rail", "powered_rail",
        "detector_rail", "activator_rail", "sculk_sensor", "calibrated_sculk_sensor", "lightning_rod", "crafter",
        "spawner", "trial_spawner", "vault", "end_portal_frame", "respawn_anchor", "bedrock"));
    @ConfigDoc(value = "Block id endings that never regrow.", impact = "Adding endings keeps more blocks from regrowing.")
    List<String> excludedSuffixes = new ArrayList<>(List.of("_bed", "_button", "_pressure_plate", "_shulker_box", "_sign",
        "_banner", "_head", "_skull"));
    @ConfigDoc(value = "Blocks within which players see the plain-view growth.", impact = "Higher values show it from further away.")
    double rigReach = 32D;
  }
}
