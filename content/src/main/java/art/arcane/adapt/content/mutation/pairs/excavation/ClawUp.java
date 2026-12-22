package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.mutation.pairs.Earthworks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.api.world.BuildResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Agility, first ability: hold jump against a natural face of soil or stone with a shovel in hand
 * and claw straight up it. From level 2 a sneak clings in place; at level 3 the climb pulls over the top edge and digs
 * through soft overhangs. With the client mod the climb is the predicted CLIMB kernel; vanilla clients climb on a
 * hidden Levitation the client predicts.
 */
public final class ClawUp extends PairAbility<ClawUp.Config> {
  public static final Id KERNEL = Id.adapt("excavation/claw_up");
  private static final Id OWNER = Id.adapt("excavation/claw_up");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final String CLING_SLOT = "claw-up-cling";
  /** Ticks each grant of the climb's effects lasts; refreshed while the climb holds, so a lost update ends it. */
  private static final int HOLD_TICKS = 20;
  /** Levitation's hover amplifier: the client holds the body at zero vertical speed. */
  private static final int HOVER = 255;
  private static final int HANDHOLD_EVERY = 4;
  private static final int CACHED_FACES = 64;
  private static final int OVERHANG_WEAR = 1;
  private final MotionGrant kernel = MotionGrant.of(KERNEL);
  private final boolean nativeGravity = PlatformNeed.usable(List.of(PlatformNeed.nativeAttribute(Attributes.GRAVITY)));
  private final Map<UUID, Boolean> jumpKeys = playerState();
  private final Map<UUID, Climb> climbs = playerState();
  private final Map<UUID, Map<BlockPos, Boolean>> allowed = playerState();

  /** The face the body presses: the block in reach at eye height, else at the feet, and its column's direction. */
  record Face(BlockRef block, boolean natural, boolean soft, int dx, int dz, boolean open) {
  }

  /** A running climb: what it put on the player, its last height and the wear owed to the shovel. */
  private static final class Climb {
    private boolean lifting;
    private boolean clinging;
    private double lastY;
    private double worn;
    private int beats;

    private Climb(double y) {
      lastY = y;
    }
  }

  public ClawUp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    kernel.onAct(OWNER, (PlayerRef player, MotionResult result) -> acted(player));
  }

  @Override
  public void unregister() {
    kernel.clear(OWNER);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().softSpeedByLevel, level), 0) + " / "
        + Format.f(byLevel(getConfig().hardSpeedByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().clingFromLevel), 2);
    statLore(v, onOff(level >= getConfig().mantleFromLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    jumpKeys.put(e.player().uuid(), e.input().jump());
    update(e.player(), e.player().isSneaking());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    update(e.player(), e.player().isSneaking());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    update(e.player(), e.isSneaking());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stop(e.player());
    jumpKeys.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    climbs.putIfAbsent(use.player().uuid(), new Climb(use.player().location().y()));
    return Outcome.QUIET;
  }

  private void update(PlayerRef p, boolean sneaking) {
    int level = getActiveLevel(p);
    if (level <= 0 || ShovelInHand.resolve(p) == null || p.vehicle() != null || p.isFlying() || p.isInWater()
        || p.isGliding()) {
      stop(p);
      if (MotionGrant.live()) {
        kernel.sync(p, OWNER, new MotionTuning(0, Map.of()));
      }
      return;
    }
    Face face = face(p);
    if (MotionGrant.live()) {
      tune(p, level, face);
      return;
    }
    if (face == null || !face.natural()) {
      stop(p);
      return;
    }
    Climb climb = climbs.get(p.uuid());
    if (sneaking) {
      if (level >= getConfig().clingFromLevel && !p.isOnGround() && start(p, face)) {
        cling(p, climbs.get(p.uuid()));
      } else {
        stop(p);
      }
      return;
    }
    if (!jumping(p)) {
      stop(p);
      return;
    }
    if (face.open() && climb != null && climb.lifting && level >= getConfig().mantleFromLevel) {
      mantle(p, face);
      return;
    }
    if (start(p, face)) {
      lift(p, climbs.get(p.uuid()), face, level);
    }
  }

  private boolean start(PlayerRef p, Face face) {
    return climbs.containsKey(p.uuid()) || (fire(p, null, face.block().center(), false)
        && climbs.containsKey(p.uuid()));
  }

  /** The kernel climbs on the client; the server grants it only while the face in reach is one it may climb. */
  private void tune(PlayerRef p, int level, @Nullable Face face) {
    if (face != null && !face.natural()) {
      kernel.sync(p, OWNER, new MotionTuning(0, Map.of()));
      return;
    }
    kernel.sync(p, OWNER, new MotionTuning(level, Map.of(
        "softSpeed", byLevel(getConfig().softSpeedByLevel, level),
        "hardSpeed", byLevel(getConfig().hardSpeedByLevel, level),
        "cling", level >= getConfig().clingFromLevel ? 1D : 0D,
        "mantle", level >= getConfig().mantleFromLevel ? 1D : 0D)));
  }

  /** A tick the kernel climbed or clung: no fall, wear on the shovel, the handholds and the overhang dig. */
  private void acted(PlayerRef p) {
    int level = getActiveLevel(p);
    Face face = face(p);
    if (level <= 0 || face == null || !face.natural()) {
      return;
    }
    p.setFallDistance(0F);
    Climb climb = climbs.computeIfAbsent(p.uuid(), (UUID id) -> new Climb(p.location().y()));
    wear(p, climb, face.soft());
    handhold(p, climb, face);
    if (level >= getConfig().mantleFromLevel) {
      overhang(p);
    }
  }

  private void lift(PlayerRef p, @Nullable Climb climb, Face face, int level) {
    if (climb == null) {
      return;
    }
    releaseCling(p, climb);
    double speed = face.soft() ? byLevel(getConfig().softSpeedByLevel, level) : byLevel(getConfig().hardSpeedByLevel, level);
    int amplifier = Math.max(0, (int) Math.round(speed) - 1);
    EffectInstance held = p.effect(LEVITATION);
    if (held == null || held.amplifier() != amplifier || held.durationTicks() < HOLD_TICKS / 2) {
      p.removeEffect(LEVITATION);
      p.addEffect(EffectInstance.of(LEVITATION, HOLD_TICKS, amplifier).withIcon(false));
    }
    climb.lifting = true;
    p.setFallDistance(0F);
    wear(p, climb, face.soft());
    handhold(p, climb, face);
    if (level >= getConfig().mantleFromLevel) {
      overhang(p);
    }
  }

  private void cling(PlayerRef p, @Nullable Climb climb) {
    if (climb == null) {
      return;
    }
    if (climb.lifting) {
      p.removeEffect(LEVITATION);
      climb.lifting = false;
    }
    if (nativeGravity) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), CLING_SLOT, Attributes.GRAVITY, -1D,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, HOLD_TICKS);
      if (!climb.clinging) {
        p.setVelocity(p.velocity().withY(0D));
      }
    } else {
      p.addEffect(EffectInstance.of(LEVITATION, HOLD_TICKS, HOVER).withIcon(false));
      p.addEffect(EffectInstance.of(SLOW_FALLING, HOLD_TICKS, 0).withIcon(false));
    }
    climb.clinging = true;
    climb.lastY = p.location().y();
    p.setFallDistance(0F);
  }

  private void releaseCling(PlayerRef p, Climb climb) {
    if (!climb.clinging) {
      return;
    }
    climb.clinging = false;
    if (nativeGravity) {
      AdaptAttributeService.get().remove(p, getId().toString(), CLING_SLOT, Attributes.GRAVITY);
    } else {
      p.removeEffect(LEVITATION);
      p.removeEffect(SLOW_FALLING);
    }
  }

  /** The face ended below the eyes: one push up and over the edge, and the climb is done. */
  private void mantle(PlayerRef p, Face face) {
    stop(p);
    double push = getConfig().mantlePush;
    p.setVelocity(new Vec3(face.dx() * push, ExcavationMotion.launchSpeed(getConfig().mantleHeight), face.dz() * push));
    p.setFallDistance(0F);
  }

  /** Digs a soft natural overhang straight above the head, two cells, into the inventory. */
  private void overhang(PlayerRef p) {
    Loc at = p.location();
    List<BlockRef> cells = new ArrayList<>(2);
    for (int up = 2; up <= 3; up++) {
      BlockRef cell = at.world().blockAt(at.blockX(), at.blockY() + up, at.blockZ());
      if (!ExcavationSoftFall.isSoftGround(cell.type())) {
        break;
      }
      cells.add(cell);
    }
    if (!cells.isEmpty()) {
      Earthworks.dig(this, p, cells, new Earthworks.Rules(false, false, OVERHANG_WEAR, cells.size()),
          (BuildResult result) -> {
          });
    }
  }

  /** One shovel durability for each {@code durabilityBlocksSoft} or {@code durabilityBlocksHard} blocks climbed. */
  private void wear(PlayerRef p, Climb climb, boolean soft) {
    double y = p.location().y();
    double rise = y - climb.lastY;
    climb.lastY = y;
    int per = Math.max(1, soft ? getConfig().durabilityBlocksSoft : getConfig().durabilityBlocksHard);
    if (rise <= 0D) {
      return;
    }
    climb.worn += rise;
    while (climb.worn >= per) {
      climb.worn -= per;
      damageHand(p, 1);
    }
  }

  /** Crumbs of the face's own block break off at the hands every few ticks, with its step sound. */
  private void handhold(PlayerRef p, Climb climb, Face face) {
    if (climb.beats++ % HANDHOLD_EVERY != 0) {
      return;
    }
    Loc at = p.location();
    BlockRef block = face.block();
    double planeX = face.dx() == 0 ? at.x() : block.x() + (face.dx() > 0 ? 0D : 1D);
    double planeZ = face.dz() == 0 ? at.z() : block.z() + (face.dz() > 0 ? 0D : 1D);
    Loc contact = new Loc(at.world(), planeX, at.y() + FxAnchors.HAND_HEIGHT, planeZ);
    BlockStateRef state = block.state();
    Id step = stepSound(state.breakSound());
    ExcavationFidelity.cue(this, contact, "claw_up", FxArgs.builder().id("block", block.type()).id("sound", step)
            .vector("direction", new Vec3(face.dx(), 0D, face.dz())).build(), FxPriority.TRAIL, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(state), 4, -face.dx() * 0.1D, 0D, -face.dz() * 0.1D, 0.12D, 0.02D)
            .sound(step, 0.4F, 1.0F));
  }

  /** The step sound of a block's sound group, read from its break sound. */
  static Id stepSound(Id breakSound) {
    String path = breakSound.path();
    return path.endsWith(".break") ? Id.of(breakSound.namespace(), path.substring(0, path.length() - 6) + ".step")
        : breakSound;
  }

  private void stop(PlayerRef p) {
    allowed.remove(p.uuid());
    Climb climb = climbs.remove(p.uuid());
    if (climb == null) {
      return;
    }
    if (climb.lifting) {
      p.removeEffect(LEVITATION);
    }
    releaseCling(p, climb);
  }

  private boolean jumping(PlayerRef p) {
    Optional<PlayerInput> input = Integrations.input(p);
    if (input.isPresent()) {
      return input.get().jump();
    }
    Boolean key = jumpKeys.get(p.uuid());
    return key != null ? key : p.location().pitch() <= -getConfig().pitchGesture;
  }

  /** The solid block in reach ahead of the body, at eye height first, then at the feet; null when there is none. */
  @Nullable Face face(PlayerRef p) {
    Loc at = p.location();
    double yaw = Math.toRadians(at.yaw());
    double lookX = -Math.sin(yaw);
    double lookZ = Math.cos(yaw);
    int dx = Math.abs(lookX) >= Math.abs(lookZ) ? (int) Math.signum(lookX) : 0;
    int dz = dx == 0 ? (int) Math.signum(lookZ) : 0;
    double reach = getConfig().reach;
    int x = (int) Math.floor(at.x() + dx * reach);
    int z = (int) Math.floor(at.z() + dz * reach);
    BlockRef feet = at.world().blockAt(x, at.blockY(), z);
    BlockRef eye = at.world().blockAt(x, at.blockY() + 1, z);
    if (!eye.isSolid() && !feet.isSolid()) {
      return null;
    }
    BlockRef block = eye.isSolid() ? eye : feet;
    boolean natural = climbable(p, block) && (!eye.isSolid() || !feet.isSolid() || climbable(p, feet));
    return new Face(block, natural, ExcavationSoftFall.isSoftGround(block.type()), dx, dz, !eye.isSolid());
  }

  private boolean climbable(PlayerRef p, BlockRef block) {
    Id type = block.type();
    if ((!ExcavationSoftFall.isSoftGround(type) && !ExcavationBlocks.isNaturalRock(type))
        || XpProvenance.isPlayerPlaced(block)) {
      return false;
    }
    Map<BlockPos, Boolean> cache = allowed.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (cache.size() > CACHED_FACES) {
      cache.clear();
    }
    return cache.computeIfAbsent(block.pos(), (BlockPos pos) -> canBlockBreak(p, block.location()));
  }

  @ConfigDescription("Hold jump against a natural wall with a shovel in hand to climb it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Climb speed on soft faces at levels 1, 2 and 3, in blocks per second.", impact = "Higher values climb soil faster.")
    double[] softSpeedByLevel = {4D, 5D, 7D};
    @ConfigDoc(value = "Climb speed on hard natural faces at levels 1, 2 and 3, in blocks per second.", impact = "Higher values climb stone faster.")
    double[] hardSpeedByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Upward look in degrees that counts as holding jump where the client sends no jump key.", impact = "Lower values start the climb with a smaller look up.")
    double pitchGesture = 40D;
    @ConfigDoc(value = "Blocks climbed on soft faces for each point of shovel durability.", impact = "Higher values wear the shovel less.")
    int durabilityBlocksSoft = 2;
    @ConfigDoc(value = "Blocks climbed on hard faces for each point of shovel durability.", impact = "Higher values wear the shovel less.")
    int durabilityBlocksHard = 1;
    @ConfigDoc(value = "Level from which sneaking against a face clings in place.", impact = "Lower values unlock the cling sooner.")
    int clingFromLevel = 2;
    @ConfigDoc(value = "Level from which the climb pulls over the top edge and digs through soft overhangs.", impact = "Lower values unlock the mantle sooner.")
    int mantleFromLevel = 3;
    @ConfigDoc(value = "Blocks from the body's centre that a face may be and still be gripped.", impact = "Higher values grip faces from farther away.")
    double reach = 0.55D;
    @ConfigDoc(value = "Height of the lift over the top edge, in blocks.", impact = "Higher values clear taller lips.")
    double mantleHeight = 1.1D;
    @ConfigDoc(value = "Speed toward the face when pulling over its edge, in blocks per tick.", impact = "Higher values land farther onto the top.")
    double mantlePush = 0.25D;
  }
}
