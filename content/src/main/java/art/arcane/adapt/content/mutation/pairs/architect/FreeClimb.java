package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Agility, first ability: blocks you placed at least a few seconds ago are holds. Sneak in the air
 * beside one to hang still, build from the wall with extra reach, and let go to kick off; the first kick of an airtime
 * hands back every Skyrunner charge and Air Dash. Each airtime has a hang budget that only footing refills.
 */
public final class FreeClimb extends PairAbility<FreeClimb.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final String HOLD_SLOT = "free_climb";
  private static final int HOVER_AMPLIFIER = 255;
  private static final double BODY_HALF_WIDTH = 0.3D;
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final Map<UUID, Hold> holds = playerState();
  private final Map<UUID, Integer> spentTicks = playerState();
  private final Map<UUID, Boolean> refilled = playerState();

  /** One hang: the wall, the face side that faces the player, ticks held and the ticks this latch may last. */
  private record Hold(BlockRef wall, Vec3 normal, int[] held, int allowed, TaskHandle task) {
  }

  public FreeClimb(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    needs(PlatformNeed.attribute(Attributes.GRAVITY));
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.yieldLatch(getId(), (PlayerRef player) -> holds.containsKey(player.uuid()) || latchable(player));
  }

  /** The player is in the air beside a hold of theirs with hang time left, so the press is Free Climb's. */
  private boolean latchable(PlayerRef player) {
    return !RecentStep.grounded(player) && getActiveLevel(player) > 0 && budgetLeft(player) > 0 && hold(player) != null;
  }

  @Override
  public void unregister() {
    Skyrunner.yieldLatch(getId(), null);
    for (Hold hold : holds.values()) {
      hold.task().cancel();
    }
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hangMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().budgetMillisByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().launchBonusByLevel, level), 0), 3);
    statLore(v, Format.f(byLevel(getConfig().reachBonusByLevel, level), 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (RecentStep.grounded(player) && (spentTicks.containsKey(player.uuid()) || refilled.containsKey(player.uuid())
        || holds.containsKey(player.uuid()))) {
      letGo(player, false);
      spentTicks.remove(player.uuid());
      refilled.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      if (holds.containsKey(player.uuid())) {
        letGo(player, true);
      }
      return;
    }
    if (holds.containsKey(player.uuid()) || player.isFlying() || !player.gameMode().isSurvivalLike() || !latchable(player)) {
      return;
    }
    BlockRef wall = hold(player);
    if (wall != null) {
      fire(player, null, wall.center(), false, wall);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && holds.containsKey(player.uuid())) {
      letGo(player, false);
    }
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    letGo(e.player(), false);
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    letGo(e.player(), false);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    letGo(e.player(), false);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    letGo(e.player(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef wall = context(BlockRef.class);
    PlayerRef player = use.player();
    int left = budgetLeft(player);
    if (wall == null || left <= 0) {
      return Outcome.MISSED;
    }
    int allowed = Math.min(left, ticks(byLevel(getConfig().hangMillisByLevel, use.level())));
    int[] held = new int[1];
    Vec3 normal = normal(player, wall);
    TaskHandle task = AdaptApi.scheduler().repeatEntity(player, () -> tick(player), 1L, 1L, () -> holds.remove(player.uuid()));
    holds.put(player.uuid(), new Hold(wall, normal, held, allowed, task));
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    hover(player, allowed);
    ArchitectReach.bonus(player, getId(), byLevel(getConfig().reachBonusByLevel, use.level()), allowed);
    Id hitSound = materialSound(wall, "hit");
    cue(face(player, wall, normal), new FxCue(ArchitectDeclarations.Cues.FREE_CLIMB, FxArgs.builder()
            .id("block", wall.type()).vector("normal", normal).flag("launch", false).id("sound", hitSound).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(wall.state()), getConfig().latchChips, 0.25D)
            .sound(hitSound, 0.4F, 1.2F));
    return Outcome.QUIET;
  }

  private void tick(PlayerRef player) {
    Hold hold = holds.get(player.uuid());
    if (hold == null) {
      return;
    }
    hold.held()[0]++;
    if (hold.held()[0] >= hold.allowed() || hold.wall().isAir()) {
      letGo(player, false);
    } else if (!gravityHold() && hold.held()[0] % getConfig().refreshTicks == 0) {
      hover(player, hold.allowed() - hold.held()[0]);
    }
  }

  /** Ends the hang; {@code launch} kicks off the wall as a released wall jump. */
  private void letGo(PlayerRef player, boolean launch) {
    Hold hold = holds.remove(player.uuid());
    if (hold == null) {
      return;
    }
    hold.task().cancel();
    spentTicks.merge(player.uuid(), hold.held()[0], Integer::sum);
    if (gravityHold()) {
      AdaptAttributeService.get().remove(player, getId().toString(), HOLD_SLOT, Attributes.GRAVITY);
    } else {
      player.removeEffect(LEVITATION);
    }
    ArchitectReach.bonus(player, getId(), 0D, 0);
    player.setFallDistance(0F);
    if (!launch || !player.isOnline() || player.isDead()) {
      return;
    }
    int level = Math.max(1, getActiveLevel(player));
    double speed = getConfig().launchSpeed * (1D + byLevel(getConfig().launchBonusByLevel, level));
    player.setVelocity(player.velocity().withY(Math.max(player.velocity().y(), speed)));
    if (refilled.putIfAbsent(player.uuid(), true) == null) {
      Skyrunner skyrunner = owned(Skyrunner.ID, Skyrunner.class);
      if (skyrunner != null) {
        skyrunner.refreshCharge(player);
      }
      AgilityAirDash dash = owned(AgilityAirDash.ID, AgilityAirDash.class);
      if (dash != null) {
        dash.refillCharges(player);
      }
    }
    cue(face(player, hold.wall(), hold.normal()), new FxCue(ArchitectDeclarations.Cues.FREE_CLIMB, FxArgs.builder()
            .id("block", hold.wall().type()).vector("normal", hold.normal()).flag("launch", true)
            .id("sound", materialSound(hold.wall(), "hit")).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .dustRing(SkillMaterial.AGILITY_AIR, 0.5D, getConfig().launchRingPoints, 0.6F)
            .sound(Id.minecraft("entity.player.attack.sweep"), 0.3F, 1.4F));
  }

  /** Hangs the player still: gravity off where the attribute exists, else the hidden hover levitation. */
  private void hover(PlayerRef player, int ticks) {
    if (gravityHold()) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), HOLD_SLOT, Attributes.GRAVITY, -1D,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, Math.max(1, ticks));
      return;
    }
    player.removeEffect(LEVITATION);
    player.addEffect(EffectInstance.of(LEVITATION, Math.min(Math.max(1, ticks), getConfig().refreshTicks * 2), HOVER_AMPLIFIER)
        .withAmbient(true).withParticles(false).withIcon(false));
  }

  private static boolean gravityHold() {
    return PlatformNeed.usable(AgilityWallLatch.NEEDS);
  }

  private int budgetLeft(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0 : ticks(byLevel(getConfig().budgetMillisByLevel, level)) - spentTicks.getOrDefault(player.uuid(), 0);
  }

  /** A side or head-height block of yours old enough to hold, its face within reach of the body; null when none. */
  private @Nullable BlockRef hold(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    long now = System.currentTimeMillis();
    for (BlockRef level : new BlockRef[]{feet, feet.relative(BlockFace.UP)}) {
      for (BlockFace side : SIDES) {
        BlockRef wall = level.relative(side);
        if (!wall.isSolid() || gap(player, wall, side) > getConfig().faceReach) {
          continue;
        }
        OwnedPlacements.Mark mark = OwnedPlacements.at(wall);
        if (mark != null && mark.owner().equals(player.uuid()) && now - mark.placedAtMillis() >= getConfig().holdMinAgeMillis) {
          return wall;
        }
      }
    }
    return null;
  }

  /** Blocks between the side of the player's body and the near face of {@code wall} on {@code side}. */
  private static double gap(PlayerRef player, BlockRef wall, BlockFace side) {
    Loc at = player.location();
    return switch (side) {
      case EAST -> wall.x() - (at.x() + BODY_HALF_WIDTH);
      case WEST -> (at.x() - BODY_HALF_WIDTH) - (wall.x() + 1D);
      case SOUTH -> wall.z() - (at.z() + BODY_HALF_WIDTH);
      default -> (at.z() - BODY_HALF_WIDTH) - (wall.z() + 1D);
    };
  }

  /** The unit vector out of the wall's face toward the player. */
  private static Vec3 normal(PlayerRef player, BlockRef wall) {
    Loc at = player.location();
    Vec3 out = new Vec3(at.x() - (wall.x() + 0.5D), 0D, at.z() - (wall.z() + 0.5D));
    return Math.abs(out.x()) >= Math.abs(out.z()) ? new Vec3(Math.signum(out.x()), 0D, 0D) : new Vec3(0D, 0D, Math.signum(out.z()));
  }

  /** The point on the wall's face level with the player's hands. */
  private static Loc face(PlayerRef player, BlockRef wall, Vec3 normal) {
    Loc at = player.location();
    double x = normal.x() == 0D ? at.x() : wall.x() + 0.5D + (normal.x() * 0.5D);
    double z = normal.z() == 0D ? at.z() : wall.z() + 0.5D + (normal.z() * 0.5D);
    return new Loc(at.world(), x, at.y() + 1D, z);
  }

  /** The block's own sound of {@code kind} (hit, place), from its break sound's group. */
  static Id materialSound(BlockRef block, String kind) {
    Id broken = block.state().breakSound();
    String path = broken.path();
    return path.endsWith(".break") ? Id.of(broken.namespace(), path.substring(0, path.length() - 5) + kind) : broken;
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("Blocks you placed a while ago are holds: hang from them in the air, build from the wall, then kick off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest one latch holds you at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hang longer per latch.")
    long[] hangMillisByLevel = {3_000L, 5_000L, 8_000L};
    @ConfigDoc(value = "Hang time per airtime at levels 1, 2 and 3, in milliseconds; standing on the ground refills it.", impact = "Higher values climb taller walls in one go.")
    long[] budgetMillisByLevel = {8_000L, 12_000L, 20_000L};
    @ConfigDoc(value = "How old a block you placed must be before it holds you, in milliseconds.", impact = "Lower values let fresh blocks hold, which climbs faster than pillaring.")
    long holdMinAgeMillis = 10_000L;
    @ConfigDoc(value = "Share added to the kick off the wall at levels 1, 2 and 3.", impact = "Higher values launch higher.")
    double[] launchBonusByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Extra block reach while hanging at levels 1, 2 and 3, in blocks.", impact = "Higher values build farther from the wall.")
    double[] reachBonusByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Upward speed of a kick before the bonus, in blocks per tick.", impact = "Higher values launch higher.")
    double launchSpeed = 0.625D;
    @ConfigDoc(value = "Most gap between your body and the wall face that still latches, in blocks.", impact = "Higher values latch from farther off the wall.")
    double faceReach = 0.6D;
    @ConfigDoc(value = "Ticks between refreshes of the hover where the server has no gravity attribute.", impact = "Lower values send more effect updates.")
    int refreshTicks = 20;
    @ConfigDoc(value = "Block chips shown at your hands on a latch for players without the client mod.", impact = "Higher values show more chips.")
    int latchChips = 6;
    @ConfigDoc(value = "Dust points in the ring left on the wall by a kick, for players without the client mod.", impact = "Higher values draw a fuller ring.")
    int launchRingPoints = 10;
  }
}
