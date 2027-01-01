package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Chronos leading Excavation, first ability: with a Time in a Bottle in the off hand, a shovel dig erodes the soft
 * ground behind the broken block, a 3 by 3 face a few blocks deep along the player's view, as real breaks paid in
 * stored time and shovel durability.
 */
public final class Erosion extends PairAbility<Erosion.Config> {
  public static final Id CUE = Id.adapt("chronos/erosion");

  public Erosion(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cut_sandstone"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level)), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.protectionProbe() || BonusBreaks.isActive(player) || getActiveLevel(player) <= 0
        || ShovelInHand.resolve(player) == null || AuraKit.stored(player, Hand.OFF_HAND) < getConfig().secondsPerBlock
        || !AuraKit.bottles(player) || !erodes(player, e.block())) {
      return;
    }
    fire(player, null, e.block().location(), false, new Stroke(e.block(), axis(player.location().direction())));
  }

  @Override
  public Outcome run(BlockUse use) {
    Stroke stroke = context(Stroke.class);
    if (stroke == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int depth = byLevel(getConfig().depthByLevel, use.level());
    List<List<BlockRef>> layers = plan(player, stroke, depth);
    if (layers.isEmpty()) {
      return Outcome.MISSED;
    }
    Id ground = stroke.block().type();
    int spread = Math.max(1, getConfig().erodeTicks);
    for (int layer = 0; layer < layers.size(); layer++) {
      List<BlockRef> cells = layers.get(layer);
      long delay = Math.max(1L, Math.round((layer + 1D) * spread / depth));
      AdaptApi.scheduler().runEntity(player, () -> erode(player, cells), delay);
    }
    cue(stroke.block().center(), new FxCue(CUE, FxArgs.builder().vector("axis", stroke.axis()).integer("depth", depth)
            .integer("ticks", spread).id("block", ground).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ground)),
                getConfig().fallbackDust, stroke.axis().x(), stroke.axis().y(), stroke.axis().z(), 0.6D, 0.02D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 0.8F));
    return Outcome.QUIET;
  }

  /**
   * The cells behind the swung block, one list per depth step. Each of the face's nine columns runs back until it meets
   * anything that is not natural soft ground; placed blocks and open air are passed over.
   */
  List<List<BlockRef>> plan(PlayerRef player, Stroke stroke, int depth) {
    Vec3 axis = stroke.axis();
    Vec3 u = Math.abs(axis.y()) > 0.5D ? new Vec3(1D, 0D, 0D) : new Vec3(0D, 1D, 0D);
    Vec3 v = new Vec3((axis.y() * u.z()) - (axis.z() * u.y()), (axis.z() * u.x()) - (axis.x() * u.z()),
        (axis.x() * u.y()) - (axis.y() * u.x()));
    List<List<BlockRef>> layers = new ArrayList<>();
    for (int step = 0; step < depth; step++) {
      layers.add(new ArrayList<>());
    }
    BlockRef origin = stroke.block();
    int found = 0;
    for (int a = -1; a <= 1; a++) {
      for (int b = -1; b <= 1; b++) {
        for (int step = 1; step <= depth; step++) {
          BlockRef cell = origin.relative((int) Math.round((axis.x() * step) + (u.x() * a) + (v.x() * b)),
              (int) Math.round((axis.y() * step) + (u.y() * a) + (v.y() * b)),
              (int) Math.round((axis.z() * step) + (u.z() * a) + (v.z() * b)));
          if (cell.isAir() || XpProvenance.wasPlaced(cell)) {
            continue;
          }
          if (cell.isLiquid() || !Landshaper.isSoft(player, cell)) {
            break;
          }
          layers.get(step - 1).add(cell);
          found++;
        }
      }
    }
    return found == 0 ? List.of() : layers;
  }

  /** One depth step: each cell breaks as the player for its stored time and one durability, until either runs out. */
  private void erode(PlayerRef player, List<BlockRef> cells) {
    if (!player.isOnline() || ShovelInHand.resolve(player) == null) {
      return;
    }
    for (BlockRef cell : cells) {
      if (cell.isAir() || cell.isLiquid() || XpProvenance.wasPlaced(cell) || !Landshaper.isSoft(player, cell)
          || !canBlockBreak(player, cell.location())) {
        continue;
      }
      if (!BonusBreaks.canCharge(player.inventory().mainHand(), getConfig().durabilityPerBlock)
          || AuraKit.stored(player, Hand.OFF_HAND) + 1.0E-6D < getConfig().secondsPerBlock) {
        return;
      }
      if (BonusBreaks.breakBlock(player, cell, getConfig().durabilityPerBlock)) {
        AuraKit.spend(player, Hand.OFF_HAND, getConfig().secondsPerBlock);
      }
    }
  }

  private static boolean erodes(PlayerRef player, BlockRef block) {
    return !XpProvenance.wasPlaced(block) && Landshaper.isSoft(player, block);
  }

  /** The largest component of the view as a unit block step. */
  static Vec3 axis(Vec3 look) {
    double x = Math.abs(look.x());
    double y = Math.abs(look.y());
    double z = Math.abs(look.z());
    if (y >= x && y >= z) {
      return new Vec3(0D, Math.signum(look.y()), 0D);
    }
    return x >= z ? new Vec3(Math.signum(look.x()), 0D, 0D) : new Vec3(0D, 0D, Math.signum(look.z()));
  }

  record Stroke(BlockRef block, Vec3 axis) {
  }

  @ConfigDescription("With a Time in a Bottle in the off hand, a shovel dig erodes the soft ground behind it, a 3 by 3 face a few blocks deep.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many blocks deep the 3 by 3 face erodes behind the dug block at levels 1, 2 and 3.", impact = "Higher values dig further per stroke.")
    int[] depthByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stored seconds each eroded block takes from the bottle in the off hand.", impact = "Higher values drain the bottle faster.")
    double secondsPerBlock = 0.2D;
    @ConfigDoc(value = "Shovel durability each eroded block costs.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Ticks the erosion takes to run from the dug block to the deepest layer.", impact = "Higher values show a slower wave.")
    int erodeTicks = 20;
    @ConfigDoc(value = "Crack bits a plain viewer sees per stroke.", impact = "Higher values show a thicker crumble.")
    int fallbackDust = 8;
  }
}
