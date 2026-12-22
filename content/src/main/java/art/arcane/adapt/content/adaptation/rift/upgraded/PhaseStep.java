package art.arcane.adapt.content.adaptation.rift.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.DoubleJump;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.chronos.KernelGrants;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftManualBlink;
import art.arcane.adapt.content.adaptation.rift.RiftPearlBounce;
import art.arcane.adapt.content.adaptation.rift.RiftPearlRebound;
import art.arcane.adapt.content.adaptation.rift.RiftPearls;
import art.arcane.adapt.content.adaptation.rift.RiftResist;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

/**
 * Rift Blink, Pearl Rebound and Rift Resistance fused: a double jump blinks farther and always through walls, landing
 * with resistance, and thrown pearls bounce once off the first block they hit. Each blink costs a plain ender pearl, or
 * half a heart without one, and pays no skill XP. From level 2 a sneak hit tags a creature and the next blink swaps
 * places with it; from level 3 players too, where PvP is allowed.
 */
public class PhaseStep extends SkillUpgrade<PhaseStep.Config> implements RiftManualBlink {
  public static final Id ID = Id.adapt("rift/upgrade/phase_step");

  private static final Set<Predicate<PlayerRef>> QUIET = ConcurrentHashMap.newKeySet();
  private static final Set<Predicate<PlayerRef>> UNDERWATER = ConcurrentHashMap.newKeySet();
  private static final Id FREE_CHARGE = Id.adapt("rift/upgrade/phase_step/free_charge");
  private static final Map<Id, Intercept> INTERCEPTS = new ConcurrentHashMap<>();
  private static final Set<BiConsumer<PlayerRef, Loc>> BLINK_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Set<SwapListener> SWAP_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Set<TagListener> TAG_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Set<ToLongFunction<PlayerRef>> COOLDOWNS = ConcurrentHashMap.newKeySet();
  private static final Map<String, Map<Id, ToDoubleFunction<PlayerRef>>> CONTRIBUTIONS = new ConcurrentHashMap<>();
  private static final List<Cost> COSTS = new CopyOnWriteArrayList<>();
  private static final Map<Id, Consumer<PlayerRef>> FIZZLES = new ConcurrentHashMap<>();
  private static final Set<ToDoubleBiFunction<PlayerRef, Id>> SWAP_REACH = ConcurrentHashMap.newKeySet();
  private final Cooldowns blinkCooldowns = cooldowns();
  private final DoubleJump doubleJump = DoubleJump.create();
  private final Map<UUID, Loc> pendingBlinks = new ConcurrentHashMap<>();
  private final Map<UUID, Tag> tags = playerState();
  private final Map<UUID, Long> pearlSpends = playerState();
  private final KernelGrants predicted = new KernelGrants(RiftBlinkKernel.ID, this::blinked);
  private final RiftPearlBounce bounce = new RiftPearlBounce(
      (int level) -> Math.max(0D, Math.min(RiftPearlRebound.HARD_MAX_AIM_BIAS, getConfig().pearlAimBias)),
      () -> Math.max(0.4D, getConfig().pearlSpeed), (PlayerRef p) -> {
        addStat(p, "rift.phase-step.rebounds", 1);
        cue(p, MutationCue.WORK);
      });

  public PhaseStep() {
    super(ID);
    registerConfiguration(Config.class);
    needs(PlatformNeed.emulatedFeature(EngineFeature.PLAYER_INPUT));
    setIcon(Id.minecraft("ender_eye"));
  }

  /** Blinks of a player {@code check} accepts leave no particles or blink sound, until {@link #stopQuiet}. */
  public static void quietWhile(Predicate<PlayerRef> check) {
    QUIET.add(check);
  }

  public static void stopQuiet(Predicate<PlayerRef> check) {
    QUIET.remove(check);
  }

  /** Players {@code check} accepts can double jump to blink with their feet in water, until {@link #stopUnderwater}. */
  public static void underwaterWhile(Predicate<PlayerRef> check) {
    UNDERWATER.add(check);
  }

  public static void stopUnderwater(Predicate<PlayerRef> check) {
    UNDERWATER.remove(check);
  }

  /**
   * Runs before Phase Step resolves a press. While {@link Intercept#claims} holds the predicted blink is withheld so
   * the client never moves first; the press then goes to {@link Intercept#blink}, whose outcome decides what happens.
   */
  public static Subscription intercept(Id source, Intercept intercept) {
    INTERCEPTS.put(source, intercept);
    return () -> INTERCEPTS.remove(source, intercept);
  }

  /** While {@code takesOver} holds, Phase Step withholds the predicted blink and a press does nothing. */
  public static Subscription interceptBlink(Predicate<PlayerRef> takesOver) {
    Id source = Id.adapt("rift/upgrade/phase_step/intercept/" + UUID.randomUUID());
    return intercept(source, new Intercept() {
      @Override
      public boolean claims(PlayerRef p) {
        return takesOver.test(p);
      }

      @Override
      public Outcome blink(PlayerRef p, Loc origin, @Nullable Loc aimed) {
        return Outcome.consumed();
      }
    });
  }

  /** Told with the departure point after every accepted Phase Step, swaps included. */
  public static Subscription onBlink(BiConsumer<PlayerRef, Loc> listener) {
    BLINK_LISTENERS.add(listener);
    return () -> BLINK_LISTENERS.remove(listener);
  }

  /** Told on the caster's thread once both teleports of a tag swap landed. */
  public static Subscription onSwap(SwapListener listener) {
    SWAP_LISTENERS.add(listener);
    return () -> SWAP_LISTENERS.remove(listener);
  }

  /** Told after any tag is placed, by a sneak hit or {@link #tag}. */
  public static Subscription onTag(TagListener listener) {
    TAG_LISTENERS.add(listener);
    return () -> TAG_LISTENERS.remove(listener);
  }

  /** A per-player recharge; the shortest positive answer replaces the configured cooldown, predicted blinks included. */
  public static Subscription cooldownOverride(ToLongFunction<PlayerRef> cooldownMillis) {
    COOLDOWNS.add(cooldownMillis);
    return () -> COOLDOWNS.remove(cooldownMillis);
  }

  /**
   * Shapes the blink of the players {@code value} applies to: a value not above zero is none, and the largest of the
   * base and every contribution wins, on the predicted and the server blink alike.
   */
  public static void contribute(Id source, String scalar, ToDoubleFunction<PlayerRef> value) {
    CONTRIBUTIONS.computeIfAbsent(scalar, (String unused) -> new ConcurrentHashMap<>()).put(source, value);
  }

  /** Consulted before the plain pearl or half heart; the first cost that answers with a payment pays the blink. */
  public static Subscription costOverride(Cost cost) {
    COSTS.add(cost);
    return () -> COSTS.remove(cost);
  }

  /** While {@code spend} answers true for a player, a blink spends a banked charge of the caller's instead of a pearl. */
  public static Subscription freeCharge(Predicate<PlayerRef> spend) {
    return costOverride(new Cost() {
      @Override
      public @Nullable Payment pay(PlayerRef p, @Nullable LivingRef swapTarget) {
        return spend.test(p) ? new Payment(FREE_CHARGE, 0D) : null;
      }

      @Override
      public void refund(PlayerRef p, Payment paid) {
      }
    });
  }

  /** Told when a blink fizzles for want of a safe landing or a price. */
  public static void onFizzle(Id key, Consumer<PlayerRef> listener) {
    FIZZLES.put(key, listener);
  }

  /** Extra swap reach in blocks by tag source; the largest positive answer is added. */
  public static Subscription swapReach(ToDoubleBiFunction<PlayerRef, Id> extraBlocks) {
    SWAP_REACH.add(extraBlocks);
    return () -> SWAP_REACH.remove(extraBlocks);
  }

  private static boolean quiet(PlayerRef p) {
    return accepts(QUIET, p);
  }

  private static boolean accepts(Set<Predicate<PlayerRef>> checks, PlayerRef p) {
    for (Predicate<PlayerRef> check : checks) {
      if (check.test(p)) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable Intercept claimant(PlayerRef p) {
    for (Intercept intercept : INTERCEPTS.values()) {
      if (intercept.claims(p)) {
        return intercept;
      }
    }
    return null;
  }

  private static double scalar(PlayerRef p, String key, double base) {
    double value = base;
    Map<Id, ToDoubleFunction<PlayerRef>> contributions = CONTRIBUTIONS.get(key);
    if (contributions == null) {
      return value;
    }
    for (ToDoubleFunction<PlayerRef> contribution : contributions.values()) {
      double contributed = contribution.applyAsDouble(p);
      if (Double.isFinite(contributed) && contributed > value) {
        value = contributed;
      }
    }
    return value;
  }

  /** Makes the player's blink ready again; false when they do not hold this upgrade. */
  public boolean rearm(PlayerRef p) {
    if (getActiveLevel(p) <= 0) {
      return false;
    }
    blinkCooldowns.clear(p.uuid());
    return true;
  }

  /** The live swap tag, read without clearing it; null when there is none or it ran out. */
  public @Nullable Tag tagged(PlayerRef p) {
    Tag tag = tags.get(p.uuid());
    return tag != null && tag.expiresAt() >= System.currentTimeMillis() ? tag : null;
  }

  /**
   * Tags {@code target} for the next blink to swap with, from another source: never the caster's pets or protected
   * friendlies, and PvE or PvP and claims must allow it at both ends. Replaces the current tag.
   */
  public boolean tag(PlayerRef p, LivingRef target, Id source, long millis) {
    int level = getActiveLevel(p);
    if (level <= 0 || millis <= 0L || target.uuid().equals(p.uuid()) || !swappable(p, target, level)) {
      return false;
    }
    placeTag(p, target, source, millis);
    return true;
  }

  /** When the player's last blink took a plain ender pearl, in epoch milliseconds; 0 when it did not. */
  public long lastPearlSpend(PlayerRef p) {
    Long spent = pearlSpends.get(p.uuid());
    return spent == null ? 0L : spent;
  }

  /**
   * A Phase Step blink to {@code destination}: the arrival checks, the Phase Step price when {@code pay}, then its
   * cooldown, resistance and arrival. False with nothing spent when refused.
   */
  public boolean blinkTo(PlayerRef p, Loc destination, boolean pay) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    Loc origin = p.location();
    Loc admitted = RiftBlink.admitPredicted(this, p, origin, destination.withRotation(origin.yaw(), origin.pitch()));
    return admitted != null && travel(p, origin, admitted, new Vec3(0D, 0D, 0D), level, pay);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getDistance(level), 0), 1);
    statLore(v, Format.duration(getResistanceTicks(level) * 50D, 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getConfig().cooldownMillis, 1), 3);
    statLore(v, TextFormat.YELLOW, "* ", 1, 4);
    if (level >= getConfig().taglockLevel) {
      unlockLore(v, Text.key("adapt.upgrade.rift.phase_step.lore5"));
    }
    if (level >= getConfig().playerSwapLevel) {
      unlockLore(v, Text.key("adapt.upgrade.rift.phase_step.lore6"));
    }
  }

  @Override
  public boolean usesManualTrigger(PlayerRef player) {
    return player.gameMode().isSurvivalLike() && hasActiveAdaptation(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (!usesManualTrigger(p)) {
      predicted.sync(p, null);
      doubleJump.reset(p.uuid());
      return;
    }
    Intercept claimant = claimant(p);
    if (KernelGrants.available()) {
      boolean serverSide = claimant != null || hasFreshTag(p);
      predicted.sync(p, serverSide ? null : kernelTuning(p, getActiveLevel(p)));
      if (!serverSide) {
        doubleJump.reset(p.uuid());
        return;
      }
    }
    if (doubleJump.update(p, accepts(UNDERWATER, p)) && !pendingBlinks.containsKey(p.uuid())
        && blinkCooldowns.isReady(p.uuid(), cooldownMillis(p))) {
      press(p, getActiveLevel(p), claimant);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    doubleJump.restart(e.player().uuid());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pendingBlinks.remove(e.player().uuid());
    tags.remove(e.player().uuid());
    pearlSpends.remove(e.player().uuid());
    predicted.forget(e.player().uuid());
    doubleJump.reset(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target) || !p.isSneaking()
        || target.uuid().equals(p.uuid())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level < getConfig().taglockLevel || !swappable(p, target, level)) {
      return;
    }
    placeTag(p, target, ID, getConfig().tagMillis);
    addStat(p, "rift.phase-step.tags", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    PlayerRef p = bounce.thrower(pearl);
    int level = p == null ? 0 : getActiveLevel(p);
    if (level > 0) {
      bounce.tag(this, pearl, p, level, 1);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    bounce.hit(this, e);
  }

  private void placeTag(PlayerRef p, LivingRef target, Id source, long millis) {
    long expiresAt = System.currentTimeMillis() + millis;
    tags.put(p.uuid(), new Tag(target, expiresAt, source));
    RiftFidelity.outline(p, "phase-tag", target, RiftFidelity.RIFT, (int) Math.max(1L, millis / 50L), true);
    cue(target.location().add(0D, 1D, 0D), FxCue.of(RiftCues.BLINK), FxPriority.COMBAT, FxKind.FUNCTIONAL, p,
        (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.55f, 1.4f);
          RiftCues.ringRig(this, target.location().add(0D, 1D, 0D), p, 1.1D, 0.3D);
        });
    for (TagListener listener : TAG_LISTENERS) {
      listener.tagged(p, target, source, expiresAt);
    }
  }

  private long cooldownMillis(PlayerRef p) {
    long shortest = Long.MAX_VALUE;
    for (ToLongFunction<PlayerRef> override : COOLDOWNS) {
      long millis = override.applyAsLong(p);
      if (millis > 0L && millis < shortest) {
        shortest = millis;
      }
    }
    return shortest == Long.MAX_VALUE ? getConfig().cooldownMillis : shortest;
  }

  private double reach(PlayerRef p, int level) {
    return Math.min(128D, scalar(p, RiftBlinkKernel.DISTANCE, getDistance(level)));
  }

  private double carry(PlayerRef p) {
    double momentum = Double.isFinite(getConfig().momentumCarry) ? Math.max(0D, getConfig().momentumCarry) : 0D;
    return scalar(p, RiftBlinkKernel.CARRY, momentum);
  }

  private int snapDepth(PlayerRef p) {
    return (int) scalar(p, RiftBlinkKernel.SNAP, Math.max(0, getConfig().groundSnapDepth));
  }

  private MotionTuning kernelTuning(PlayerRef p, int level) {
    Map<String, Double> scalars = new HashMap<>();
    scalars.put(RiftBlinkKernel.DISTANCE, getDistance(level));
    scalars.put(RiftBlinkKernel.MIN_DISTANCE, getConfig().minDistance);
    scalars.put(RiftBlinkKernel.CARRY, Double.isFinite(getConfig().momentumCarry) ? Math.max(0D, getConfig().momentumCarry) : 0D);
    scalars.put(RiftBlinkKernel.SNAP, (double) Math.max(0, getConfig().groundSnapDepth));
    scalars.put(RiftBlinkKernel.COOLDOWN, (double) Math.max(0L, cooldownMillis(p) / 50L));
    scalars.put(RiftBlinkKernel.PHASE, 1D);
    for (Map.Entry<String, Map<Id, ToDoubleFunction<PlayerRef>>> entry : CONTRIBUTIONS.entrySet()) {
      scalars.put(entry.getKey(), scalar(p, entry.getKey(), scalars.getOrDefault(entry.getKey(), 0D)));
    }
    return new MotionTuning(level, Map.copyOf(scalars));
  }

  private boolean hasFreshTag(PlayerRef p) {
    return tagged(p) != null;
  }

  /** A press of the double jump, handed to the claiming intercept first when there is one. */
  private void press(PlayerRef p, int level, @Nullable Intercept claimant) {
    if (claimant == null) {
      blink(p, level);
      return;
    }
    Outcome outcome = claimant.blink(p, p.location(), trace(p, level));
    switch (outcome.kind()) {
      case PASS -> blink(p, level);
      case REDIRECT -> {
        if (outcome.destination() == null || !blinkTo(p, outcome.destination(), outcome.pay())) {
          fizzle(p);
        }
      }
      case MOVED -> {
        if (outcome.pay()) {
          payBlink(p, null);
        }
        blinkCooldowns.mark(p.uuid(), cooldownMillis(p));
      }
      case CONSUMED -> {
      }
    }
  }

  private @Nullable Loc trace(PlayerRef p, int level) {
    return RiftBlinkPath.find(p, p.eyeLocation().direction(), new RiftBlinkPath.Shape(reach(p, level),
        getConfig().minDistance, (double verticalAim) -> true, RiftBlink.Targeting.DISTANCE, RiftBlink.Landing.SERVER,
        snapDepth(p), 0));
  }

  private void fizzle(PlayerRef p) {
    RiftBlink.fizzleFx(this, p);
    for (Consumer<PlayerRef> listener : FIZZLES.values()) {
      listener.accept(p);
    }
  }

  /**
   * A phasing blink the client already made: the server takes the pearl or half a heart, books it as a Phase Step and
   * confirms the spot in place; with nothing to pay it puts the player back where they left.
   */
  private void blinked(PlayerRef p, MotionResult result) {
    Vec3 offset = result.displacement();
    if (offset == null || result.cue() == null || !RiftCues.BLINK.equals(result.cue().id())) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      if (!p.isOnline() || p.isDead()) {
        return;
      }
      int level = getActiveLevel(p);
      Loc origin = RiftBlink.predictedOrigin(p.location(), offset, result);
      Loc arrival = RiftBlink.admitPredicted(this, p, origin, p.location());
      if (level <= 0 || arrival == null || payBlink(p, null) == null) {
        fizzle(p);
        p.teleport(origin, TeleportCause.PLUGIN);
        return;
      }
      blinkCooldowns.mark(p.uuid(), cooldownMillis(p));
      p.setFallDistance(0F);
      RiftTeleports.phased(p, origin, arrival);
      p.teleport(arrival, TeleportCause.PLUGIN);
      int resistanceTicks = getResistanceTicks(level);
      RiftResist.riftResistStackAdd(this, p, resistanceTicks,
          RiftVoidSkin.clampResistanceAmplifier(getConfig().resistanceAmplifier));
      addStat(p, "rift.teleports", 1);
      addStat(p, "rift.phase-step.blinks", 1);
      cue(p, MutationCue.BOON);
      fireBlink(p, origin);
    });
  }

  private void blink(PlayerRef p, int level) {
    Tag tag = takeTag(p, level);
    if (tag != null) {
      swap(p, tag, level);
      return;
    }
    Loc origin = p.location();
    Vec3 direction = p.eyeLocation().direction();
    double distance = reach(p, level);
    Loc destination = trace(p, level);
    if (destination == null) {
      fizzle(p);
      return;
    }

    destination = Integrations.announceTeleport(p, this, origin, destination.withRotation(origin.yaw(), origin.pitch()))
        .orElse(null);
    if (destination == null
        || !RiftBlinkPath.validCandidate(p, origin, destination, distance, getConfig().minDistance)
        || !canInteract(p, destination) || !checkRegion(p, destination)) {
      return;
    }
    travel(p, origin, destination, direction.normalize().multiply(carry(p)), level, true);
  }

  /** Pays, teleports and books a blink to an already admitted {@code destination}; false with nothing spent. */
  private boolean travel(PlayerRef p, Loc origin, Loc destination, Vec3 carry, int level, boolean pay) {
    UUID id = p.uuid();
    if (pendingBlinks.putIfAbsent(id, origin) != null) {
      return false;
    }
    Charge charge = pay ? payBlink(p, null) : Charge.NONE;
    if (charge == null) {
      pendingBlinks.remove(id, origin);
      fizzle(p);
      return false;
    }
    if (!quiet(p)) {
      RiftBlink.departFx(this, p, origin, destination);
    }
    CompletableFuture<Boolean> teleport;
    try {
      RiftTeleports.phasing(p, destination);
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException exception) {
      AdaptApi.log().error("PhaseStep failed", exception);
      teleport = null;
    }
    if (teleport == null) {
      pendingBlinks.remove(id, origin);
      charge.refund(p);
      return false;
    }
    teleport.whenComplete((Boolean success, Throwable failure) -> {
      if (failure != null) {
        AdaptApi.log().error("PhaseStep failed", failure);
      }
      boolean landed = Boolean.TRUE.equals(success) && failure == null;
      if (!AdaptApi.scheduler().runEntity(p, () -> arrive(p, origin, carry, level, landed, charge))) {
        pendingBlinks.remove(id, origin);
      }
    });
    return true;
  }

  private void arrive(PlayerRef p, Loc origin, Vec3 carry, int level, boolean landed, Charge charge) {
    if (!pendingBlinks.remove(p.uuid(), origin)) {
      return;
    }
    if (!landed || !p.isOnline()) {
      charge.refund(p);
      return;
    }

    blinkCooldowns.mark(p.uuid(), cooldownMillis(p));
    int resistanceTicks = getResistanceTicks(level);
    RiftResist.riftResistStackAdd(this, p, resistanceTicks,
        RiftVoidSkin.clampResistanceAmplifier(getConfig().resistanceAmplifier));
    if (quiet(p)) {
      RiftBlink.land(p, carry, 0D);
    } else {
      RiftBlink.arrive(this, p, carry, 0D);
    }
    addStat(p, "rift.teleports", 1);
    addStat(p, "rift.phase-step.blinks", 1);
    cue(p, MutationCue.BOON);
    LingeringSound lingering = linger(p);
    AdaptApi.scheduler().runEntity(p, lingering::stop, resistanceTicks);
    fireBlink(p, origin);
  }

  private static void fireBlink(PlayerRef p, Loc origin) {
    for (BiConsumer<PlayerRef, Loc> listener : BLINK_LISTENERS) {
      listener.accept(p, origin);
    }
  }

  /** The tag when it is fresh, alive, near enough and still allowed; clears it either way. */
  private @Nullable Tag takeTag(PlayerRef p, int level) {
    Tag tag = tags.remove(p.uuid());
    if (tag == null || tag.expiresAt() < System.currentTimeMillis()
        || (ID.equals(tag.source()) && level < getConfig().taglockLevel)) {
      return null;
    }
    LivingRef target = tag.target();
    if (!target.isValid() || target.isDead()
        || !AdaptApi.scheduler().owns(target) || !target.location().sameWorld(p.location())
        || target.location().distance(p.location()) > reach(p, level) + extraReach(p, tag.source())
        || !swappable(p, target, level)) {
      return null;
    }
    return tag;
  }

  private static double extraReach(PlayerRef p, Id source) {
    double extra = 0D;
    for (ToDoubleBiFunction<PlayerRef, Id> reach : SWAP_REACH) {
      double blocks = reach.applyAsDouble(p, source);
      if (Double.isFinite(blocks) && blocks > extra) {
        extra = blocks;
      }
    }
    return extra;
  }

  /** Whether the player may swap with {@code target} at both ends: claims, PvP for players, PvE for creatures. */
  private boolean swappable(PlayerRef p, LivingRef target, int level) {
    if (isProtectedFriendly(p, target) || p.uuid().equals(target.tameOwner())
        || !RiftEnderTaglock.taggable(target, level, RiftEnderTaglock.LARGE_WIDTH, RiftEnderTaglock.LARGE_HEIGHT)) {
      return false;
    }
    Loc there = target.location();
    Loc here = p.location();
    boolean allowed = target instanceof PlayerRef
        ? level >= getConfig().playerSwapLevel && canPVP(p, there) && canPVP(p, here)
        : canPVE(p, there) && canPVE(p, here);
    return allowed && canInteract(p, there) && checkRegion(p, there);
  }

  /**
   * Swaps places with the tagged target. A player target must be allowed into the caster's spot and its teleport is
   * announced too; the target moves only once the caster's own teleport landed.
   */
  private void swap(PlayerRef p, Tag tag, int level) {
    LivingRef target = tag.target();
    Loc origin = p.location();
    Loc destination = Integrations.announceTeleport(p, this, origin,
        target.location().withRotation(origin.yaw(), origin.pitch())).orElse(null);
    if (destination == null) {
      return;
    }
    Loc targetDestination = origin;
    if (target instanceof PlayerRef other) {
      targetDestination = checkRegion(other, origin) ? Integrations.announceTeleport(other, this, other.location(), origin).orElse(null)
          : null;
      if (targetDestination == null) {
        return;
      }
    }
    UUID id = p.uuid();
    if (pendingBlinks.putIfAbsent(id, origin) != null) {
      return;
    }
    Charge charge = payBlink(p, target);
    if (charge == null) {
      pendingBlinks.remove(id, origin);
      fizzle(p);
      return;
    }
    if (!quiet(p)) {
      RiftBlink.departFx(this, p, origin, destination);
      RiftCues.play(this, destination, RiftCues.BLINK, RiftCues.path(destination, origin), p, (FxEmitter unused) -> {
      });
    }
    RiftFidelity.clearMark(p, "phase-tag");
    CompletableFuture<Boolean> teleport;
    try {
      RiftTeleports.phasing(p, destination);
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException exception) {
      AdaptApi.log().error("PhaseStep failed", exception);
      teleport = null;
    }
    if (teleport == null) {
      pendingBlinks.remove(id, origin);
      charge.refund(p);
      return;
    }
    Loc swapTo = targetDestination;
    teleport.whenComplete((Boolean success, Throwable failure) -> {
      if (failure != null) {
        AdaptApi.log().error("PhaseStep failed", failure);
      }
      boolean landed = Boolean.TRUE.equals(success) && failure == null;
      if (landed) {
        AdaptApi.scheduler().runEntity(target, () -> swapTarget(p, target, origin, swapTo, tag.source()));
      }
      if (!AdaptApi.scheduler().runEntity(p, () -> {
        if (landed) {
          addStat(p, "rift.phase-step.swaps", 1);
        }
        arrive(p, origin, new Vec3(0D, 0D, 0D), level, landed, charge);
      })) {
        pendingBlinks.remove(id, origin);
      }
    });
  }

  private void swapTarget(PlayerRef p, LivingRef target, Loc casterFrom, Loc swapTo, Id source) {
    CompletableFuture<Boolean> moved = target.teleport(swapTo, TeleportCause.PLUGIN);
    if (moved == null || SWAP_LISTENERS.isEmpty()) {
      return;
    }
    moved.whenComplete((Boolean success, Throwable failure) -> {
      if (failure == null && Boolean.TRUE.equals(success)) {
        AdaptApi.scheduler().runEntity(p, () -> {
          for (SwapListener listener : SWAP_LISTENERS) {
            listener.swapped(p, target, casterFrom, swapTo, source);
          }
        });
      }
    });
  }

  /**
   * The first cost override's payment, else a plain ender pearl, else half a heart when the player has more than that
   * left; null when nothing paid.
   */
  private @Nullable Charge payBlink(PlayerRef p, @Nullable LivingRef swapTarget) {
    for (Cost cost : COSTS) {
      Payment paid = cost.pay(p, swapTarget);
      if (paid != null) {
        pearlSpends.remove(p.uuid());
        return new Charge(cost, paid);
      }
    }
    if (RiftPearls.payPlainPearls(this, p, "blink", 1)) {
      pearlSpends.put(p.uuid(), System.currentTimeMillis());
      return Charge.NONE;
    }
    double cost = Math.max(0D, getConfig().healthCost);
    boolean paid = p.health() > cost && payHealthCost(p, "blink", (int) Math.ceil(cost), () -> {
      if (p.health() <= cost) {
        return false;
      }
      p.setHealth(p.health() - cost);
      return true;
    });
    if (!paid) {
      return null;
    }
    pearlSpends.remove(p.uuid());
    return Charge.NONE;
  }

  /** A live swap tag: the target, when it runs out in epoch milliseconds, and who placed it. */
  public record Tag(LivingRef target, long expiresAt, Id source) {
  }

  /** What an intercept does with a press. */
  public record Outcome(Kind kind, @Nullable Loc destination, boolean pay) {
    public enum Kind { PASS, REDIRECT, MOVED, CONSUMED }

    /** Phase Step blinks as it would have. */
    public static Outcome pass() {
      return new Outcome(Kind.PASS, null, false);
    }

    /** Phase Step blinks to {@code destination} instead, through the arrival checks; {@code pay} charges its price. */
    public static Outcome redirect(Loc destination, boolean pay) {
      return new Outcome(Kind.REDIRECT, destination, pay);
    }

    /** The intercept made its own move; Phase Step starts its cooldown and charges its price when {@code pay}. */
    public static Outcome moved(boolean pay) {
      return new Outcome(Kind.MOVED, null, pay);
    }

    /** The press is used up and nothing moves. */
    public static Outcome consumed() {
      return new Outcome(Kind.CONSUMED, null, false);
    }
  }

  public interface Intercept {
    boolean claims(PlayerRef p);

    Outcome blink(PlayerRef p, Loc origin, @Nullable Loc aimed);
  }

  public interface SwapListener {
    void swapped(PlayerRef p, LivingRef target, Loc casterFrom, Loc targetTo, Id tagSource);
  }

  public interface TagListener {
    void tagged(PlayerRef p, LivingRef target, Id source, long expiresAt);
  }

  /** Another price for a blink: a non-null payment pays it, and is handed back when the teleport fails. */
  public interface Cost {
    @Nullable Payment pay(PlayerRef p, @Nullable LivingRef swapTarget);

    void refund(PlayerRef p, Payment paid);
  }

  /** What a cost took, as the cost itself describes it. */
  public record Payment(Id source, double amount) {
  }

  private record Charge(@Nullable Cost cost, @Nullable Payment payment) {
    private static final Charge NONE = new Charge(null, null);

    void refund(PlayerRef p) {
      if (cost != null && payment != null) {
        cost.refund(p, payment);
      }
    }
  }

  double getDistance(int level) {
    double distance = getConfig().distanceBase + (level * getConfig().distancePerLevel);
    return Double.isFinite(distance) ? Math.max(0D, Math.min(128D, distance)) : 0D;
  }

  int getResistanceTicks(int level) {
    return getConfig().resistanceTicksBase + (level * getConfig().resistanceTicksPerLevel);
  }

  @ConfigDescription("Double jump to blink far through walls with resistance on arrival for a pearl or half a heart; thrown pearls bounce once.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Blink distance before level scaling, in blocks.", impact = "Higher values reach farther.")
    double distanceBase = 30;
    @ConfigDoc(value = "Blink distance added per level, in blocks.", impact = "Higher values reward higher levels more; capped at 128.")
    double distancePerLevel = 6;
    @ConfigDoc(value = "Shortest blink that counts, in blocks.", impact = "Higher values stop short hops from using the blink.")
    double minDistance = 2;
    @ConfigDoc(value = "Blocks searched downward from the aimed point for solid ground.", impact = "Higher values snap more blinks onto the ground.")
    int groundSnapDepth = 5;
    @ConfigDoc(value = "Speed kept along the look direction after a blink.", impact = "Higher values give a stronger dash on arrival.")
    double momentumCarry = 0.35;
    @ConfigDoc(value = "Time between two blinks, in milliseconds.", impact = "Lower values allow blinking more often.")
    long cooldownMillis = 2500;
    @ConfigDoc(value = "Resistance after a blink before level scaling, in ticks.", impact = "Higher values protect you longer on arrival.")
    int resistanceTicksBase = 40;
    @ConfigDoc(value = "Resistance after a blink added per level, in ticks.", impact = "Higher values reward higher levels more.")
    int resistanceTicksPerLevel = 20;
    @ConfigDoc(value = "Resistance amplifier on arrival.", impact = "Higher values cut more damage while it lasts.")
    int resistanceAmplifier = 2;
    @ConfigDoc(value = "Share of a bounced pearl's direction taken from your crosshair.", impact = "Higher values steer bounces toward where you look.")
    double pearlAimBias = 0.6;
    @ConfigDoc(value = "Launch speed of a bounced pearl.", impact = "Higher values throw the bounce farther.")
    double pearlSpeed = 1.5;
    @ConfigDoc(value = "Health taken per blink when you carry no plain ender pearl.", impact = "Higher values make pearl-free blinks cost more; you never blink below this.")
    double healthCost = 1;
    @ConfigDoc(value = "Level from which a sneak hit tags a creature to swap places with.", impact = "Lower values unlock the swap sooner.")
    int taglockLevel = 2;
    @ConfigDoc(value = "Level from which players can be tagged and swapped, where PvP is allowed.", impact = "Lower values allow player swaps sooner.")
    int playerSwapLevel = 3;
    @ConfigDoc(value = "How long a tag waits for your next blink, in milliseconds.", impact = "Higher values keep the tag longer.")
    long tagMillis = 30000;
  }
}
