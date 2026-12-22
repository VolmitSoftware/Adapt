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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Agility leading Pickaxe, first ability: an air dash with a pickaxe in hand into natural rock bores a tunnel along
 * the dash, 1x2, 2x2 or 3x3 and 4, 6 or 8 blocks long, each block broken as the pickaxe would break it with the drops
 * going to the inventory. Bored blocks pay no Pickaxe XP and roll no Eternal Pick repairs.
 */
public final class BoreDash extends PairAbility<BoreDash.Config> {
  private static final Id CUE = Id.adapt("agility/bore_dash");
  private static final Id KEY = Id.adapt("agility/bore_dash/airtime");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);

  public BoreDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int face = byLevel(getConfig().faceByLevel, level);
    statLore(v, face + "x" + (face == 1 ? 2 : face), 1);
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef pick = player.inventory().mainHand();
    Vec3 thrown = AgilityMoves.thrown(player).withY(0D);
    if (!ItemKinds.isPickaxe(pick) || thrown.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    int dx = Math.abs(thrown.x()) >= Math.abs(thrown.z()) ? (int) Math.signum(thrown.x()) : 0;
    int dz = dx == 0 ? (int) Math.signum(thrown.z()) : 0;
    BlockRef mouth = mouth(player, pick, dx, dz);
    if (mouth == null || !AgilityMoves.Airtime.take(player, KEY, 1)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    new Bore(player, pick, mouth, dx, dz, byLevel(getConfig().faceByLevel, level),
        byLevel(getConfig().depthByLevel, level)).step();
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc at = mouth.center();
    cue(at, new FxCue(CUE, FxArgs.builder().id("block", mouth.type()).number("dx", dx).number("dz", dz)
        .number("depth", byLevel(getConfig().depthByLevel, level)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(mouth.state()), 14, 0D, 0.4D, 0D, 0.4D, 0.1D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.9F, 0.8F));
    return Outcome.QUIET;
  }

  /** The first boreable rock block at body or head height within dash reach along the heading, or null. */
  private @Nullable BlockRef mouth(PlayerRef player, ItemRef pick, int dx, int dz) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int step = 1; step <= getConfig().reachBlocks; step++) {
      for (int dy = 0; dy <= 1; dy++) {
        BlockRef block = feet.relative(dx * step, dy, dz * step);
        if (PickRock.boreable(block, pick, getConfig().maxHardness) && canBlockBreak(player, block.location())) {
          return block.relative(0, -dy, 0);
        }
      }
    }
    return null;
  }

  /** Breaks the tunnel layer by layer over ticks, then hands over what the inventory could not hold. */
  private final class Bore {
    private final PlayerRef player;
    private final ItemRef pick;
    private final BlockRef mouth;
    private final int dx;
    private final int dz;
    private final int width;
    private final int height;
    private final int depth;
    private final List<ItemRef> overflow = new ArrayList<>();
    private int layer;
    private int broken;
    private BlockRef last;

    private Bore(PlayerRef player, ItemRef pick, BlockRef mouth, int dx, int dz, int face, int depth) {
      this.player = player;
      this.pick = pick;
      this.mouth = mouth;
      this.dx = dx;
      this.dz = dz;
      this.width = face;
      this.height = face == 1 ? 2 : face;
      this.depth = depth;
      this.last = mouth;
    }

    private void step() {
      for (int i = 0; i < getConfig().layersPerTick && layer < depth; i++) {
        if (!layer()) {
          layer = depth;
          break;
        }
        layer++;
      }
      if (layer < depth && player.isOnline() && ItemKinds.isPickaxe(player.inventory().mainHand())) {
        AdaptApi.scheduler().runEntity(player, this::step, 1L);
        return;
      }
      finish();
    }

    /** Breaks one cross-section; false when the pickaxe is spent or gone. */
    private boolean layer() {
      if (!player.isOnline() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
        return false;
      }
      BlockRef center = mouth.relative(dx * layer, 0, dz * layer);
      last = center;
      int[] across = width == 1 ? new int[]{0} : width == 2 ? new int[]{0, 1} : new int[]{-1, 0, 1};
      boolean[] worn = {false};
      List<ItemRef> drops = BonusBreaks.collectDrops(player, () -> {
        for (int up = 0; up < height && !worn[0]; up++) {
          for (int side : across) {
            BlockRef cell = center.relative(-dz * side, up, dx * side);
            if (!BonusBreaks.canCharge(pick, getConfig().durabilityPerBlock)) {
              worn[0] = true;
              break;
            }
            if (breakCell(cell)) {
              broken++;
            }
          }
        }
      });
      for (ItemRef drop : drops) {
        overflow.addAll(player.inventory().addItem(drop));
      }
      return !worn[0];
    }

    private boolean breakCell(BlockRef cell) {
      Loc at = cell.location();
      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(at))
          || !PickRock.boreable(cell, pick, getConfig().maxHardness) || !canBlockBreak(player, at)) {
        return false;
      }
      return BonusBreaks.breakBlockWith(player, cell, pick, getConfig().durabilityPerBlock, BonusBreaks.Drops.RETURN);
    }

    private void finish() {
      for (ItemRef left : overflow) {
        player.world().dropItemNaturally(last.center().position(), left);
      }
      if (broken > 0) {
        addStat(player, "agility.bore-dash.blocks-bored", broken);
      }
    }
  }

  @ConfigDescription("An air dash with a pickaxe into natural rock bores a tunnel along the dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tunnel width at levels 1, 2 and 3: 1 is 1x2, 2 is 2x2, 3 is 3x3.", impact = "Higher values cut a wider tunnel.")
    int[] faceByLevel = {1, 2, 3};
    @ConfigDoc(value = "Tunnel length in blocks at levels 1, 2 and 3.", impact = "Higher values bore deeper in one dash.")
    int[] depthByLevel = {4, 6, 8};
    @ConfigDoc(value = "Hardest block a bore breaks; deepslate is 3, deepslate ores 4.5, obsidian needs diamond or netherite.", impact = "Higher values bore tougher rock.")
    double maxHardness = 4.5D;
    @ConfigDoc(value = "How far ahead of the dasher rock must start for the dash to bore, in blocks.", impact = "Higher values bore from further away.")
    int reachBlocks = 3;
    @ConfigDoc(value = "Tunnel layers broken each tick.", impact = "Higher values open the tunnel faster and load the tick more.")
    int layersPerTick = 2;
    @ConfigDoc(value = "Pickaxe durability each bored block costs.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
