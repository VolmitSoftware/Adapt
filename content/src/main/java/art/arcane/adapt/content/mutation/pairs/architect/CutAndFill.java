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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.Earthworks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Excavation, second ability: sneak-use a shovel on the ground inside a finished chalk box or flat
 * circle and the ground inside is graded to the guide's lowest face. Soft natural blocks above it are dug into the
 * inventory, top down; air and natural water at and below it are filled bottom up with soil, what was dug first.
 */
public final class CutAndFill extends PairAbility<CutAndFill.Config> {
  private static final String LANG = "mutated.signature.architect.excavation.second.";
  private static final Id WATER = Id.minecraft("water");
  private final Set<UUID> grading = ConcurrentHashMap.newKeySet();

  public CutAndFill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().blocksPerTickByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || clicked == null || e.hand() != Hand.MAIN_HAND
        || !player.isSneaking() || ShovelInHand.resolve(player) == null || getActiveLevel(player) <= 0
        || grading.contains(player.uuid())) {
      return;
    }
    Site site = site(player);
    if (site == null || !site.bounds().contains(clicked.x(), site.level(), clicked.z())) {
      return;
    }
    if (fire(player, null, clicked.location(), false, site)) {
      e.setCancelled(true);
    }
  }

  /** The guide's footprint and finished level; null without a finished box or flat circle in the player's world. */
  private @Nullable Site site(PlayerRef player) {
    ArchitectChalkLine.Bounds bounds = ArchitectChalkLine.guideBounds(player);
    if (bounds == null || !player.world().uid().equals(bounds.worldId())
        || (bounds.mode() != ChalkWandItem.Mode.CUBE && bounds.mode() != ChalkWandItem.Mode.CIRCLE)
        || (bounds.mode() == ChalkWandItem.Mode.CIRCLE && bounds.plane() != ChalkWandItem.Plane.XZ)
        || bounds.max().x() - bounds.min().x() >= getConfig().maxAcross
        || bounds.max().z() - bounds.min().z() >= getConfig().maxAcross) {
      return null;
    }
    return new Site(bounds, bounds.mode() == ChalkWandItem.Mode.CUBE ? bounds.min().y() : bounds.center().y());
  }

  private record Site(ArchitectChalkLine.Bounds bounds, int level) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Site site = context(Site.class);
    PlayerRef player = use.player();
    if (site == null) {
      return Outcome.MISSED;
    }
    int budget = byLevel(getConfig().blocksByLevel, use.level());
    Plan plan = plan(player, site, budget);
    if (plan.cuts().isEmpty() && plan.fills().isEmpty()) {
      if (plan.stone() > 0) {
        HudStatus.show(player, this, Text.key(LANG + "stone").with("count", plan.stone()));
      }
      return Outcome.MISSED;
    }
    grading.add(player.uuid());
    int pace = byLevel(getConfig().blocksPerTickByLevel, use.level());
    Map<Id, Integer> before = soilCounts(player);
    Loc origin = player.location();
    TaskHandle leash = AdaptApi.scheduler().repeatEntity(player, () -> {
      if (!player.isOnline() || !player.world().uid().equals(origin.world().uid())
          || player.location().distanceSquared(origin) > (double) getConfig().leashBlocks * getConfig().leashBlocks) {
        BuildBatches.cancel(player);
      }
    }, 1, 5, () -> {
    });
    Runnable fill = () -> fill(player, site, plan, before, pace, leash);
    if (plan.cuts().isEmpty() || !Earthworks.dig(this, player, plan.cuts(),
        new Earthworks.Rules(false, false, getConfig().durabilityPerBlock, pace), (BuildResult cut) -> {
          addStat(player, "architect.cut-and-fill.cut", cut.broken());
          if (cut.stop() == BuildResult.Stop.DONE) {
            fill.run();
          } else {
            done(player, leash);
          }
        })) {
      fill.run();
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    if (plan.stone() > 0) {
      HudStatus.show(player, this, Text.key(LANG + "stone").with("count", plan.stone()));
    }
    ArchitectChalkLine.Bounds b = site.bounds();
    cue(new Loc(player.world(), (b.min().x() + b.max().x() + 1) / 2D, site.level() + 1D, (b.min().z() + b.max().z() + 1) / 2D, 0F, 0F),
        new FxCue(ArchitectDeclarations.Cues.CUT_AND_FILL, FxArgs.builder()
            .vector("min", new Vec3(b.min().x(), site.level() + 1D, b.min().z()))
            .vector("max", new Vec3(b.max().x() + 1D, site.level() + 1D, b.max().z() + 1D))
            .integer("cut", plan.cuts().size()).integer("fill", plan.fills().size()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("dirt"))), 12, 0.8D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  /**
   * The cells to change inside the footprint: soft natural blocks above the level top down, then air and unpoured water
   * at and below it bottom up, together at most {@code budget}; cells the player may not change are left out.
   */
  private Plan plan(PlayerRef player, Site site, int budget) {
    WorldRef world = player.world();
    ArchitectChalkLine.Bounds b = site.bounds();
    int level = site.level();
    int top = Math.min(world.maxHeight() - 1, level + getConfig().cutHeight);
    int floor = Math.max(world.minHeight(), level - getConfig().fillDepth + 1);
    List<BlockRef> cuts = new ArrayList<>();
    List<BlockRef> fills = new ArrayList<>();
    int stone = 0;
    for (int x = b.min().x(); x <= b.max().x(); x++) {
      for (int z = b.min().z(); z <= b.max().z(); z++) {
        if (!b.contains(x, level, z) || !world.isChunkLoaded(x >> 4, z >> 4)) {
          continue;
        }
        for (int y = top; y > level; y--) {
          BlockRef block = world.blockAt(x, y, z);
          if (block.isAir() || block.isLiquid()) {
            continue;
          }
          if (!ExcavationBlocks.softFor(player, block.type()) || XpProvenance.isPlayerPlaced(block)) {
            stone += block.isReplaceable() ? 0 : 1;
            continue;
          }
          if (canBlockBreak(player, block.location())) {
            cuts.add(block);
          }
        }
        for (int y = level; y >= floor; y--) {
          BlockRef block = world.blockAt(x, y, z);
          boolean water = block.type().equals(WATER);
          if (!block.isAir() && !water) {
            break;
          }
          if ((!water || !XpProvenance.isPlayerPlaced(block)) && canBlockPlace(player, block.location())) {
            fills.add(block);
          }
        }
      }
    }
    cuts.sort(Comparator.comparingInt(BlockRef::y).reversed());
    fills.sort(Comparator.comparingInt(BlockRef::y));
    List<BlockRef> cut = List.copyOf(cuts.subList(0, Math.min(cuts.size(), budget)));
    List<BlockRef> fill = List.copyOf(fills.subList(0, Math.min(fills.size(), Math.max(0, budget - cut.size()))));
    return new Plan(cut, fill, stone);
  }

  private record Plan(List<BlockRef> cuts, List<BlockRef> fills, int stone) {
  }

  /** Fills the low cells, paying with the soil the cut just brought in first and then any other soil carried. */
  private void fill(PlayerRef player, Site site, Plan plan, Map<Id, Integer> before, int pace, TaskHandle leash) {
    if (plan.fills().isEmpty()) {
      done(player, leash);
      return;
    }
    List<Id> order = soilOrder(player, before);
    Map<Id, Integer> left = soilCounts(player);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(pace).payFrom(BuildPayment.player(player))
        .onDone((BuildResult result) -> filled(player, plan, result, leash));
    int planned = 0;
    for (BlockRef cell : plan.fills()) {
      Id soil = next(order, left);
      if (soil == null) {
        break;
      }
      ItemRef unit = AdaptApi.platform().host().items().create(soil, 1);
      BlockStateRef state = ArchitectBuilds.placedState(unit);
      if (state == null) {
        break;
      }
      batch.place(cell, state, unit);
      planned++;
    }
    if (planned < plan.fills().size()) {
      HudStatus.show(player, this, Text.key(LANG + "short").with("count", plan.fills().size() - planned));
    }
    if (planned == 0 || !BuildBatches.startAfter(player, batch.build())) {
      done(player, leash);
    }
  }

  private void filled(PlayerRef player, Plan plan, BuildResult result, TaskHandle leash) {
    addStat(player, "architect.cut-and-fill.filled", result.placed());
    done(player, leash);
  }

  private void done(PlayerRef player, TaskHandle leash) {
    leash.cancel();
    grading.remove(player.uuid());
  }

  /** Soil kinds to fill with: those the cut added to the inventory, most first, then the configured soils carried. */
  private List<Id> soilOrder(PlayerRef player, Map<Id, Integer> before) {
    Map<Id, Integer> now = soilCounts(player);
    List<Id> order = new ArrayList<>(now.keySet());
    order.sort(Comparator.comparingInt((Id soil) -> now.getOrDefault(soil, 0) - before.getOrDefault(soil, 0)).reversed());
    return order;
  }

  private static @Nullable Id next(List<Id> order, Map<Id, Integer> left) {
    for (Id soil : order) {
      int count = left.getOrDefault(soil, 0);
      if (count > 0) {
        left.put(soil, count - 1);
        return soil;
      }
    }
    return null;
  }

  private Map<Id, Integer> soilCounts(PlayerRef player) {
    Map<Id, Integer> counts = new LinkedHashMap<>();
    for (String name : getConfig().fillSoils) {
      Id soil = Id.parse(name);
      int count = 0;
      for (ItemRef item : player.inventory().contents()) {
        if (item != null && !item.isEmpty() && item.type().equals(soil)) {
          count += item.amount();
        }
      }
      if (count > 0) {
        counts.put(soil, count);
      }
    }
    return counts;
  }

  @ConfigDescription("Sneak-use a shovel in a chalk box or circle to grade the ground inside to the guide's lowest face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one grade cuts and fills together at levels 1, 2 and 3.", impact = "Higher values grade bigger pads in one use.")
    int[] blocksByLevel = {256, 640, 1280};
    @ConfigDoc(value = "Blocks cut or filled per tick at levels 1, 2 and 3.", impact = "Higher values grade faster at more server cost.")
    int[] blocksPerTickByLevel = {32, 48, 64};
    @ConfigDoc(value = "Widest guide, in blocks across, that can be graded.", impact = "Higher values allow bigger guides.")
    int maxAcross = 96;
    @ConfigDoc(value = "Blocks above the level searched for ground to cut.", impact = "Higher values shave taller hills.")
    int cutHeight = 24;
    @ConfigDoc(value = "Blocks at and below the level searched for hollows to fill.", impact = "Higher values fill deeper dips.")
    int fillDepth = 16;
    @ConfigDoc(value = "Shovel durability charged per cut block.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks you may walk from where you started before the grade stops.", impact = "Higher values let you wander farther.")
    int leashBlocks = 48;
    @ConfigDoc(value = "Soil items the fill is paid with, after what the cut dug up.", impact = "Adds or removes the blocks used to fill.")
    List<String> fillSoils = List.of("minecraft:dirt", "minecraft:coarse_dirt", "minecraft:rooted_dirt", "minecraft:gravel",
        "minecraft:sand", "minecraft:red_sand", "minecraft:mud", "minecraft:soul_soil", "minecraft:soul_sand");

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
