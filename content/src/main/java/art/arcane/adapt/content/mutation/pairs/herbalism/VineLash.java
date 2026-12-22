package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Herbalism leading Kinetics, first ability: a sneak-right-click with a mace or spear lashes a vine round the creature
 * you look at and pulls it in front of you. Your next hit on it within the window is paid from Iron Stomach's food: a
 * mace lands as a smash from a height bought with that food, with no fall, and a spear lands at Lancer's speed cap.
 */
public final class VineLash extends PairAbility<VineLash.Config> {
  static final String CUE = "vine_lash";
  private static final Id VINE = Id.minecraft("twisting_vines_plant");
  private static final Id LASH_SOUND = Id.minecraft("block.big_dripleaf.tilt_down");
  private static final Vec3 PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private final Map<UUID, Mark> marks = playerState();
  private final Map<UUID, Strike> strikes = playerState();

  public VineLash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("twisting_vines"));
    requires(IronStomach.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxHeightByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.action().isRightClick() || e.hand() != Hand.MAIN_HAND || !player.isSneaking() || player.isGliding()) {
      return;
    }
    int level = getActiveLevel(player);
    ItemRef hand = player.inventory().mainHand();
    boolean mace = HerbalismMomentum.mace(hand);
    if (level <= 0 || !(mace || HerbalismMomentum.spear(hand))
        || HerbalismParts.level(mace ? Comet.ID : Lancer.ID, player) <= 0
        || HerbalismMomentum.spareFood(player) <= (mace ? getConfig().foodPerBlock * 2D : getConfig().spearFood)) {
      return;
    }
    LivingRef target = aim(player, byLevel(getConfig().rangeByLevel, level));
    if (target != null) {
      fire(player, target, target.location(), false, target);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    PlayerRef player = use.player();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc stop = stopPoint(player);
    boolean blocked = shielded(target, player);
    show(player, target, stop, blocked);
    if (blocked) {
      return Outcome.QUIET;
    }
    if (target instanceof PlayerRef) {
      Vec3 gap = stop.position().subtract(target.location().position());
      target.setVelocity(gap.multiply(getConfig().playerPullShare / getConfig().pullTicks).add(0D, getConfig().pullLift, 0D));
    } else if (!TargetRules.isBoss(target)) {
      pull(target, stop);
    }
    marks.put(player.uuid(), new Mark(target.uuid(), AdaptApi.clock().millis() + getConfig().chargeWindowMillis));
    addStat(player, "herbalism.vine-lash.lashes", 1);
    return Outcome.QUIET;
  }

  /** Paper and the mod loaders: the marked hit is paid before vanilla scores it, so the smash is vanilla's own. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      Strike strike = pay(e.player(), target, true);
      if (strike != null) {
        strikes.put(e.player().uuid(), strike);
      }
    }
  }

  /** Where no pre-attack event is posted, the marked hit is paid here and MaceSmash adds the smash bonus. */
  @Handle(priority = EventPriority.LOW)
  public void before(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Strike paid = strikes.get(player.uuid());
    if (paid != null && paid.target().equals(target.uuid())) {
      return;
    }
    Strike strike = pay(player, target, false);
    if (strike != null) {
      strikes.put(player.uuid(), strike);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Strike strike = strikes.get(player.uuid());
    if (strike == null || !strike.target().equals(target.uuid())) {
      return;
    }
    strikes.remove(player.uuid(), strike);
    if (!e.isCancelled() && !strike.preAttack() && strike.blocks() >= getConfig().cometMinHeight) {
      cometWithoutFall(player, target, strike.blocks());
    }
  }

  /**
   * Takes the player's mark on {@code target} and pays the hit from food: a mace buys whole blocks of smash height
   * up to the level's cap, a spear buys Lancer's cap. Null when nothing is marked or nothing could be paid.
   */
  private @Nullable Strike pay(PlayerRef player, LivingRef target, boolean preAttack) {
    Mark mark = marks.get(player.uuid());
    if (mark == null || !mark.target().equals(target.uuid())) {
      return null;
    }
    if (mark.until() < AdaptApi.clock().millis()) {
      marks.remove(player.uuid(), mark);
      return null;
    }
    int level = getActiveLevel(player);
    ItemRef hand = player.inventory().mainHand();
    if (level <= 0 || player.isGliding() || player.isInWater()) {
      return null;
    }
    if (HerbalismMomentum.mace(hand)) {
      double cap = byLevel(getConfig().maxHeightByLevel, level);
      int blocks = affordable(player, target instanceof PlayerRef ? Math.min(cap, getConfig().playerMaxHeight) : cap);
      if (blocks <= MaceSmash.SMASH_FALL
          || !HerbalismHungryHippo.drain(player, this, blocks * getConfig().foodPerBlock, HerbalismHungerShield.MIN_FOOD)
          || !MaceSmash.forceHeight(player, blocks)) {
        return null;
      }
      marks.remove(player.uuid(), mark);
      addStat(player, "herbalism.vine-lash.smash-blocks", blocks);
      return new Strike(target.uuid(), blocks, preAttack);
    }
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    if (lancer == null || !HerbalismMomentum.spear(hand) || HerbalismParts.level(Lancer.ID, player) <= 0
        || !HerbalismHungryHippo.drain(player, this, getConfig().spearFood, HerbalismHungerShield.MIN_FOOD)) {
      return null;
    }
    marks.remove(player.uuid(), mark);
    lancer.chargeAtCap(player);
    return new Strike(target.uuid(), 0, preAttack);
  }

  /** Whole blocks of smash height the food above Iron Stomach's floor buys, at most {@code cap}. */
  private int affordable(PlayerRef player, double cap) {
    double spare = HerbalismMomentum.spareFood(player);
    int blocks = (int) Math.min(cap, Math.floor(spare / getConfig().foodPerBlock));
    // Iron Stomach's floor is strict: spending all of the spare food is refused.
    return blocks * getConfig().foodPerBlock >= spare ? blocks - 1 : blocks;
  }

  /**
   * Comet's armour strip and shockwave where no vanilla smash was posted: the raised height is set just long enough
   * for Comet to read it, then reset.
   */
  private void cometWithoutFall(PlayerRef player, LivingRef target, int blocks) {
    Comet comet = PairAbility.owned(Comet.ID, Comet.class);
    if (comet == null || HerbalismParts.level(Comet.ID, player) <= 0) {
      return;
    }
    player.setFallDistance(blocks);
    double radius = comet.smashRadius(player);
    player.setFallDistance(0F);
    comet.smash(player, target);
    if (radius > 0D) {
      comet.shockwave(player, player.location(), radius, 0D);
    }
  }

  private @Nullable LivingRef aim(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTrace(eye.position(), eye.direction(), range, false, getConfig().aimWidth,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid()) && entity.isValid());
    if (hit == null || !(hit.entity() instanceof LivingRef target) || target.isDead()
        || !TargetRules.harmable(this, player, target)) {
      return null;
    }
    return target instanceof PlayerRef || TargetRules.isBoss(target) || TargetRules.movable(player, target) ? target : null;
  }

  /** A player whose raised shield faces the lasher. */
  private static boolean shielded(LivingRef target, PlayerRef from) {
    if (!(target instanceof PlayerRef blocker) || !blocker.isBlocking()) {
      return false;
    }
    Vec3 toward = HerbalismMomentum.flat(from.location().position().subtract(blocker.location().position()));
    return HerbalismMomentum.flat(blocker.location().direction()).dot(toward) > 0D;
  }

  private Loc stopPoint(PlayerRef player) {
    Vec3 ahead = HerbalismMomentum.flat(player.location().direction());
    return player.location().add(ahead.multiply(getConfig().pullDistance));
  }

  /** Velocity top-ups each tick that bring {@code target} to {@code stop} by the end of the pull. */
  private void pull(LivingRef target, Loc stop) {
    AtomicInteger left = new AtomicInteger(getConfig().pullTicks);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    Runnable step = () -> {
      int remaining = left.getAndDecrement();
      if (remaining <= 0 || !target.isValid() || target.isDead()) {
        TaskHandle handle = task.get();
        if (handle != null) {
          handle.cancel();
        }
        return;
      }
      Vec3 gap = stop.position().subtract(target.location().position());
      double lift = remaining > 1 ? getConfig().pullLift : 0D;
      target.setVelocity(new Vec3(gap.x() / remaining, Math.max(0D, gap.y() / remaining) + lift, gap.z() / remaining));
    };
    step.run();
    task.set(AdaptApi.scheduler().repeatEntity(target, step, 1L, 1L, null));
  }

  private void show(PlayerRef player, LivingRef target, Loc stop, boolean blocked) {
    Loc feet = player.location();
    Loc contact = FxAnchors.contact(target, feet);
    Vec3 reach = contact.position().subtract(feet.position());
    Vec3 back = stop.position().add(0D, FxAnchors.CONTACT_HEIGHT, 0D).subtract(feet.position());
    int pull = blocked ? 2 : getConfig().pullTicks;
    FxArgs args = FxArgs.builder().vector("reach", reach).vector("stop", back).integer("pull", pull).flag("blocked", blocked)
        .build();
    HerbalismFidelity.cue(this, (EntityRef) player, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.COMPOSTER, 4, reach.x(), reach.y(), reach.z(), 0.25D, 0.02D)
              .sound(LASH_SOUND, 0.8F, 1.1F);
          vineRig(player, reach, back, pull);
        });
  }

  /** For viewers without cues: a vine of twisting vines that shoots from the hand to the creature and reels it in. */
  private void vineRig(PlayerRef player, Vec3 reach, Vec3 back, int pull) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    Loc feet = player.location();
    Vec3 from = hand.position().subtract(feet.position());
    Vec3 out = reach.subtract(from);
    Vec3 in = back.subtract(from);
    if (out.lengthSquared() < 1.0E-4D) {
      return;
    }
    DisplayRig rig = DisplayRig.open(this, hand, out.length() + 8D, getConfig().lashTicks + pull + 6, FxKind.AESTHETIC, player,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Quat along = alongY(out.normalize());
    BlockDisplayRef part = rig.block(VINE, DisplayRig.pinned(Vec3.ZERO, along, vineScale(0.1D), PIVOT), null);
    if (part == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(1, () -> rig.pose(part, DisplayRig.pinned(Vec3.ZERO, along, vineScale(out.length()), PIVOT),
        getConfig().lashTicks));
    rig.later(1 + getConfig().lashTicks, () -> rig.pose(part,
        DisplayRig.pinned(Vec3.ZERO, alongY(in.lengthSquared() < 1.0E-4D ? out.normalize() : in.normalize()),
            vineScale(Math.max(0.2D, in.length())), PIVOT), pull));
    rig.later(2 + getConfig().lashTicks + pull, rig::close);
  }

  private static Vec3 vineScale(double length) {
    return new Vec3(0.3D, length, 0.3D);
  }

  /** The turn taking the block's +y onto {@code direction}. */
  private static Quat alongY(Vec3 direction) {
    Vec3 helper = Math.abs(direction.y()) > 0.95D ? new Vec3(1D, 0D, 0D) : Vec3.UP;
    Vec3 x = helper.cross(direction).normalize();
    Vec3 z = x.cross(direction).normalize();
    return DisplayRig.basis(x, direction, z);
  }

  private record Mark(UUID target, long until) {
  }

  private record Strike(UUID target, int blocks, boolean preAttack) {
  }

  @ConfigDescription("Sneak-right-click a creature with a mace or spear to pull it in; your next hit on it is paid from food as a smash or a full charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the lash reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values lash creatures from farther away.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Highest smash a mace hit is paid up to at levels 1, 2 and 3, in blocks of fall.", impact = "Higher values let a full stomach buy a bigger smash.")
    double[] maxHeightByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Food one block of smash height costs.", impact = "Higher values make each block of smash dearer.")
    int foodPerBlock = 2;
    @ConfigDoc(value = "Food a lashed spear hit costs for Lancer's capped speed bonus.", impact = "Higher values make the spear follow-up dearer.")
    double spearFood = 4D;
    @ConfigDoc(value = "Highest smash a hit on a player counts as, in blocks.", impact = "Lower values soften the smash in fights between players.")
    double playerMaxHeight = 4D;
    @ConfigDoc(value = "Smash height from which Comet's armour strip and shockwave apply where no vanilla smash is posted, in blocks.", impact = "Lower values bring Comet in on smaller smashes.")
    double cometMinHeight = 2.5D;
    @ConfigDoc(value = "Share of the pull a player feels; players are pushed once, never held.", impact = "Higher values drag players closer.")
    double playerPullShare = 0.5D;
    @ConfigDoc(value = "How long a mark waits for your next hit, in milliseconds.", impact = "Higher values give more time to follow up.")
    long chargeWindowMillis = 2_000L;
    @ConfigDoc(value = "Ticks the pull takes to bring a creature in.", impact = "Lower values snap creatures in faster.")
    int pullTicks = 8;
    @ConfigDoc(value = "Blocks in front of you a pulled creature stops.", impact = "Higher values leave more room for the swing.")
    double pullDistance = 1.5D;
    @ConfigDoc(value = "Upward speed added each pull tick so creatures clear small steps, in blocks per tick.", impact = "Higher values drag creatures in higher.")
    double pullLift = 0.08D;
    @ConfigDoc(value = "Width of the aim ray, in blocks.", impact = "Higher values forgive loose aim.")
    double aimWidth = 0.3D;
    @ConfigDoc(value = "Ticks the vine takes to reach the creature.", impact = "Higher values show a slower lash.")
    int lashTicks = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
