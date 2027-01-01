package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Agility, third ability: a right click with a pickaxe at natural rock or ore out of reach hooks it.
 * Ore breaks where it stands, with Motherlode its whole vein, and the drops come back to your inventory. Unless you
 * are sneaking when the hook sets, the line then reels you to the face and you hold on as a Wall Jump latch does
 * until you jump or sneak.
 */
public final class SeamHook extends PairAbility<SeamHook.Config> {
  private static final Id REEL_SOUND = Id.minecraft("entity.fishing_bobber.retrieve");
  private final Map<UUID, Reel> reels = new ConcurrentHashMap<>();
  private final Map<UUID, PlayerInput> inputs = new ConcurrentHashMap<>();
  private final AgilityWallLatch latch = new AgilityWallLatch(this, new ConcurrentHashMap<>());

  public SeamHook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
    requires(AgilityWallJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || player.isSneaking() || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || reels.containsKey(player.uuid())) {
      return;
    }
    Loc eye = player.eyeLocation();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), eye.direction(), byLevel(getConfig().reachByLevel, level),
        false);
    if (hit == null || hit.position().subtract(eye.position()).length() < getConfig().minReach || !rock(hit.block())) {
      return;
    }
    fire(player, null, hit.block().center(), false, hit);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef player = e.player();
    PlayerInput was = inputs.put(player.uuid(), e.input());
    Reel reel = reels.get(player.uuid());
    if (reel != null && reel.latched && e.input().jump() && (was == null || !was.jump())) {
      end(player, reel);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityKnockbackEvent e) {
    Reel reel = reels.get(e.entity().uuid());
    if (reel != null && !reel.latched && e.entity() instanceof PlayerRef player) {
      end(player, reel);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    inputs.remove(player.uuid());
    Reel reel = reels.get(player.uuid());
    if (reel != null) {
      end(player, reel);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockHit hit = context(BlockHit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef target = hit.block();
    boolean ore = PickaxeVein.isOre(target.type());
    BlockStateRef state = target.state();
    if (ore && mine(player, target) <= 0) {
      return Outcome.MISSED;
    }
    boolean airborne = !player.isOnGround();
    damageHand(player, getConfig().hookDurability);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    line(player, hit, state, ore);
    if (airborne) {
      Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      if (skyrunner != null) {
        skyrunner.refundCharge(player);
      }
    }
    BlockRef front = target.relative(struckFace(hit, player.eyeLocation().direction()));
    Loc arrival = new Loc(front.world(), front.x() + 0.5D, front.y(), front.z() + 0.5D);
    Reel reel = new Reel(arrival);
    reels.put(player.uuid(), reel);
    reel.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, reel), Math.max(1, getConfig().releaseTicks),
        1L, () -> reels.remove(player.uuid(), reel));
    if (reel.task == null) {
      reels.remove(player.uuid(), reel);
    }
    return Outcome.QUIET;
  }

  /** Breaks the ore, and with Motherlode its vein, with the held pickaxe into the inventory; the blocks broken. */
  private int mine(PlayerRef player, BlockRef origin) {
    List<BlockRef> cells = new ArrayList<>();
    cells.add(origin);
    Motherlode motherlode = PairAbility.owned(Motherlode.ID, Motherlode.class);
    if (motherlode != null && motherlode.getActiveLevel(player) > 0) {
      cells.addAll(motherlode.veinOf(player, origin, getConfig().maxVein));
    }
    ItemRef pick = player.inventory().mainHand();
    int mined = 0;
    for (BlockRef cell : cells) {
      if (Mutations.farmed(cell) || !canBlockBreak(player, cell.location()) || !BonusBreaks.canCharge(pick, 1)) {
        if (cell == origin) {
          return 0;
        }
        continue;
      }
      if (BonusBreaks.breakBlockWith(player, cell, pick, 1, BonusBreaks.Drops.INVENTORY)) {
        mined++;
      } else if (cell == origin) {
        return 0;
      }
    }
    return mined;
  }

  private void step(PlayerRef player, Reel reel) {
    reel.ticks++;
    if (!player.isOnline()) {
      end(player, reel);
      return;
    }
    if (!reel.started) {
      reel.started = true;
      if (player.isSneaking() || !pull(player, reel)) {
        end(player, reel);
      }
      return;
    }
    if (!reel.latched) {
      if (player.location().distance(reel.arrival) <= getConfig().arriveDistance || reel.ticks > reel.travelTicks) {
        BlockRef wall = latch.findWall(player);
        if (wall == null) {
          end(player, reel);
          return;
        }
        reel.wall = wall;
        reel.latched = true;
        reel.latchedAt = reel.ticks;
        player.setFallDistance(0F);
        fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_HIT, 0.5F, 1.0F);
      }
      return;
    }
    if (player.isSneaking() || player.isOnGround() || reel.ticks - reel.latchedAt > getConfig().maxLatchTicks) {
      end(player, reel);
      return;
    }
    latch.hold(player, reel.wall);
  }

  /** Starts the pull toward the arrival; false when the arrival is refused. */
  private boolean pull(PlayerRef player, Reel reel) {
    Loc origin = player.location();
    Loc admitted = RiftBlink.admitPredicted(this, player, origin, reel.arrival);
    if (admitted == null) {
      return false;
    }
    Vec3 toward = admitted.position().subtract(origin.position());
    double distance = toward.length();
    if (distance < 1.0E-3D) {
      return true;
    }
    double speed = Math.min(getConfig().maxSpeed, distance * getConfig().speedPerBlock);
    MotionPush.velocity(player, toward.normalize().multiply(speed).add(0D, getConfig().lift, 0D));
    player.setFallDistance(0F);
    reel.travelTicks = reel.ticks + (int) Math.ceil(distance / Math.max(0.2D, speed)) + getConfig().travelSlackTicks;
    fx(origin, FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(REEL_SOUND, 0.6F, 1.0F);
    return true;
  }

  /** The line to the face, drawn in the struck block's material from before the hook broke it. */
  private void line(PlayerRef player, BlockHit hit, BlockStateRef state, boolean ore) {
    Vec3 to = hit.position();
    cue(player.location(), new FxCue(PickaxesDeclarations.CUE_SEAM_HOOK, FxArgs.builder().vector("to", to)
            .id("block", state.type()).flag("ore", ore).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          Vec3 from = player.location().position().add(0D, 1D, 0D);
          Vec3 span = to.subtract(from);
          fallback.particle(Particles.blockCrack(state), 6, span.x(), span.y(), span.z(), 0.2D, 0.05D)
              .line(Particles.blockCrack(state), span.x(), span.y() + 1D, span.z(),
                  Math.max(4, (int) span.length()))
              .sound(Sounds.BLOCK_STONE_BREAK, 0.6F, 1.1F);
        });
  }

  private void end(PlayerRef player, Reel reel) {
    reels.remove(player.uuid(), reel);
    if (reel.task != null) {
      reel.task.cancel();
    }
    if (reel.latched) {
      latch.release(player);
    }
  }

  /** The face the ray struck; where the platform does not say, the face turned toward the look's main axis. */
  static BlockFace struckFace(BlockHit hit, Vec3 look) {
    if (hit.face() != null && hit.face() != BlockFace.SELF) {
      return hit.face();
    }
    double ax = Math.abs(look.x());
    double ay = Math.abs(look.y());
    double az = Math.abs(look.z());
    if (ay > ax && ay > az) {
      return look.y() > 0D ? BlockFace.DOWN : BlockFace.UP;
    }
    if (ax > az) {
      return look.x() > 0D ? BlockFace.WEST : BlockFace.EAST;
    }
    return look.z() > 0D ? BlockFace.NORTH : BlockFace.SOUTH;
  }

  static boolean rock(BlockRef block) {
    return PickaxeSignals.NATURAL_ROCK.contains(block.type()) && !Mutations.farmed(block);
  }

  static final class Reel {
    final Loc arrival;
    int ticks;
    int travelTicks;
    int latchedAt;
    boolean started;
    boolean latched;
    BlockRef wall;
    TaskHandle task;

    Reel(Loc arrival) {
      this.arrival = arrival;
    }
  }

  @ConfigDescription("Hook distant ore or rock with a pickaxe: ore breaks into your inventory, then you are reeled to the face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks you can hook at levels 1, 2 and 3.", impact = "Higher values reach farther ore.")
    double[] reachByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Blocks within which the hook does nothing, left to your normal reach.", impact = "Higher values hook only farther faces.")
    double minReach = 4D;
    @ConfigDoc(value = "Durability each hook costs on top of each block mined.", impact = "Higher values wear the pickaxe faster.")
    int hookDurability = 1;
    @ConfigDoc(value = "Most extra vein blocks broken with Motherlode, under Motherlode's own cap.", impact = "Higher values take bigger veins.")
    int maxVein = 64;
    @ConfigDoc(value = "Ticks after the hook before the reel starts; sneaking then stays put.", impact = "Higher values give more time to choose.")
    int releaseTicks = 4;
    @ConfigDoc(value = "Pull speed per block of distance.", impact = "Higher values reel you in faster.")
    double speedPerBlock = 0.25D;
    @ConfigDoc(value = "Highest pull speed.", impact = "Higher values allow faster long reels.")
    double maxSpeed = 2D;
    @ConfigDoc(value = "Extra upward speed so the pull clears the floor.", impact = "Higher values arc the reel higher.")
    double lift = 0.2D;
    @ConfigDoc(value = "Blocks from the arrival that count as arrived.", impact = "Higher values latch sooner.")
    double arriveDistance = 1.2D;
    @ConfigDoc(value = "Ticks past the expected travel time before the reel latches wherever you are.", impact = "Higher values wait longer for a slow reel.")
    int travelSlackTicks = 6;
    @ConfigDoc(value = "Most ticks you hold the face before you let go on your own.", impact = "Higher values hang longer.")
    int maxLatchTicks = 200;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
