package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Pickaxe, second ability: holding the latch while you fall beside stone with a pickaxe in hand drags
 * the pick down the rock, slowing the fall to a slide at a point of durability per block scraped.
 */
public final class PickBrake extends PairAbility<PickBrake.Config> {
  private static final Id CUE_BITE = Id.adapt("agility/pick_bite");
  private static final Id CUE_GROOVE = Id.adapt("agility/pick_groove");
  private static final double GROOVE_STAGE_MIN = 3D;
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private final Map<UUID, Double> scraped = playerState();

  public PickBrake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.yieldLatch(getId(), (PlayerRef player) -> getActiveLevel(player) > 0
        && ItemKinds.isPickaxe(player.inventory().mainHand()) && wall(player) != null);
  }

  @Override
  public void unregister() {
    Skyrunner.yieldLatch(getId(), null);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fallShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!AgilityMoves.latchHeld(player) || player.isOnGround() || player.velocity().y() >= -getConfig().minFallSpeed) {
      if (!scraped.isEmpty() && player.isOnGround()) {
        scraped.remove(player.uuid());
      }
      return;
    }
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    BlockRef wall = wall(player);
    if (wall == null) {
      return;
    }
    if (!scraped.containsKey(player.uuid())) {
      fire(player, null, player.location(), false, wall);
      return;
    }
    brake(player, getActiveLevel(player), wall);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef wall = context(BlockRef.class);
    if (wall == null) {
      return Outcome.MISSED;
    }
    scraped.put(use.player().uuid(), 0D);
    brake(use.player(), use.level(), wall);
    cue(use.player().location(), AgilityMoves.cue(CUE_BITE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  private void brake(PlayerRef player, int level, BlockRef wall) {
    double fall = -player.velocity().y();
    double held = fall * byLevel(getConfig().fallShareByLevel, level);
    MotionPush.velocity(player, player.velocity().withY(-held));
    player.setFallDistance(player.fallDistance() * (float) byLevel(getConfig().fallShareByLevel, level));
    double distance = scraped.merge(player.uuid(), held, Double::sum);
    if (distance >= 1D) {
      scraped.put(player.uuid(), distance - 1D);
      damageHand(player, 1);
    }
    cue(player.location(), new FxCue(CUE_GROOVE, AgilityMoves.args(this).id("block", wall.type())
        .number("dx", wall.x() + 0.5D - player.location().x()).number("dz", wall.z() + 0.5D - player.location().z())
        .number("pitch", Math.min(2.0D, 0.8D + fall)).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(wall.state()), 2, 0D, 0.5D, 0D, 0.1D, 0.02D));
    int stage = (int) Math.max(GROOVE_STAGE_MIN, Math.min(9D, GROOVE_STAGE_MIN + (fall * 6D)));
    MarkPort.current().crack(getId().toString(), wall.x() + "," + wall.y() + "," + wall.z(), player, wall.location(), stage,
        getConfig().grooveTicks);
  }

  /** A stone block the pickaxe can bite beside the player, or null. */
  private static @Nullable BlockRef wall(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    ItemRef pick = player.inventory().mainHand();
    for (int[] side : SIDES) {
      for (int dy = 0; dy <= 1; dy++) {
        BlockRef block = feet.relative(side[0], dy, side[1]);
        if (block.isSolid() && block.isPreferredTool(pick)) {
          return block;
        }
      }
    }
    return null;
  }

  @ConfigDescription("Sneaking while falling beside stone with a pickaxe slows the fall to a slide.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a scored groove stays on the rock after the pick passes.", impact = "Higher values leave the groove up longer.")
    int grooveTicks = 60;
    @ConfigDoc(value = "Share of the fall speed kept while braking at levels 1, 2 and 3.", impact = "Lower values slow the fall harder.")
    double[] fallShareByLevel = {0.6D, 0.5D, 0.4D};
    @ConfigDoc(value = "Least downward speed that starts the brake, in blocks per tick.", impact = "Higher values only brake real falls.")
    double minFallSpeed = 0.2D;
  }
}
