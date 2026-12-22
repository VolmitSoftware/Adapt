package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Rift, second ability: a sneaking right click with the Grappling Line hooks a point far out and blinks
 * you there for an ender pearl, momentum kept. A hooked small mob is pulled through the rift to your feet; a large one
 * blinks you to melee reach beside it.
 */
public final class RiftLine extends PairAbility<RiftLine.Config> {
  static final Id CUE = Id.adapt("agility/rift_line");
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Long> dashBonusUntil = playerState();
  private final Map<UUID, Long> readyAt = playerState();

  public RiftLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachBonusByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
    statLore(v, Format.pc(getConfig().dashBonus, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.grappleHook(getId(), new Skyrunner.GrappleHook() {
      @Override
      public double reachBonus(PlayerRef p) {
        return engaged(p) ? byLevel(getConfig().reachBonusByLevel, getActiveLevel(p)) : 0D;
      }

      @Override
      public boolean hookEntity(PlayerRef p, LivingRef target) {
        return engaged(p) && pullable(p, target);
      }

      @Override
      public void reelStarted(PlayerRef p, Loc arrival) {
        started(p, arrival);
      }
    });
    AgilityAirDash.contributeSpeed(getId(), (PlayerRef p) -> dashBonusActive(p) ? 1D + getConfig().dashBonus : 1D);
  }

  @Override
  public void unregister() {
    Skyrunner.grappleHook(getId(), null);
    AgilityAirDash.contributeSpeed(getId(), (PlayerRef p) -> 1D);
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    dashBonusUntil.remove(id);
    readyAt.remove(id);
  }

  /** Whether a sneaking grapple of {@code p} would run the rift: level, a pearl in the pack and the cooldown over. */
  boolean engaged(PlayerRef p) {
    if (getActiveLevel(p) <= 0 || !requirementsMet(p) || !p.isSneaking() || !p.inventory().contains(PEARL, 1)) {
      return false;
    }
    Long ready = readyAt.get(p.uuid());
    return ready == null || AgilityMoves.now() >= ready;
  }

  private boolean dashBonusActive(PlayerRef p) {
    Long until = dashBonusUntil.get(p.uuid());
    return until != null && AgilityMoves.now() < until;
  }

  /** Mobs only, never a boss, villager, golem, mount, pet of another player or name-tagged mob, and only where the player may act. */
  boolean pullable(PlayerRef p, EntityRef target) {
    if (!(target instanceof MobRef mob) || target.uuid().equals(p.uuid()) || target.tameOwner() != null
        || target.has(EntityTrait.VILLAGER) || target.has(EntityTrait.GOLEM) || target.has(EntityTrait.HORSE)
        || !TargetRules.movable(p, mob)) {
      return false;
    }
    Loc at = target.location();
    return canInteract(p, at) && checkRegion(p, at) && checkRegion(p, p.location());
  }

  void started(PlayerRef p, Loc arrival) {
    if (!engaged(p)) {
      return;
    }
    fire(p, creatureAt(p, arrival), arrival, false);
  }

  private @Nullable LivingRef creatureAt(PlayerRef p, Loc arrival) {
    Vec3 at = arrival.position();
    double radius = getConfig().anchorRadius;
    LivingRef best = null;
    double nearest = radius * radius;
    for (EntityRef entity : arrival.world().entitiesIn(new Box(at.x(), at.y(), at.z(), at.x(), at.y(), at.z()).expand(radius + 1D),
        (EntityRef candidate) -> candidate instanceof LivingRef && pullable(p, candidate))) {
      LivingRef living = (LivingRef) entity;
      double distance = living.location().add(0D, living.height() * 0.5D, 0D).position().subtract(at).lengthSquared();
      if (distance <= nearest) {
        nearest = distance;
        best = living;
      }
    }
    return best;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc anchor = use.at();
    if (anchor == null || !p.inventory().contains(PEARL, 1)) {
      return Outcome.MISSED;
    }
    LivingRef creature = use.target();
    if (creature == null) {
      Loc stand = standing(p, anchor);
      return stand != null && blink(p, stand, use.level()) ? Outcome.QUIET : Outcome.MISSED;
    }
    if (creature.width() <= getConfig().maxPulledWidth && creature.height() <= getConfig().maxPulledHeight) {
      return pull(p, creature, use.level());
    }
    Loc beside = beside(p, creature);
    return beside != null && blink(p, beside, use.level()) ? Outcome.QUIET : Outcome.MISSED;
  }

  /** The nearest open spot to the hooked point, drawn back along the line of sight, where the player has room to stand. */
  private @Nullable Loc standing(PlayerRef p, Loc anchor) {
    Vec3 hook = anchor.position();
    Vec3 line = hook.subtract(p.eyeLocation().position());
    if (line.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Vec3 base = hook.subtract(line.normalize().multiply(getConfig().standOff));
    Loc facing = p.location();
    for (double drop : getConfig().standDrops) {
      Loc candidate = new Loc(anchor.world(), base.x(), base.y() - drop, base.z(), facing.yaw(), facing.pitch());
      if (RiftBlinkPath.isSafeDestination(candidate, p.height())) {
        return candidate;
      }
    }
    return null;
  }

  /** A spot at melee reach from {@code creature} on the player's side of it, turned to face it. */
  private @Nullable Loc beside(PlayerRef p, LivingRef creature) {
    Loc at = creature.location();
    Vec3 away = p.location().position().subtract(at.position()).withY(0D);
    if (away.lengthSquared() < 1.0E-4D) {
      away = p.location().direction().withY(0D).multiply(-1D);
    }
    if (away.lengthSquared() < 1.0E-4D) {
      return null;
    }
    Vec3 out = away.normalize().multiply(creature.width() * 0.5D + getConfig().meleeReach);
    float yaw = (float) Math.toDegrees(Math.atan2(out.x(), -out.z()));
    Loc candidate = new Loc(at.world(), at.x() + out.x(), at.y(), at.z() + out.z(), yaw, 0F);
    return RiftBlinkPath.isSafeDestination(candidate, p.height()) ? candidate : null;
  }

  private boolean blink(PlayerRef p, Loc stand, int level) {
    Loc from = p.location();
    Loc spot = RiftBlink.admitPredicted(this, p, from, stand);
    if (spot == null) {
      return false;
    }
    Vec3 carried = p.velocity();
    Vec3 crossed = spot.position().subtract(from.position());
    RiftTeleports.blinking(p, spot);
    if (!MotionPush.blink(p, crossed)) {
      p.teleport(spot, TeleportCause.ENDER_PEARL).thenRun(() -> MotionPush.velocity(p, carried));
    }
    p.setFallDistance(0F);
    spent(p, level);
    refill(p, level);
    cue(p, from, crossed);
    return true;
  }

  private Outcome pull(PlayerRef p, LivingRef creature, int level) {
    Loc feet = p.location();
    Loc was = creature.location();
    if (!SafeTeleport.admits(this, p, creature, feet)) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(creature, () -> {
      if (SafeTeleport.moveEntity(this, p, creature, feet)) {
        spent(p, level);
        cue(p, was, feet.position().subtract(was.position()));
      }
    });
    return Outcome.QUIET;
  }

  /** Takes the pearl, starts the cooldown and opens the dash window. */
  private void spent(PlayerRef p, int level) {
    p.inventory().removeItem(PEARL, 1);
    readyAt.put(p.uuid(), AgilityMoves.now() + ticks(cooldownMillis(level)));
    HudStatus.cooldown(p, this, cooldownMillis(level));
  }

  /** Fills the mid-air charges once per airtime and starts the longer dash window. */
  private void refill(PlayerRef p, int level) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky != null && !p.isOnGround() && AgilityMoves.Airtime.take(p, getId(), 1)) {
      sky.refreshCharge(p);
    }
    long window = ticks(getConfig().dashBonusMillis);
    dashBonusUntil.put(p.uuid(), AgilityMoves.now() + window);
    regrantDash(p);
    AdaptApi.scheduler().runEntity(p, () -> regrantDash(p), window + 1L);
  }

  private static long ticks(long millis) {
    return Math.max(1L, (millis + TICK_MILLIS - 1L) / TICK_MILLIS);
  }

  private static void regrantDash(PlayerRef p) {
    AgilityAirDash dash = PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class);
    if (dash != null && p.isOnline()) {
      dash.regrant(p);
    }
  }

  private void cue(PlayerRef p, Loc origin, Vec3 crossed) {
    FxCue line = new FxCue(CUE, AgilityMoves.args(this).number("dx", crossed.x()).number("dy", crossed.y())
        .number("dz", crossed.z()).build());
    cue(origin, line, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .burst(Particles.PORTAL, 12, 0.4D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
  }

  @ConfigDescription("A sneaking grapple blinks you to the hook point or pulls the hooked mob to you, for an ender pearl.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hook reach added to the Grappling Line while sneaking at levels 1, 2 and 3, in blocks.", impact = "Higher values hook points further away.")
    double[] reachBonusByLevel = {32D, 48D, 64D};
    @ConfigDoc(value = "Extra air dash force for the dash that follows a blink, as a share.", impact = "Higher values throw the next dash further.")
    double dashBonus = 0.5D;
    @ConfigDoc(value = "How long the stronger air dash lasts after a blink, in milliseconds.", impact = "Higher values give more time to dash.")
    long dashBonusMillis = 2_000L;
    @ConfigDoc(value = "Widest mob in blocks that is pulled to you instead of blinking you to it.", impact = "Higher values pull wider mobs.")
    double maxPulledWidth = 1.0D;
    @ConfigDoc(value = "Tallest mob in blocks that is pulled to you instead of blinking you to it.", impact = "Higher values pull taller mobs.")
    double maxPulledHeight = 2.1D;
    @ConfigDoc(value = "Blocks from the hook point within which a mob counts as the one hooked.", impact = "Higher values forgive a sloppier aim.")
    double anchorRadius = 0.6D;
    @ConfigDoc(value = "Blocks from a large mob you arrive at, beside it.", impact = "Higher values arrive further from it.")
    double meleeReach = 1.6D;
    @ConfigDoc(value = "Blocks the arrival is drawn back from the hook point along the line of sight.", impact = "Higher values arrive further from the wall.")
    double standOff = 0.7D;
    @ConfigDoc(value = "Blocks below the drawn back point the feet are tried at, in order, to find room to stand.", impact = "More entries find room in tighter spots.")
    double[] standDrops = {1D, 0.5D, 0D, 1.5D, -0.5D};

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
