package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Crafting leading Blocking, third ability: a sneaking left click at the air hurls the off-hand shield you crafted as
 * a spinning disc that rebounds between creatures and comes back to the arm. The shield never leaves the hand: the
 * disc is a display, and the shield is on its use cooldown while the disc flies.
 */
public final class RimThrow extends PairAbility<RimThrow.Config> {
  private static final int STEP_TICKS = 2;

  public RimThrow(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("heavy_core"), Id.minecraft("obsidian")));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().targetsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level)), 2);
    statLore(v, Format.f(getConfig().maxBonus), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** Shields carry no crafter mark from Masterwork's stamp, which covers tools, weapons and armor only. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && BlockingShields.isShield(result) && Forging.crafter(result) == null
        && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      Forging.stamp(marked, e.player());
      e.setResult(marked);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef shield = player.inventory().offHand();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || !BlockingShields.isShield(shield)
        || !Forging.craftedBy(shield, player) || player.hasCooldown(shield.type()) || !readyToFire(player)) {
      return;
    }
    LivingRef first = aimed(player);
    if (first != null) {
      fire(player, first, first.location(), false, new Aim(first));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Aim aim = context(Aim.class);
    PlayerRef player = use.player();
    ItemRef shield = player.inventory().offHand();
    if (aim == null || !BlockingShields.isShield(shield) || !Forging.craftedBy(shield, player)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    double damage = byLevel(c.damageByLevel, level) + bonus(shield);
    int hop = Math.max(1, c.flightTicks / (byLevel(c.targetsByLevel, level) + 1));
    player.stopUsingItem();
    player.setCooldown(shield.type(), c.flightTicks);
    BlockingShields.wear(this, player, c.durabilityCost);
    Loc hand = FxAnchors.shield(player, Hand.OFF_HAND);
    Flight flight = new Flight(player, disc(player, shield, hand), hand, damage, byLevel(c.targetsByLevel, level), hop,
        AdaptApi.clock().tick(), ConcurrentHashMap.newKeySet());
    flight.leg(hand.position(), center(aim.first()), hop);
    spin(flight);
    sendCue(hand, player, "throw", flight.rimTo(aim.first()), 0, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.05D)
        .sound(Sounds.ITEM_TRIDENT_THROW, 0.8F, (float) c.whirPitch));
    strikeLater(flight, aim.first(), hop);
    AdaptApi.scheduler().runEntity(player, () -> caught(flight), c.flightTicks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** The Masterwork bonus damage the shield's points give, capped. */
  double bonus(ItemRef shield) {
    return Math.min(getConfig().maxBonus, Forging.points(shield) / Math.max(1, getConfig().pointsPerDamage));
  }

  private void strikeLater(Flight flight, LivingRef target, int delay) {
    AdaptApi.scheduler().runEntity(target, () -> strike(flight, target), delay, () -> comeBack(flight, null));
  }

  /** The disc reaches {@code target}: it hits or is blocked, then rebounds to the next creature or turns home. */
  private void strike(Flight flight, LivingRef target) {
    PlayerRef player = flight.player();
    if (!player.isOnline() || player.isDead() || flight.done()) {
      return;
    }
    Vec3 at = center(target);
    if (target.isValid() && !target.isDead() && strikable(player, target) && flight.struck().add(target.uuid())) {
      boolean blocked = target instanceof PlayerRef shielded && shielded.isBlocking() && faces(shielded, flight.from());
      if (!blocked) {
        AbilityDamage.deal(target, flight.damage(), player);
        if (!(target instanceof PlayerRef)) {
          BlockingPerfectGuard.stagger(target, Loc.of(target.world(), flight.from()), getConfig().staggerTicks,
              getConfig().staggerAmplifier, getConfig().staggerKnockback);
        }
        if (target.isHandRaised()) {
          target.stopUsingItem();
        }
      }
      sendCue(target.location().add(0D, target.height() * 0.5D, 0D), player, blocked ? "blocked" : "hit",
          at.subtract(flight.from()), flight.struck().size(), (FxEmitter fx) -> fx
              .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.2D, 0.15D)
              .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, blocked ? 0.8F : 1.3F));
    }
    LivingRef next = flight.struck().size() < flight.most() ? next(player, target, flight.struck()) : null;
    long elapsed = AdaptApi.clock().tick() - flight.thrownAt();
    if (next == null || elapsed + flight.hop() >= getConfig().flightTicks) {
      comeBack(flight, at);
      return;
    }
    flight.leg(at, center(next), flight.hop());
    strikeLater(flight, next, flight.hop());
  }

  /** The disc turns for the thrower's arm, arriving as the flight ends. */
  private void comeBack(Flight flight, @Nullable Vec3 from) {
    if (flight.done() || flight.homing()) {
      return;
    }
    flight.home();
    long left = Math.max(1L, getConfig().flightTicks - (AdaptApi.clock().tick() - flight.thrownAt()));
    Vec3 start = from == null ? flight.position() : from;
    flight.leg(start, FxAnchors.shield(flight.player(), Hand.OFF_HAND).position(), (int) left);
  }

  private void caught(Flight flight) {
    flight.end();
    PlayerRef player = flight.player();
    if (!player.isOnline()) {
      return;
    }
    Loc hand = FxAnchors.shield(player, Hand.OFF_HAND);
    sendCue(hand, player, "caught", hand.position().subtract(flight.position()), flight.struck().size(),
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.6F));
  }

  /** Steps the disc along its leg, a turn each step. */
  private void spin(Flight flight) {
    Disc disc = flight.disc();
    if (disc == null || flight.done()) {
      return;
    }
    DisplayRig rig = disc.rig();
    long age = AdaptApi.clock().tick() - flight.thrownAt();
    Vec3 offset = flight.position().subtract(rig.anchor().position());
    float turn = (float) Math.toRadians(getConfig().spinDegreesPerTick * age);
    Quat flat = Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D));
    Quat pose = DisplayRig.multiply(Quat.axisAngle(0F, 1F, 0F, turn), flat);
    double scale = getConfig().discScale;
    rig.pose(disc.part(), new Transform(offset, pose, new Vec3(scale, scale, scale), Quat.IDENTITY), STEP_TICKS);
    rig.later(STEP_TICKS, () -> spin(flight));
  }

  private @Nullable Disc disc(PlayerRef player, ItemRef shield, Loc hand) {
    DisplayRig rig = DisplayRig.open(this, hand, getConfig().viewRange, getConfig().flightTicks + STEP_TICKS,
        FxKind.AESTHETIC, player, (PlayerRef viewer) -> true);
    if (rig == null) {
      return null;
    }
    double scale = getConfig().discScale;
    ItemDisplayRef part = rig.item(shield.copyWithAmount(1), new Transform(Vec3.ZERO, Quat.IDENTITY,
        new Vec3(scale, scale, scale), Quat.IDENTITY), Billboard.FIXED, null);
    if (part == null) {
      rig.close();
      return null;
    }
    rig.reveal();
    return new Disc(rig, part);
  }

  /** The first creature in the line of fire: the nearest within the aim cone, reach and sight, or null. */
  private @Nullable LivingRef aimed(PlayerRef player) {
    Config c = getConfig();
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double cos = Math.cos(Math.toRadians(c.aimDegrees));
    LivingRef best = null;
    double bestDistance = c.throwRange;
    for (EntityRef entity : player.world().entitiesIn(Box.around(eye.position(), c.throwRange, c.throwRange, c.throwRange),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(player.uuid()))) {
      LivingRef living = (LivingRef) entity;
      Vec3 toward = center(living).subtract(eye.position());
      double distance = toward.length();
      if (distance < 1.0E-3D || distance > bestDistance || look.dot(toward.multiply(1D / distance)) < cos) {
        continue;
      }
      if (living.isValid() && !living.isDead() && strikable(player, living) && player.hasLineOfSight(living)) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** The nearest creature within the chain range of {@code from} the disc has not hit yet. */
  private @Nullable LivingRef next(PlayerRef player, LivingRef from, Set<UUID> struck) {
    double range = getConfig().chainRange;
    Vec3 origin = center(from);
    LivingRef best = null;
    double bestDistance = range;
    for (EntityRef entity : from.world().entitiesIn(Box.around(origin, range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !struck.contains(candidate.uuid())
            && !candidate.uuid().equals(player.uuid()))) {
      LivingRef living = (LivingRef) entity;
      double distance = center(living).distance(origin);
      if (distance <= bestDistance && living.isValid() && !living.isDead() && strikable(player, living)
          && from.hasLineOfSight(living)) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  private boolean strikable(PlayerRef player, LivingRef target) {
    return TargetRules.harmable(this, player, target) && !isProtectedFriendly(player, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  /** Whether a blocking player faces the point the disc comes from, as a raised shield must. */
  private static boolean faces(PlayerRef player, Vec3 from) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 toward = from.subtract(player.location().position()).withY(0D);
    return look.lengthSquared() > 1.0E-6D && toward.lengthSquared() > 1.0E-6D && look.dot(toward) > 0D;
  }

  private static Vec3 center(LivingRef living) {
    return living.location().position().add(0D, living.height() * 0.5D, 0D);
  }

  private void sendCue(Loc at, PlayerRef player, String kind, Vec3 direction, int index, Consumer<FxEmitter> fallback) {
    FxArgs args = FxArgs.builder().text("kind", kind).vector("direction", direction).integer("index", index).build();
    cue(at, new FxCue(CraftingPairCues.RIM_THROW, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, fallback);
  }

  /** The disc's display and its one item part. */
  private record Disc(DisplayRig rig, ItemDisplayRef part) {
  }

  /** The first creature the disc flies at. */
  private record Aim(LivingRef first) {
  }

  /** One disc in the air: who threw it, its display, its current leg, and what it has hit. */
  private static final class Flight {
    private final PlayerRef player;
    private final @Nullable Disc disc;
    private final double damage;
    private final int most;
    private final int hop;
    private final long thrownAt;
    private final Set<UUID> struck;
    private volatile Vec3 legFrom;
    private volatile Vec3 legTo;
    private volatile long legStart;
    private volatile int legTicks = 1;
    private volatile boolean homing;
    private volatile boolean done;

    Flight(PlayerRef player, @Nullable Disc disc, Loc hand, double damage, int most, int hop, long thrownAt,
           Set<UUID> struck) {
      this.player = player;
      this.disc = disc;
      this.damage = damage;
      this.most = most;
      this.hop = hop;
      this.thrownAt = thrownAt;
      this.struck = struck;
      this.legFrom = hand.position();
      this.legTo = hand.position();
      this.legStart = thrownAt;
    }

    void leg(Vec3 from, Vec3 to, int ticks) {
      legFrom = from;
      legTo = to;
      legStart = AdaptApi.clock().tick();
      legTicks = Math.max(1, ticks);
    }

    /** Where the disc is now along its leg. */
    Vec3 position() {
      double t = Math.max(0D, Math.min(1D, (AdaptApi.clock().tick() - legStart) / (double) legTicks));
      return legFrom.add(legTo.subtract(legFrom).multiply(t));
    }

    /** The point the disc last left, which a blocking player must face. */
    Vec3 from() {
      return legFrom;
    }

    Vec3 rimTo(LivingRef target) {
      return center(target).subtract(legFrom);
    }

    PlayerRef player() {
      return player;
    }

    @Nullable Disc disc() {
      return disc;
    }

    double damage() {
      return damage;
    }

    int most() {
      return most;
    }

    int hop() {
      return hop;
    }

    long thrownAt() {
      return thrownAt;
    }

    Set<UUID> struck() {
      return struck;
    }

    boolean homing() {
      return homing;
    }

    void home() {
      homing = true;
    }

    boolean done() {
      return done;
    }

    void end() {
      done = true;
      if (disc != null) {
        disc.rig().close();
      }
    }
  }

  @ConfigDescription("A sneaking left click at the air throws the off-hand shield you crafted as a disc that rebounds between creatures and returns.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creatures the disc can hit at levels 1, 2 and 3.", impact = "Higher values chain to more creatures.")
    int[] targetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage each hit deals at levels 1, 2 and 3, before the Masterwork bonus.", impact = "Higher values hit harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Masterwork points per point of bonus damage.", impact = "Lower values give more damage per point.")
    int pointsPerDamage = 40;
    @ConfigDoc(value = "Most bonus damage the Masterwork points give.", impact = "Higher values let a better shield hit harder.")
    double maxBonus = 4D;
    @ConfigDoc(value = "Blocks from the last creature hit within which the disc finds the next.", impact = "Higher values chain across wider gaps.")
    double chainRange = 6D;
    @ConfigDoc(value = "Blocks the first creature may stand from you.", impact = "Higher values reach further.")
    double throwRange = 16D;
    @ConfigDoc(value = "Degrees off your aim the first creature may stand.", impact = "Higher values forgive a looser aim.")
    double aimDegrees = 20D;
    @ConfigDoc(value = "Ticks from the throw until the shield is back on your arm; you cannot block meanwhile.", impact = "Higher values leave you open longer.")
    int flightTicks = 24;
    @ConfigDoc(value = "Shield durability each throw costs.", impact = "Higher values wear the shield faster.")
    int durabilityCost = 6;
    @ConfigDoc(value = "Ticks a struck creature is staggered.", impact = "Higher values hold creatures longer.")
    int staggerTicks = 10;
    @ConfigDoc(value = "Slowness amplifier of the stagger.", impact = "Higher values slow struck creatures more.")
    int staggerAmplifier = 2;
    @ConfigDoc(value = "Knockback of the stagger.", impact = "Higher values push struck creatures further.")
    double staggerKnockback = 0.3D;
    @ConfigDoc(value = "Degrees the disc turns each tick.", impact = "Higher values spin the disc faster.")
    double spinDegreesPerTick = 60D;
    @ConfigDoc(value = "Scale of the flying disc.", impact = "Higher values draw a larger disc.")
    double discScale = 0.8D;
    @ConfigDoc(value = "Blocks within which players see the disc.", impact = "Higher values show the disc further away.")
    double viewRange = 48D;
    @ConfigDoc(value = "Pitch of the throw's whir.", impact = "Higher values sound lighter.")
    double whirPitch = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 7_000L, 6_000L};
    }
  }
}
