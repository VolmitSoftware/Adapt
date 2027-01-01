package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Blocking, third ability: raise a shield just after an ally is struck and you blink in front of them,
 * facing the attacker. For a few seconds the hits aimed at that ally from in front of you land on your shield instead.
 */
public final class SteppingBetween extends PairAbility<SteppingBetween.Config> {
  private static final Id CUE = Id.adapt("rift/stepping_between");
  private static final int SPOT_CANDIDATES = 6;

  private final Map<UUID, Strike> strikes = playerState();
  private final Map<UUID, Cover> covers = playerState();

  public SteppingBetween(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(PhaseStep.ID);
  }

  @Override
  public void unregister() {
    strikes.clear();
    covers.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().coverTicksByLevel, level) * 50L, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Whom this guard would step in for: a teammate or permitted player, or their own pet or golem. */
  private boolean allyOf(PlayerRef guard, LivingRef victim) {
    if (victim.uuid().equals(guard.uuid()) || victim.has(EntityTrait.VILLAGER)) {
      return false;
    }
    if (victim instanceof PlayerRef other) {
      return guard.isOnTeamWith(other) || !canPVP(guard, other.location());
    }
    return ShieldAbility.Guard.allyOf(guard, victim);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof LivingRef ally)) {
      return;
    }
    if (!covers.isEmpty() && cover(ally, e)) {
      return;
    }
    List<PlayerProfile> candidates = learnedCandidates(AdaptApi.clock().millis());
    if (candidates.isEmpty() || ally.has(EntityTrait.VILLAGER)) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (attacker == null || attacker.uuid().equals(ally.uuid())) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Loc at = ally.location();
    for (PlayerProfile candidate : candidates) {
      PlayerRef guard = candidate.player();
      if (guard == null || !guard.isOnline() || !AdaptApi.scheduler().owns(guard)
          || attacker.uuid().equals(guard.uuid()) || ally.uuid().equals(guard.uuid())) {
        continue;
      }
      int level = getActiveLevel(guard);
      if (level > 0 && inRange(guard, at, level) && allyOf(guard, ally) && !allyOf(guard, attacker)) {
        strikes.put(guard.uuid(), new Strike(ally, attacker, now));
      }
    }
  }

  private boolean inRange(PlayerRef guard, Loc at, int level) {
    double range = byLevel(getConfig().rangeByLevel, level);
    Loc from = guard.location();
    return from.sameWorld(at) && from.distanceSquared(at) <= range * range;
  }

  /** A covered ally's frontal hit lands on the guard's shield; true when it did. */
  private boolean cover(LivingRef ally, EntityDamageByEntityEvent e) {
    long now = AdaptApi.clock().tick();
    for (Cover cover : covers.values()) {
      PlayerRef guard = cover.guard;
      if (!cover.ally.uuid().equals(ally.uuid()) || now > cover.until || !guard.isOnline()
          || !AdaptApi.scheduler().owns(guard) || !guard.isBlocking() || getActiveLevel(guard) <= 0
          || ShieldAbility.Guard.covered(e) != null || !inFront(guard, e.damager())) {
        continue;
      }
      LivingWall wall = owned(LivingWall.ID, LivingWall.class);
      double reduction = wall == null ? 0D : wall.reduction(guard, guard.location());
      if (!ShieldAbility.Guard.takeOnShield(this, guard, e.damage() * (1D - reduction))) {
        continue;
      }
      LivingRef attacker = BlockingParry.attacker(e.damager());
      TemperedAegis aegis = owned(TemperedAegis.ID, TemperedAegis.class);
      if (aegis != null) {
        aegis.blocked(guard, e);
      }
      if (attacker != null && !Mutations.farmed(guard, attacker)) {
        ShieldAbility.creditBlock(guard, attacker, e);
      }
      e.setCancelled(true);
      cue(guard.location().add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().flag("thud", true).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, guard, (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.3D)
              .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.1F));
      return true;
    }
    return false;
  }

  private boolean inFront(PlayerRef guard, EntityRef source) {
    Vec3 toSource = source.location().position().subtract(guard.location().position()).withY(0D);
    Vec3 facing = guard.eyeLocation().direction().withY(0D);
    if (toSource.lengthSquared() < 1.0E-6D || facing.lengthSquared() < 1.0E-6D) {
      return true;
    }
    double half = Math.toRadians(getConfig().frontArcDegrees * 0.5D);
    return toSource.normalize().dot(facing.normalize()) >= Math.cos(half);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !BlockingShields.isShield(e.item())) {
      return;
    }
    PlayerRef guard = e.player();
    Strike strike = strikes.get(guard.uuid());
    int level = getActiveLevel(guard);
    if (strike == null || level <= 0) {
      return;
    }
    if (AdaptApi.clock().tick() - strike.at > getConfig().raiseWindowTicks) {
      strikes.remove(guard.uuid(), strike);
      return;
    }
    LivingRef ally = strike.ally;
    if (!ally.isValid() || ally.isDead() || !inRange(guard, ally.location(), level)) {
      return;
    }
    if (fire(guard, ally, ally.location(), false, strike)) {
      strikes.remove(guard.uuid(), strike);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    strikes.remove(e.player().uuid());
    covers.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    PhaseStep phase = owned(PhaseStep.ID, PhaseStep.class);
    PlayerRef guard = use.player();
    if (strike == null || phase == null || !strike.attacker.isValid() || strike.attacker.isDead()) {
      return Outcome.MISSED;
    }
    LivingRef ally = strike.ally;
    Vec3 toAttacker = strike.attacker.location().position().subtract(ally.location().position()).withY(0D);
    Vec3 dir = toAttacker.lengthSquared() < 1.0E-6D ? guard.eyeLocation().direction().withY(0D) : toAttacker;
    dir = dir.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : dir.normalize();
    Loc aim = Loc.of(ally.location().world(), ally.location().position().add(dir.multiply(getConfig().standOffset)));
    Loc arrived = blink(phase, guard, aim);
    if (arrived == null) {
      return Outcome.MISSED;
    }
    long coverTicks = byLevel(getConfig().coverTicksByLevel, use.level());
    Cover cover = new Cover(guard, ally, AdaptApi.clock().tick() + coverTicks);
    covers.put(guard.uuid(), cover);
    face(guard, strike.attacker.location().position().subtract(arrived.position()));
    HudStatus.cooldown(guard, this, cooldownMillis(use.level()));
    Vec3 look = dir;
    cue(arrived.add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().flag("open", true).vector("facing", look).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, guard, (FxEmitter fx) -> {
          fx.burst(Particles.PORTAL, 10, 0.4D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.3F)
              .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.0F);
          RiftCues.tearRig(this, arrived.add(0D, 1D, 0D), look, guard, 2D, 0.8D, 10);
        });
    tether(cover);
    return Outcome.lasting(guard, (int) Math.max(1L, coverTicks));
  }

  /** The first candidate spot beside the ally that Phase Step admits and can pay for. */
  private Loc blink(PhaseStep phase, PlayerRef guard, Loc aim) {
    if (guard.location().sameWorld(aim) && guard.location().distanceSquared(aim) < 1D) {
      return guard.location();
    }
    for (Loc spot : RiftArrivals.safeSpots(aim, SPOT_CANDIDATES)) {
      if (phase.blinkTo(guard, spot, true)) {
        return spot;
      }
    }
    return null;
  }

  private static void face(PlayerRef guard, Vec3 toward) {
    Vec3 flat = toward.withY(0D);
    if (flat.lengthSquared() < 1.0E-6D) {
      return;
    }
    float yaw = (float) Math.toDegrees(Math.atan2(-flat.x(), flat.z()));
    AdaptApi.scheduler().runEntity(guard, () -> guard.teleport(guard.location().withRotation(yaw, 0F), TeleportCause.PLUGIN),
        1L);
  }

  /** A faint portal line from the shield to the ally's feet, redrawn while the cover lasts. */
  private void tether(Cover cover) {
    AdaptApi.scheduler().runEntity(cover.guard, () -> {
      if (covers.get(cover.guard.uuid()) != cover) {
        return;
      }
      if (AdaptApi.clock().tick() > cover.until || !cover.guard.isOnline() || !cover.ally.isValid()) {
        covers.remove(cover.guard.uuid(), cover);
        return;
      }
      Loc from = cover.guard.location().add(0D, 1D, 0D);
      Vec3 path = cover.ally.location().position().subtract(from.position());
      cue(from, new FxCue(CUE, FxArgs.builder().number("dx", path.x()).number("dy", path.y()).number("dz", path.z())
              .build()), FxPriority.TRAIL, FxKind.AESTHETIC, cover.guard,
          (FxEmitter fx) -> fx.line(Particles.PORTAL, path.x(), path.y(), path.z(), 8));
      tether(cover);
    }, getConfig().tetherTicks);
  }

  private record Strike(LivingRef ally, LivingRef attacker, long at) {
  }

  private record Cover(PlayerRef guard, LivingRef ally, long until) {
  }

  @ConfigDescription("Raise your shield just after an ally is struck to blink in front of them and take their frontal hits.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 7_000L};
    }

    @ConfigDoc(value = "How far from you an ally may be struck for you to step in, at levels 1, 2 and 3, in blocks.", impact = "Higher values cover allies further across the field.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Ticks after an ally is struck in which raising a shield steps you in.", impact = "Higher values forgive a late raise.")
    long raiseWindowTicks = 20L;
    @ConfigDoc(value = "How long you cover the ally at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the cover up longer.")
    long[] coverTicksByLevel = {60L, 80L, 100L};
    @ConfigDoc(value = "Width of the arc in front of you, in degrees, from which covered hits land on your shield.", impact = "Higher values cover more attack angles.")
    double frontArcDegrees = 120D;
    @ConfigDoc(value = "How far from the ally toward the attacker you arrive, in blocks.", impact = "Higher values stand you further out in front.")
    double standOffset = 1D;
    @ConfigDoc(value = "Ticks between redraws of the line from your shield to the ally.", impact = "Lower values keep the line fuller and send more cues.")
    long tetherTicks = 10L;
  }
}
