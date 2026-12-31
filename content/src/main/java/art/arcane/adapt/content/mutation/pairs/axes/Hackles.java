package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Axes leading Discovery, third ability: a mob or player that locks onto you from out of sight is outlined for you
 * with a growl from its side, and a Worldsplitter throw soon after you turn to it bends onto it and hits harder.
 */
public final class Hackles extends PairAbility<Hackles.Config> {
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/axes_hackles"), 640);
  private static final Rgb WARN = SkillMaterial.AXES_BARK;
  private static final long POLL_MILLIS = 100L;

  /** Live warnings per player, by attacker. */
  private final Map<UUID, Map<UUID, Warning>> warnings = playerState();
  /** Snapped axes in flight and the creature each bends onto. */
  private final Map<UUID, Snap> snaps = new ConcurrentHashMap<>();
  /** The one raised hit each player's snapped throw still owes, by player. */
  private final Map<UUID, Owed> owed = playerState();
  private final List<Subscription> subscriptions;

  public Hackles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    requires(Worldsplitter.ID);
    setInterval(POLL_MILLIS);
    AxeThrow.steer(getId(), new AxeThrow.Steer() {
      @Override
      public @Nullable EntityRef target(PlayerRef thrower, UUID axe) {
        return steering(axe);
      }

      @Override
      public double degreesPerTick(PlayerRef thrower) {
        return getConfig().turnDegreesPerTick;
      }
    });
    subscriptions = List.of(
        Worldsplitter.onThrown(getId(), this::thrown),
        Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
          @Override
          public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
            snaps.values().removeIf((Snap snap) -> snap.owner().equals(owner.uuid()));
          }
        }));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(outlineTicks(level) * 50L, 0), 1);
    statLore(v, Format.pc(bonus(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && e.entity() instanceof LivingRef attacker
        && AdaptApi.scheduler().owns(player) && getActiveLevel(player) > 0
        && AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      consider(player, attacker);
    }
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  /** Players drawing a bow or crossbow on an axe holder, and where each warned player is looking. */
  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = learner.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> poll(player));
      }
    }
  }

  private void poll(PlayerRef player) {
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Map<UUID, Warning> live = warnings.get(player.uuid());
    if (live != null) {
      live.values().removeIf((Warning warning) -> warning.until() < now
          || (AdaptApi.scheduler().owns(warning.attacker()) && !warning.attacker().isValid()));
      for (Warning warning : live.values()) {
        if (warning.lookedAt() < 0L && AdaptApi.scheduler().owns(warning.attacker())
            && angleTo(player, player.eyeLocation().direction(), warning.attacker()) <= getConfig().bendDegrees) {
          warning.look(now);
        }
      }
    }
    // A turn still starts the snap window while the axe is put away. Only new warnings need an axe.
    if (!AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    double range = getConfig().drawRange;
    Vec3 at = player.location().position();
    for (EntityRef nearby : player.world().entitiesIn(Box.around(at, range, range, range),
        (EntityRef entity) -> entity instanceof PlayerRef other && !other.uuid().equals(player.uuid()))) {
      PlayerRef archer = (PlayerRef) nearby;
      if (AdaptApi.scheduler().owns(archer) && archer.isHandRaised() && ItemKinds.isRanged(archer.activeItem())
          && angleTo(archer, archer.eyeLocation().direction(), player) <= getConfig().aimDegrees) {
        consider(player, archer);
      }
    }
  }

  /** Warns {@code player} of {@code attacker} when it locks on from out of sight and is not already outlined. */
  private void consider(PlayerRef player, LivingRef attacker) {
    if (attacker.uuid().equals(player.uuid()) || attacker.isDead()) {
      return;
    }
    Map<UUID, Warning> live = warnings.get(player.uuid());
    Warning current = live == null ? null : live.get(attacker.uuid());
    if ((current != null && current.until() >= AdaptApi.clock().tick())
        || !attacker.world().uid().equals(player.world().uid()) || seen(player, attacker)) {
      return;
    }
    fire(player, attacker, attacker.location(), false, new Warn(attacker));
  }

  /** Whether the attacker stands inside the player's view cone with a clear line to it. */
  boolean seen(PlayerRef player, LivingRef attacker) {
    return angleTo(player, player.eyeLocation().direction(), attacker) <= getConfig().viewHalfDegrees
        && player.hasLineOfSight(attacker);
  }

  @Override
  public Outcome run(BlockUse use) {
    Warn warn = context(Warn.class);
    if (warn == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef attacker = warn.attacker();
    int ticks = outlineTicks(use.level());
    warnings.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(attacker.uuid(), new Warning(attacker, AdaptApi.clock().tick() + ticks));
    if (!AxesKit.mark(this, player, attacker, WARN, true, ticks)) {
      ViewerGlowPort.current().setFor(LAYER, attacker, player, WARN, ticks);
    }
    addStat(player, "axes.hackles.warned", 1);
    growl(player, attacker);
    return Outcome.QUIET;
  }

  private void thrown(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
    Map<UUID, Warning> live = isRuntimeRegistered() && getActiveLevel(player) > 0 ? warnings.get(player.uuid()) : null;
    if (live == null) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Warning best = null;
    double bestAngle = getConfig().bendDegrees;
    for (Warning warning : live.values()) {
      LivingRef attacker = warning.attacker();
      double angle = angleTo(player, direction, attacker);
      if (warning.until() < now || attacker.isDead() || !attacker.isValid() || angle > bestAngle
          || (warning.lookedAt() >= 0L && now - warning.lookedAt() > getConfig().snapWindowMillis / 50L)
          || !TargetRules.harmable(this, player, attacker)) {
        continue;
      }
      best = warning;
      bestAngle = angle;
    }
    if (best == null) {
      return;
    }
    live.remove(best.attacker().uuid());
    int steps = Math.max(1, (int) Math.ceil(getConfig().bendDegrees / Math.max(1.0E-3D, getConfig().turnDegreesPerTick)));
    snaps.put(axe, new Snap(player.uuid(), best.attacker(), steps, new AtomicInteger()));
    owed.put(player.uuid(), new Owed(best.attacker().uuid(), now + getConfig().owedMillis / 50L));
    AxesKit.Launched flying = AxesKit.justThrown(player);
    if (flying != null && flying.id().equals(axe)) {
      trail(player, flying.entity(), steps);
    }
  }

  private @Nullable EntityRef steering(UUID axe) {
    Snap snap = snaps.get(axe);
    if (snap == null) {
      return null;
    }
    if (snap.turned().getAndIncrement() >= snap.steps() || !snap.target().isValid() || snap.target().isDead()) {
      snaps.remove(axe, snap);
      return null;
    }
    return snap.target();
  }

  /** The snapped throw's own hit on its target takes the raise, once. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !AbilityDamage.dealing()) {
      return;
    }
    Owed due = owed.get(player.uuid());
    if (due == null || !due.target().equals(e.entity().uuid())) {
      return;
    }
    Worldsplitter splitter = PairAbility.owned(Worldsplitter.ID, Worldsplitter.class);
    if (due.until() < AdaptApi.clock().tick()) {
      owed.remove(player.uuid(), due);
      return;
    }
    if (splitter == null || !splitter.throwing.isThrowDamage(e) || !owed.remove(player.uuid(), due)) {
      return;
    }
    e.setDamage(e.damage() * (1D + bonus(getActiveLevel(player))));
    addStat(player, "axes.hackles.snapped", 1);
  }

  /** The degrees between {@code look} from the viewer's eyes and the line to the middle of {@code target}. */
  static double angleTo(LivingRef viewer, Vec3 look, EntityRef target) {
    Vec3 to = target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(viewer.eyeLocation().position());
    if (to.lengthSquared() < 1.0E-9D || look.lengthSquared() < 1.0E-9D) {
      return 0D;
    }
    double cos = look.normalize().dot(to.normalize());
    return Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, cos))));
  }

  /** The private warning: a bark coloured pulse on the attacker's side of the player and a low growl from there. */
  private void growl(PlayerRef player, LivingRef attacker) {
    Vec3 toward = attacker.location().position().subtract(player.location().position()).withY(0D);
    Vec3 side = toward.lengthSquared() < 1.0E-6D ? player.eyeLocation().direction().withY(0D) : toward.normalize();
    Loc voice = player.location().add(side.multiply(getConfig().growlDistance)).add(0D, 1D, 0D);
    FxArgs args = FxArgs.builder().number("dx", side.x()).number("dz", side.z()).build();
    FxAttach pulse = Fx.attachOwn(this, player, new FxCue(AxesDeclarations.CUE_HACKLES, args), FxKind.AESTHETIC);
    if (pulse.active()) {
      AdaptApi.scheduler().runEntity(player, pulse::end, getConfig().pulseTicks, pulse::end);
      return;
    }
    Fx.now(this, voice, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.dust(WARN, 0.6F), 4, 0D, 0D, 0D, 0.2D, 0D)
        .sound(Sounds.ENTITY_WOLF_GROWL, 0.5F, 0.9F);
  }

  /** The short brass trail behind a snapped axe, which every nearby player sees. */
  private void trail(PlayerRef player, EntityRef axe, int ticks) {
    FxAttach trail = Fx.attach(this, axe, new FxCue(AxesDeclarations.CUE_HACKLES,
        FxArgs.builder().flag("snap", true).build()), FxKind.AESTHETIC, player);
    if (trail.active()) {
      AdaptApi.scheduler().runEntity(axe, trail::end, ticks, trail::end);
      return;
    }
    timeline(axe, FxKind.AESTHETIC, player)
        .duration(ticks)
        .priority(FxPriority.TRAIL)
        .cullRadius(40)
        .frame((f, tick, progress) -> f.particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), 1, 0D, 0D, 0D, 0D, 0D))
        .start();
  }

  int outlineTicks(int level) {
    return Math.max(1, byLevel(getConfig().outlineSecondsByLevel, level) * 20);
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().bonusByLevel, level));
  }

  @Override
  public void unregister() {
    AxeThrow.steer(getId(), null);
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    snaps.clear();
    super.unregister();
  }

  /** A warning about to be raised. */
  private record Warn(LivingRef attacker) {
  }

  /** An outlined attacker, the tick its outline ends, and the tick the player first turned toward it or -1. */
  private static final class Warning {
    private final LivingRef attacker;
    private final long until;
    private volatile long lookedAt = -1L;

    Warning(LivingRef attacker, long until) {
      this.attacker = attacker;
      this.until = until;
    }

    LivingRef attacker() {
      return attacker;
    }

    long until() {
      return until;
    }

    long lookedAt() {
      return lookedAt;
    }

    void look(long at) {
      lookedAt = at;
    }
  }

  /** A snapped axe: its thrower, its target and the ticks it may still turn. */
  private record Snap(UUID owner, LivingRef target, int steps, AtomicInteger turned) {
  }

  /** The target the raised hit is owed on, until which tick. */
  private record Owed(UUID target, long until) {
  }

  @ConfigDescription("Creatures that target you from out of sight are outlined for you; your next throw at one bends onto it and hits harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds an unseen attacker stays outlined at levels 1, 2 and 3.", impact = "Higher values keep track of it longer.")
    int[] outlineSecondsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Extra damage of the snapped throw's hit at levels 1, 2 and 3, as a fraction.", impact = "Higher values make the answer hit harder.")
    double[] bonusByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "Most degrees between your throw and the attacker for the throw to bend onto it.", impact = "Higher values forgive a rougher aim.")
    double bendDegrees = 25D;
    @ConfigDoc(value = "Most degrees the snapped axe turns in one tick.", impact = "Higher values bend sooner after the throw.")
    double turnDegreesPerTick = 5D;
    @ConfigDoc(value = "How long after you first turn toward the attacker the throw may still snap, in milliseconds.", impact = "Higher values give more time to answer.")
    long snapWindowMillis = 3_000L;
    @ConfigDoc(value = "Half the width of your view cone, in degrees; attackers outside it are unseen.", impact = "Lower values warn of attackers nearer the edge of your view.")
    double viewHalfDegrees = 60D;
    @ConfigDoc(value = "Farthest a player drawing a bow on you is noticed, in blocks.", impact = "Higher values warn of farther archers, at more cost.")
    double drawRange = 32D;
    @ConfigDoc(value = "Most degrees between an archer's aim and you for the draw to count as aimed at you.", impact = "Higher values warn of rougher aims.")
    double aimDegrees = 10D;
    @ConfigDoc(value = "How long the snapped throw's raise waits for its hit, in milliseconds.", impact = "Higher values cover longer flights.")
    long owedMillis = 4_000L;
    @ConfigDoc(value = "Blocks from you toward the attacker where the growl sounds.", impact = "Higher values place the warning sound farther out.")
    double growlDistance = 3D;
    @ConfigDoc(value = "Ticks the warning pulse stays on screen.", impact = "Higher values keep the side marker up longer.")
    int pulseTicks = 16;
  }
}
