package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Brewing leading Excavation, second ability: a splash potion you brewed, thrown while sneaking, that breaks on soft
 * ground dissolves the natural soft blocks in a sphere around the impact. They break as if dug by your best hotbar
 * shovel, with its enchantments and no durability cost, and the drops go to your inventory.
 */
public final class SappersFlask extends PairAbility<SappersFlask.Config> {
  private static final int HOTBAR = 9;
  /** Weight of one material step over enchantment levels, so material always wins and enchantments break ties. */
  private static final int RANK_STEP = 1_000;
  private static final List<String> SHOVEL_RANK = List.of("wooden", "golden", "stone", "copper", "iron", "diamond",
      "netherite");
  private static final Id GRAVEL_BREAK = Id.minecraft("block.gravel.break");
  private static final Id SAND_BREAK = Id.minecraft("block.sand.break");

  public SappersFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    BrewThrows.Throw thrown = e.isCancelled() ? null : BrewThrows.at(e.potion());
    if (thrown == null || !thrown.sneaking() || getActiveLevel(thrown.thrower()) <= 0) {
      return;
    }
    BlockRef ground = ground(e.potion().location());
    if (ground != null) {
      fire(thrown.thrower(), null, ground.center(), false, new Crater(ground));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Crater crater = context(Crater.class);
    PlayerRef player = use.player();
    ItemRef shovel = bestShovel(player);
    if (crater == null || shovel == null || BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    List<BlockRef> blocks = blocks(player, crater.ground(), radius);
    if (blocks.isEmpty()) {
      return Outcome.MISSED;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player).limit(blocks.size()).pace(getConfig().blocksPerTick).free();
    for (BlockRef block : blocks) {
      batch.breakWithHotbar(block, 0, (ItemRef item) -> item == shovel || (ItemKinds.isShovel(item) && item.isSimilar(shovel)));
    }
    if (!BuildBatches.start(batch.build())) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, crater.ground(), radius, blocks.size());
    return Outcome.QUIET;
  }

  /**
   * The natural soft blocks within {@code radius} of the impact block's centre that the player may break, the
   * outermost first so the crater sinks from its rim inward.
   */
  List<BlockRef> blocks(PlayerRef player, BlockRef impact, double radius) {
    WorldRef world = impact.world();
    int reach = (int) Math.ceil(radius);
    double limit = radius * radius;
    List<BlockRef> found = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dy = -reach; dy <= reach; dy++) {
        for (int dz = -reach; dz <= reach; dz++) {
          if (dx * dx + dy * dy + dz * dz > limit) {
            continue;
          }
          BlockRef block = impact.relative(dx, dy, dz);
          if (block.y() < world.minHeight() || block.y() >= world.maxHeight()
              || !world.isChunkLoaded(block.x() >> 4, block.z() >> 4) || !diggable(player, block)) {
            continue;
          }
          found.add(block);
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> -distanceSquared(block, impact)));
    return found;
  }

  private boolean diggable(PlayerRef player, BlockRef block) {
    return ExcavationSoftFall.isSoftGround(block.type()) && block.blockEntityData() == null
        && !XpProvenance.isPlayerPlaced(block) && canBlockBreak(player, block.location());
  }

  /** The soft block the bottle broke on: the block it is in, else the one under it. */
  private static @Nullable BlockRef ground(Loc at) {
    BlockRef in = at.world().blockAt(at);
    if (ExcavationSoftFall.isSoftGround(in.type())) {
      return in;
    }
    BlockRef below = in.relative(BlockFace.DOWN);
    return ExcavationSoftFall.isSoftGround(below.type()) ? below : null;
  }

  /** The best shovel on the hotbar: the highest material, then the most enchantment levels. */
  static @Nullable ItemRef bestShovel(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef best = null;
    int bestScore = Integer.MIN_VALUE;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || !ItemKinds.isShovel(item)) {
        continue;
      }
      int levels = 0;
      for (int level : item.enchantments().values()) {
        levels += level;
      }
      int score = rank(item.type()) * RANK_STEP + levels;
      if (score > bestScore) {
        best = item;
        bestScore = score;
      }
    }
    return best;
  }

  private static int rank(Id shovel) {
    String path = shovel.path();
    for (int index = SHOVEL_RANK.size() - 1; index >= 0; index--) {
      if (path.startsWith(SHOVEL_RANK.get(index) + "_")) {
        return index;
      }
    }
    return -1;
  }

  private static double distanceSquared(BlockRef block, BlockRef from) {
    double dx = block.x() - from.x();
    double dy = block.y() - from.y();
    double dz = block.z() - from.z();
    return dx * dx + dy * dy + dz * dz;
  }

  private void cue(PlayerRef player, BlockRef impact, double radius, int count) {
    Loc at = impact.center();
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(at, new FxCue(BrewingDeclarations.Cues.SAPPERS_FLASK, FxArgs.builder().id("block", impact.type())
            .number("radius", radius).integer("count", count).vector("to", hand.position()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(impact.state()), Math.min(getConfig().fallbackDust, count), 0D, 0.5D, 0D,
                radius * 0.6D, 0D)
            .chord(GRAVEL_BREAK, 0.8F, 0.8F, SAND_BREAK, 0.7F, 0.9F));
  }

  private record Crater(BlockRef ground) {
  }

  @ConfigDescription("A splash potion you brewed, thrown while sneaking, dissolves the soft ground where it breaks and the soil comes to your pack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the crater at levels 1, 2 and 3, in blocks.", impact = "Higher values dig bigger craters.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Blocks dissolved per tick, before the server-wide cap.", impact = "Higher values finish a crater sooner but cost more per tick.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "Most block dust particles a plain client sees for one crater.", impact = "Higher values show a thicker puff without the Adapt client.")
    int fallbackDust = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
