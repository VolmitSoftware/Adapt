package art.arcane.adapt.content.mutation.signature;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeWood;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Axes leading Herbalism, first ability: every natural tree a Timberfall swing fells replants itself from a sapling you
 * carry, and the saplings nearest the stump grow into full trees, one a tick. Grown trees are stamped as forced growth,
 * so they pay no XP and felling them grows nothing.
 */
public final class ForestKeeper extends Signature<ForestKeeper.Config> {
  private static final Id PROPAGULE = Id.minecraft("mangrove_propagule");
  private static final Map<String, List<String>> FEATURES = Map.of(
      "oak_sapling", List.of("oak", "fancy_oak"),
      "spruce_sapling", List.of("spruce", "pine"),
      "birch_sapling", List.of("birch"),
      "jungle_sapling", List.of("jungle_tree_no_vine"),
      "acacia_sapling", List.of("acacia"),
      "dark_oak_sapling", List.of("dark_oak"),
      "cherry_sapling", List.of("cherry"),
      "pale_oak_sapling", List.of("pale_oak"),
      "mangrove_propagule", List.of("mangrove"));
  private final Map<UUID, Id> felled = new ConcurrentHashMap<>();
  private final Set<UUID> tending = ConcurrentHashMap.newKeySet();

  public ForestKeeper(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("moss_block"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, trees(level), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || BonusBreaks.isActive(player) || tending.contains(player.uuid())
        || !Timberfall.fells(origin) || !AxeFelling.isWood(origin.type()) || !ItemKinds.isAxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    felled.put(player.uuid(), origin.type());
    try {
      fire(player, null, origin.location(), Mutations.farmed(origin) || GrownLedger.isGrown(origin));
    } finally {
      felled.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    felled.remove(e.player().uuid());
    tending.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Id log = felled.remove(player.uuid());
    Loc at = use.center();
    if (log == null || at == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    BlockRef origin = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    tending.add(player.uuid());
    if (!AdaptApi.scheduler().runEntity(player, () -> tend(player, origin, saplingOf(log), level), Math.max(2, getConfig().delayTicks),
        () -> tending.remove(player.uuid()))) {
      tending.remove(player.uuid());
      return Outcome.MISSED;
    }
    return Outcome.QUIET;
  }

  private void tend(PlayerRef player, BlockRef origin, @Nullable Id sapling, int level) {
    tending.remove(player.uuid());
    if (!player.isOnline() || !player.world().uid().equals(origin.world().uid())) {
      return;
    }
    cue(origin.center(), new FxCue(AxesDeclarations.CUE_FOREST_KEEPER, FxArgs.builder()
            .vector("from", player.location().add(0D, 1D, 0D).position()).flag("tree", false).number("height", 0D).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.2D, 0.3D, 0D, 0D)
            .sound(Sounds.ITEM_BONE_MEAL_USE, 0.7F, 1.1F));
    replant(player, origin, sapling);
    List<BlockRef> young = saplingsAround(origin, trees(level));
    for (int index = 0; index < young.size(); index++) {
      BlockRef spot = young.get(index);
      AdaptApi.scheduler().runAt(spot.location(), () -> grow(player, spot), 1L + (long) index * Math.max(1, getConfig().ticksPerTree));
    }
  }

  private void replant(PlayerRef player, BlockRef spot, @Nullable Id sapling) {
    ItemOps items = items();
    if (sapling == null || !items.isItem(sapling) || !items.isBlock(sapling) || !spot.isAir()
        || !AxeWood.growsOn(sapling, spot.relative(0, -1, 0).type()) || BuildBatches.isRunning(player)) {
      return;
    }
    BlockStateRef state = items.blockState(sapling);
    if (state == null || state.isAir()) {
      return;
    }
    FlyInPort flyIn = FlyInPort.current();
    if (flyIn.available()) {
      flyIn.fly(items.create(sapling, 1), player.location().add(0D, 1D, 0D), spot.center(), FlyInSpec.SINGLE);
    }
    BuildBatches.start(BuildBatch.of(this, player).limit(1).pace(1)
        .place(spot, state, items.create(sapling, 1)).build());
  }

  /** The saplings nearest the stump, ring by ring out to the reach, at most {@code count}; the stump itself is left out. */
  List<BlockRef> saplingsAround(BlockRef origin, int count) {
    int reach = Math.max(0, getConfig().radius);
    int height = Math.max(0, getConfig().heightRange);
    int budget = Math.max(1, getConfig().maxSearched);
    List<BlockRef> found = new ArrayList<>(count);
    WorldRef world = origin.world();
    int searched = 0;
    for (int ring = 1; ring <= reach && found.size() < count && searched < budget; ring++) {
      for (int x = -ring; x <= ring && found.size() < count && searched < budget; x++) {
        for (int z = -ring; z <= ring && found.size() < count && searched < budget; z++) {
          if (Math.max(Math.abs(x), Math.abs(z)) != ring || x * x + z * z > reach * reach) {
            continue;
          }
          int bx = origin.x() + x;
          int bz = origin.z() + z;
          if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            continue;
          }
          for (int y = -height; y <= height && found.size() < count; y++) {
            searched++;
            BlockRef block = world.blockAt(bx, origin.y() + y, bz);
            if (FEATURES.containsKey(block.type().isMinecraft() ? block.type().path() : "")) {
              found.add(block);
            }
          }
        }
      }
    }
    return found;
  }

  /**
   * Grows the sapling at {@code spot} into the vanilla tree it would become, when every block the tree would place may
   * be placed by the player and no protection plugin vetoes the growth. Every block of the tree is stamped as grown.
   */
  boolean grow(PlayerRef player, BlockRef spot) {
    Id type = spot.type();
    List<String> kinds = FEATURES.get(type.isMinecraft() ? type.path() : "");
    if (kinds == null || !player.isOnline() || !AdaptApi.scheduler().owns(spot.location())
        || !HerbalismGrowthPulses.mayGrow(this, player, spot)) {
      return false;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Id feature = Id.minecraft(kinds.get(random.nextInt(kinds.size())));
    long seed = random.nextLong();
    WorldRef world = spot.world();
    List<BlockChange> plan = world.planTree(feature, spot.pos(), seed);
    if (plan.isEmpty() || plan.size() > getConfig().maxTreeBlocks) {
      return false;
    }
    int top = spot.y();
    for (BlockChange change : plan) {
      Loc at = change.block().location();
      if (!AdaptApi.scheduler().owns(at) || !canBlockPlace(player, at)) {
        return false;
      }
      top = Math.max(top, change.block().y());
    }
    if (!ProtectionProbes.attemptTreeGrow(player, spot, feature, plan) || !world.growTree(feature, spot.pos(), seed)) {
      return false;
    }
    for (BlockChange change : plan) {
      XpProvenance.recordBonemeal(change.block());
    }
    XpProvenance.recordBonemeal(spot);
    int height = top - spot.y() + 1;
    addStat(player, "axes.forest-keeper.trees", 1D);
    cue(spot.center(), new FxCue(AxesDeclarations.CUE_FOREST_KEEPER, FxArgs.builder()
            .vector("from", spot.center().position()).flag("tree", true).number("height", height).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain
            .helix(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 0.6D, height, height * 4, 0D)
            .particle(Particles.HAPPY_VILLAGER, 8, 0.8D, height * 0.5D, 0.8D, 0D, 0D)
            .sound(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.8F, 0.9F));
    return true;
  }

  /** The sapling a log or wood of this kind grows from; null for stems and anything without one. */
  static @Nullable Id saplingOf(Id log) {
    String path = log.path();
    if (!log.isMinecraft() || !(path.endsWith("_log") || path.endsWith("_wood"))) {
      return null;
    }
    String wood = path.startsWith("stripped_") ? path.substring("stripped_".length()) : path;
    String kind = wood.substring(0, wood.lastIndexOf('_'));
    return kind.equals("mangrove") ? PROPAGULE : Id.minecraft(kind + "_sapling");
  }

  int trees(int level) {
    return PairAbility.byLevel(getConfig().treesByLevel, level);
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  @ConfigDescription("Every natural tree Timberfall fells replants itself, and saplings near the stump grow into full trees.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Saplings grown into full trees per natural fell at levels 1, 2 and 3.", impact = "Higher values raise more trees each fell.")
    int[] treesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around the stump searched for saplings.", impact = "Higher values reach farther saplings.")
    int radius = 12;
    @ConfigDoc(value = "Blocks above and below the stump searched for saplings.", impact = "Higher values reach saplings on slopes, at more cost per fell.")
    int heightRange = 2;
    @ConfigDoc(value = "Most blocks read while searching for saplings after one fell.", impact = "Lower values bound the cost of a fell.")
    int maxSearched = 4096;
    @ConfigDoc(value = "Most blocks one grown tree may place; larger trees are skipped.", impact = "Lower values skip big trees.")
    int maxTreeBlocks = 512;
    @ConfigDoc(value = "Ticks between two trees growing.", impact = "Higher values spread the growth over more ticks.")
    int ticksPerTree = 1;
    @ConfigDoc(value = "Ticks after the first log before the stump is replanted, once the tree has fallen.", impact = "Raise it if saplings from the leaves arrive late.")
    int delayTicks = 3;
    @ConfigDoc(value = "Cooldown after a tree is tended, in milliseconds.", impact = "Higher values leave more trees untended.")
    long cooldownMillis = 0;
  }
}
