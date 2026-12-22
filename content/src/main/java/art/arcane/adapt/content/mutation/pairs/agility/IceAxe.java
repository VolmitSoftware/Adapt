package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Pickaxe, second ability: latched on a natural stone wall with a pickaxe in hand the latch never
 * slips, no charge is spent, and the look steers a climb up or a slide down, wearing the pickaxe one point per few
 * blocks.
 */
public final class IceAxe extends PairAbility<IceAxe.Config> {
  private static final Id CUE = Id.adapt("agility/ice_axe");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private static final double BITE_HEIGHT = 1.0D;
  private static final double BITE_SIDE = 0.3D;
  private final Map<UUID, Double> lastY = playerState();
  private final Map<UUID, Double> pulled = playerState();
  private final Map<UUID, Integer> blocks = playerState();

  public IceAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.holdLatch(getId(), (PlayerRef player) -> holds(player) && wall(player) != null);
  }

  @Override
  public void unregister() {
    Skyrunner.holdLatch(getId(), null);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().climbSpeedByLevel, level) * 20D, 1), 1);
    statLore(v, Format.f(getConfig().blocksPerDurability, 0), 2);
  }

  private boolean holds(PlayerRef player) {
    return getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand())
        && AgilityMoves.latchHeld(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!holds(player) || !AgilityMoves.latched(player)) {
      if (!lastY.isEmpty()) {
        forget(player.uuid());
      }
      return;
    }
    BlockRef wall = wall(player);
    if (wall == null) {
      forget(player.uuid());
      return;
    }
    int level = getActiveLevel(player);
    drive(player, level);
    double y = player.location().y();
    Double before = lastY.put(player.uuid(), y);
    if (before == null) {
      return;
    }
    double travelled = pulled.merge(player.uuid(), Math.abs(y - before), Double::sum);
    if (travelled >= 1D) {
      pulled.put(player.uuid(), travelled - 1D);
      fire(player, null, player.location(), false, wall);
    }
  }

  private void drive(PlayerRef player, int level) {
    float pitch = player.location().pitch();
    double speed = 0D;
    if (pitch < -getConfig().lookBand) {
      speed = byLevel(getConfig().climbSpeedByLevel, level);
    } else if (pitch > getConfig().lookBand) {
      speed = -getConfig().slideSpeed;
    }
    MotionPush.velocity(player, player.velocity().withY(speed));
    player.setFallDistance(0F);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef wall = context(BlockRef.class);
    if (wall == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int count = blocks.merge(player.uuid(), 1, Integer::sum);
    if (count >= getConfig().blocksPerDurability) {
      blocks.put(player.uuid(), 0);
      damageHand(player, 1);
    }
    addStat(player, "agility.ice-axe.blocks-climbed", 1);
    Face face = face(player, wall);
    cue(face.at(player), new FxCue(CUE, face.args(this, wall.type()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(wall.state()), 4, 0D, 0.1D, 0D, 0.2D, 0.03D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.4F, 1.4F));
    return Outcome.QUIET;
  }

  private void forget(UUID player) {
    lastY.remove(player);
    pulled.remove(player);
    blocks.remove(player);
  }

  /** The point the pick bites: hand height on the main-hand side, pressed onto the face of {@code wall} that looks at the player. */
  static Face face(PlayerRef player, BlockRef wall) {
    BlockRef feet = player.world().blockAt(player.location());
    int sx = wall.x() - feet.x();
    int sz = wall.z() - feet.z();
    Vec3 hand = player.location().position().add(0D, BITE_HEIGHT, 0D).add(FxAnchors.side(player, Hand.MAIN_HAND).multiply(BITE_SIDE));
    double y = clamp(hand.y(), wall.y(), wall.y() + 1D);
    Vec3 contact = sx != 0
        ? new Vec3(sx > 0 ? wall.x() : wall.x() + 1D, y, clamp(hand.z(), wall.z(), wall.z() + 1D))
        : new Vec3(clamp(hand.x(), wall.x(), wall.x() + 1D), y, sz > 0 ? wall.z() : wall.z() + 1D);
    return new Face(contact, -sx, -sz);
  }

  private static double clamp(double value, double low, double high) {
    return Math.max(low, Math.min(high, value));
  }

  /** Where the pick meets a wall face, and the face's outward normal. */
  record Face(Vec3 contact, double nx, double nz) {
    Loc at(PlayerRef player) {
      return player.location().withPosition(contact);
    }

    FxArgs.Builder args(IceAxe ability, Id block) {
      return AgilityMoves.args(ability).id("block", block).number("fx", contact.x()).number("fy", contact.y())
          .number("fz", contact.z()).number("nx", nx).number("nz", nz);
    }
  }

  /** A natural, unclaimed rock block beside the player the pick can hold, or null. */
  private @Nullable BlockRef wall(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int[] side : SIDES) {
      for (int dy = 0; dy <= 1; dy++) {
        BlockRef block = feet.relative(side[0], dy, side[1]);
        if (block.isSolid() && PickRock.natural(block) && canInteract(player, block.location())
            && checkRegion(player, block.location())) {
          return block;
        }
      }
    }
    return null;
  }

  @ConfigDescription("Latched on a natural stone wall with a pickaxe, you climb up or slide down without slipping.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Climb speed in blocks per tick at levels 1, 2 and 3.", impact = "Higher values climb faster.")
    double[] climbSpeedByLevel = {0.25D, 0.3D, 0.35D};
    @ConfigDoc(value = "Slide speed in blocks per tick when looking down.", impact = "Higher values slide faster.")
    double slideSpeed = 0.25D;
    @ConfigDoc(value = "Degrees of pitch around level inside which you hold still.", impact = "Higher values need a steeper look to move.")
    float lookBand = 20F;
    @ConfigDoc(value = "Blocks climbed or slid for one point of pickaxe durability.", impact = "Higher values spare the pickaxe.")
    int blocksPerDurability = 4;
  }
}
