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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.adaptation.golemancy.GolemOverseer;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.discovery.PairGolems;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Agility leading Golemancy, first ability: an air dash aimed at a creature marks it, and every combat golem you own in
 * range leaps onto it with a slam while they hit the mark harder until it ends.
 */
public final class RallyCharge extends PairAbility<RallyCharge.Config> {
  private static final Id CUE_CHARGE = Id.adapt("agility/rally_charge");
  private static final Id CUE_SLAM = Id.adapt("agility/rally_slam");
  private static final Id OWNER = Id.adapt("agility/rally_charge");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int STUN_AMPLIFIER = 6;
  private final Map<UUID, Mark> marks = playerState();

  public RallyCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("goat_horn"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    AgilityDash.onDash(OWNER, this::dashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().damageBonus, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    int level = getActiveLevel(player);
    if (!isRuntimeRegistered() || level <= 0) {
      return;
    }
    LivingRef target = aimed(player, start.direction(), byLevel(getConfig().rangeByLevel, level));
    if (target != null) {
      fire(player, target, target.location(), false);
    }
  }

  /** The creature nearest the dash line within the aim cone and range that the owner may harm. */
  private @Nullable LivingRef aimed(PlayerRef player, Vec3 direction, double range) {
    if (direction.lengthSquared() <= 1.0E-6D) {
      return null;
    }
    Vec3 look = direction.normalize();
    Vec3 eye = player.eyeLocation().position();
    double floor = Math.cos(Math.toRadians(getConfig().aimDegrees));
    LivingRef best = null;
    double bestCos = floor;
    for (EntityRef near : player.nearbyEntities(range, range, range)) {
      if (!(near instanceof LivingRef creature) || creature.uuid().equals(player.uuid()) || creature.isDead()
          || !creature.isValid()) {
        continue;
      }
      Vec3 toward = creature.location().position().add(0D, creature.height() * 0.5D, 0D).subtract(eye);
      double distance = toward.length();
      if (distance < 1.0E-3D || distance > range) {
        continue;
      }
      double cos = look.dot(toward) / distance;
      if (cos >= bestCos && markable(player, creature)) {
        bestCos = cos;
        best = creature;
      }
    }
    return best;
  }

  private boolean markable(PlayerRef player, LivingRef creature) {
    return (creature instanceof PlayerRef || !TargetRules.claimed(creature))
        && TargetRules.harmable(this, player, creature) && getActiveDamageLevel(player, creature) > 0;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<GolemHandle> golems = CombatGolems.within(player, player.location(), byLevel(getConfig().rangeByLevel, level));
    Vec3 approach = flat(player.location().position().subtract(target.location().position()));
    int launched = 0;
    for (int slot = 0; slot < golems.size(); slot++) {
      GolemHandle golem = golems.get(slot);
      Loc spot = landing(player, golem.entity(), target, approach, slot, golems.size());
      if (spot != null && launch(player, golem, target, spot, launched)) {
        launched++;
      }
    }
    if (launched == 0) {
      return Outcome.MISSED;
    }
    marks.put(player.uuid(), new Mark(target, AgilityMoves.now() + getConfig().markTicks));
    sic(player, target, golems);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "agility.rally_charge.charges", launched);
    return Outcome.QUIET;
  }

  /** The nearest spot around the mark, spread by golem, that the golem may stand on and reach along a clear arc. */
  private @Nullable Loc landing(PlayerRef player, MobRef body, LivingRef target, Vec3 approach, int slot, int count) {
    double base = Math.atan2(approach.z(), approach.x()) + slot * (2D * Math.PI / count);
    double land = getConfig().landBlocks;
    for (double radius : new double[]{land, land + 1D, Math.max(1D, land - 1D)}) {
      Loc spot = target.location().add(Math.cos(base) * radius, 0D, Math.sin(base) * radius);
      if (SafeTeleport.admits(this, player, body, spot) && clearArc(body, spot)) {
        return spot;
      }
    }
    return null;
  }

  private boolean clearArc(MobRef body, Loc spot) {
    Loc from = body.location().add(0D, body.height(), 0D);
    Vec3 mid = from.position().add(spot.position()).multiply(0.5D);
    Loc apex = from.withPosition(mid.add(0D, getConfig().apexBlocks, 0D));
    return RiftBlinkPath.hasClearSight(from, apex) && RiftBlinkPath.hasClearSight(apex, spot.add(0D, body.height(), 0D));
  }

  private boolean launch(PlayerRef player, GolemHandle golem, LivingRef target, Loc spot, int order) {
    MobRef body = golem.entity();
    Vec3 toward = target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(body.location().position());
    Supplier<Boolean> leap = () -> GolemLeap.leap(golem, spot, getConfig().apexBlocks,
        (GolemHandle landed) -> slam(player, landed, target));
    if (AdaptApi.scheduler().owns(body)) {
      if (!leap.get()) {
        return false;
      }
    } else {
      AdaptApi.scheduler().runEntity(body, () -> leap.get());
    }
    boolean voiced = order < Signature.ACCENT_CAP;
    cue(body, new FxCue(CUE_CHARGE, FxArgs.builder().number("dx", toward.x()).number("dy", toward.y())
        .number("dz", toward.z()).number("height", body.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (voiced) {
            fx.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.7F, 0.8F);
          }
        });
    return true;
  }

  /** The golem landed: creatures near it are thrown up, mobs are stunned for a moment, players only thrown. */
  private void slam(PlayerRef player, GolemHandle golem, LivingRef mark) {
    MobRef body = golem.entity();
    if (body == null || !body.isValid() || getActiveLevel(player) <= 0) {
      return;
    }
    Config config = getConfig();
    Loc at = body.location();
    int thrown = 0;
    for (EntityRef near : body.nearbyEntities(config.slamRadius, config.slamRadius, config.slamRadius)) {
      if (near instanceof LivingRef creature && !creature.uuid().equals(player.uuid()) && !creature.isDead()
          && (creature instanceof PlayerRef || !TargetRules.claimed(creature) || creature.uuid().equals(mark.uuid()))
          && TargetRules.harmable(this, player, creature) && getActiveDamageLevel(player, creature) > 0) {
        creature.setVelocity(creature.velocity().withY(config.slamLift));
        if (!(creature instanceof PlayerRef)) {
          creature.addEffect(EffectInstance.of(SLOWNESS, config.stunTicks, STUN_AMPLIFIER));
        }
        thrown++;
      }
    }
    cue(at, new FxCue(CUE_SLAM, FxArgs.builder().number("radius", config.slamRadius).flag("hit", thrown > 0).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.5F, 1.5F));
    addStat(player, "agility.rally_charge.slams", thrown);
  }

  /** Hands the mark to Grand Overseer's Sic; where it refuses, every golem is commanded at the mark directly. */
  private void sic(PlayerRef player, LivingRef target, List<GolemHandle> golems) {
    GolemOverseer overseer = PairAbility.owned(GolemOverseer.ID, GolemOverseer.class);
    if (overseer != null && overseer.sic(player, target)) {
      return;
    }
    long until = System.currentTimeMillis() + getConfig().holdMillis;
    for (GolemHandle golem : golems) {
      GolemancyRuntime.brain(golem.entity()).ifPresent((GolemBrain brain) -> brain.command(target, until));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || marks.isEmpty() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    GolemHandle golem = PairGolems.of(e.damager());
    Mark mark = golem == null ? null : marks.get(golem.owner());
    if (mark == null || !mark.target().uuid().equals(victim.uuid())) {
      return;
    }
    if (AgilityMoves.now() >= mark.until()) {
      marks.remove(golem.owner(), mark);
      return;
    }
    e.setDamage(e.damage() * (1D + getConfig().damageBonus));
  }

  private static Vec3 flat(Vec3 vector) {
    Vec3 flat = vector.withY(0D);
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(1D, 0D, 0D) : flat.normalize();
  }

  private record Mark(LivingRef target, long until) {
  }

  @ConfigDescription("An air dash aimed at a creature sends every combat golem you own at it with a slam and marks it to be hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the dash can aim at a creature, and how far golems answer, at levels 1, 2 and 3, in blocks.", impact = "Higher values mark farther creatures and call golems from farther away.")
    double[] rangeByLevel = {24D, 32D, 48D};
    @ConfigDoc(value = "Widest angle between the dash and the creature that still marks it, in degrees.", impact = "Higher values forgive a looser aim.")
    double aimDegrees = 10D;
    @ConfigDoc(value = "How long the mark lasts, in ticks.", impact = "Higher values keep the bonus damage longer.")
    long markTicks = 120L;
    @ConfigDoc(value = "Extra damage your golems deal to the mark, as a share.", impact = "Higher values hit the mark harder.")
    double damageBonus = 0.25D;
    @ConfigDoc(value = "Radius of the landing slam, in blocks.", impact = "Higher values throw more creatures.")
    double slamRadius = 2D;
    @ConfigDoc(value = "Upward speed the slam gives creatures, in blocks per tick.", impact = "Higher values throw creatures higher.")
    double slamLift = 0.6D;
    @ConfigDoc(value = "How long the slam stuns mobs, in ticks.", impact = "Higher values hold mobs longer.")
    int stunTicks = 20;
    @ConfigDoc(value = "Height of a golem's leap above the higher end, in blocks.", impact = "Higher values leap over taller obstacles.")
    double apexBlocks = 3D;
    @ConfigDoc(value = "How far from the mark a golem lands, in blocks.", impact = "Higher values spread the landing wider.")
    double landBlocks = 2D;
    @ConfigDoc(value = "How long golems chase the mark when Grand Overseer refuses the call, in milliseconds.", impact = "Higher values keep them on the mark longer.")
    long holdMillis = 6_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
