package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * What the Axes abilities read from the adaptations they build on: parent levels on a mutated line, thrown axes and
 * their recovery stamps, Sundering Cleave's stacks and arc, and Bark Hide stacks.
 */
public final class AxesKit {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final String RECOVERY_PREFIX = "throwing_axe_recovery_";
  private static final Id SUNDER_KEY = Id.of("adapt", "upgraded-axes-sundering-cleave");
  private static final String BARK_SLOT = "bark";
  private static final double BARK_POINTS = 4D;
  private static final long GONE_CHECK_TICKS = 5L;
  private static final int GONE_CHECKS = 240;
  /** Where a returning axe ends: the thrower's body centre. */
  public static final double RETURN_HEIGHT = 0.9D;
  private static final double RETURN_LIFT = 0.6D;
  private static final double PLAIN_SOUND_REACH = 16D;

  private static final Map<Id, ToDoubleFunction<PlayerRef>> CLEAVE_RADII = new ConcurrentHashMap<>();
  private static final Map<Id, BiFunction<PlayerRef, LivingRef, List<LivingRef>>> CLEAVE_TARGETS = new ConcurrentHashMap<>();
  private static final Map<Id, BiPredicate<PlayerRef, ItemRef>> AXE_ALSO = new ConcurrentHashMap<>();
  private static final Map<String, Subscription> SUBSCRIPTIONS = new ConcurrentHashMap<>();

  private AxesKit() {
  }

  /** Whether {@code projectile} is an axe a player threw with Throwing Axe or Worldsplitter. */
  public static boolean isThrownAxe(@Nullable EntityRef projectile) {
    if (AxeThrow.moddedThrower(projectile) != null) {
      return true;
    }
    if (!(projectile instanceof ProjectileRef ball) || !SNOWBALL.equals(ball.type()) || ball.data().has(AxeThrow.FLUNG_KEY)) {
      return false;
    }
    ItemRef look = ball.item();
    return look != null && !look.isEmpty() && ItemKinds.isAxe(look) && ball.shooter() instanceof PlayerRef;
  }

  /** The player who threw {@code projectile}, when it is a thrown axe. */
  public static @Nullable PlayerRef thrower(@Nullable EntityRef projectile) {
    UUID modded = AxeThrow.moddedThrower(projectile);
    if (modded != null) {
      return AdaptApi.platform().host().player(modded);
    }
    return isThrownAxe(projectile) && ((ProjectileRef) projectile).shooter() instanceof PlayerRef player ? player : null;
  }

  /** The axe a player threw this moment, flying from their eyes, or null. */
  public static @Nullable Launched justThrown(PlayerRef player) {
    AxeThrow.Launch launch = AxeThrow.moddedLaunch(player.uuid());
    if (launch != null) {
      EntityRef entity = launch.flying().entity();
      return new Launched(entity.uuid(), entity, launch.axe(), launch.item(), null);
    }
    Loc eye = player.eyeLocation();
    for (EntityRef entity : player.world().entitiesIn(Box.around(eye.position(), 2D, 2D, 2D), AxesKit::isThrownAxe)) {
      if (entity instanceof ProjectileRef ball && ball.ticksLived() <= 1 && player.uuid().equals(ball.shooterId())) {
        ItemRef look = ball.item();
        return new Launched(ball.uuid(), ball, look == null || look.isEmpty() ? IRON_AXE : look.type(), look, ball);
      }
    }
    return null;
  }

  /** A thrown axe that just left the hand: the snowball on Bukkit, the axe entity itself on the modded path. */
  public record Launched(UUID id, EntityRef entity, Id axeType, @Nullable ItemRef item, @Nullable ProjectileRef ball) {
    public Loc location() {
      return entity.location();
    }
  }

  /** One thrown-axe impact, from the snowball's hit event or the modded axe's own hit. */
  public record Impact(PlayerRef thrower, UUID axe, EntityRef entity, Loc at, @Nullable EntityRef hitEntity,
                       @Nullable BlockRef hitBlock, Id axeType, Vec3 velocity, @Nullable Thrown flying) {
    public boolean modded() {
      return flying != null;
    }
  }

  /** The impact a snowball hit event describes, when the snowball is a thrown axe. */
  public static @Nullable Impact impact(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef thrower = thrower(ball);
    if (thrower == null) {
      return null;
    }
    ItemRef look = ball.item();
    return new Impact(thrower, ball.uuid(), ball, ball.location(), e.hitEntity(), e.hitBlock(),
        look == null || look.isEmpty() ? IRON_AXE : look.type(), ball.velocity(), null);
  }

  /** Hears modded thrown-axe impacts as {@link Impact}s; the snowball path still comes through the hit event. */
  public static void onImpact(Id key, Consumer<Impact> listener) {
    AxeThrow.onModdedHit(key, (PlayerRef player, ThrownHit hit) -> {
      EntityRef entity = hit.thrown().entity();
      Id type = AxeThrow.moddedAxeType(entity);
      listener.accept(new Impact(player, entity.uuid(), entity, hit.at(), hit.entity(), hit.block(),
          type == null ? IRON_AXE : type, hit.velocity(), hit.thrown()));
    });
  }

  /** A stealth throw keeps its damage and return path but carries no whirl, ground wave or recall flare. */
  static void onStealthImpact(PairAbility<?> ability, Id key, Consumer<Impact> listener) {
    onImpact(key, listener);
    AxeThrow.onThrow(key, (player, shape) -> shape.whirl() && ability.getActiveLevel(player) > 0
        ? new AxeThrow.ThrowShape(shape.speedScale(), shape.gravity(), false) : shape);
  }

  /** Shows {@code item} carried by {@code entity} for {@code ticks}; false where layers are not drawn. */
  public static boolean carry(EntityRef entity, ItemRef item, int ticks) {
    LayerPort port = LayerPort.current();
    return port.available() && item != null && !item.isEmpty()
        && port.show(entity, LayerSpec.of(AxesDeclarations.LAYER_CARRIED).item(item).forTicks(ticks));
  }

  /** Ends {@link #carry}. */
  public static void drop(EntityRef entity) {
    LayerPort port = LayerPort.current();
    if (port.available()) {
      port.hide(entity, AxesDeclarations.LAYER_CARRIED);
    }
  }

  /**
   * Outlines {@code entity} for {@code viewer} for {@code ticks}, seen through walls when {@code throughWalls}; false
   * where the viewer's client draws no marks and the caller keeps its glow or particles.
   */
  public static boolean mark(PairAbility<?> owner, PlayerRef viewer, EntityRef entity, Rgb color, boolean throughWalls,
                             int ticks) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(viewer)) {
      return false;
    }
    MarkStyle style = throughWalls ? MarkStyle.outline(color).seenThroughWalls() : MarkStyle.outline(color);
    return marks.entity(owner.getId().toString(), entity.uuid().toString(), viewer, entity, style, ticks);
  }

  /**
   * Plays the Axes pair cue {@code name} at {@code at}; viewers who cannot play it get {@code legacy}, today's effect.
   */
  public static void cue(PairAbility<?> owner, Loc at, Id cue, FxArgs args, FxPriority priority,
                         @Nullable PlayerRef cause, Runnable legacy) {
    AxeFidelity.cue(owner, at, cue, args, priority, FxKind.AESTHETIC, cause, legacy);
  }

  /** As {@link #cue(PairAbility, Loc, Id, FxArgs, FxPriority, PlayerRef, Runnable)}, following an entity. */
  public static void cue(PairAbility<?> owner, EntityRef at, Id cue, FxArgs args, FxPriority priority,
                         @Nullable PlayerRef cause, Runnable legacy) {
    AxeFidelity.cue(owner, at, cue, args, priority, FxKind.AESTHETIC, cause, legacy);
  }

  /** The recovery stamp Throwing Axe keeps in the thrower's data for the axe riding {@code projectile}. */
  public static Id recoveryKey(UUID projectile) {
    return Id.adapt(RECOVERY_PREFIX + projectile.toString().replace("-", ""));
  }

  /**
   * Takes the axe riding {@code projectile} out of Throwing Axe's keeping and into the thrower's hand or inventory, so
   * it neither drops where it landed nor returns a second time. False when there was no stamp to take.
   */
  public static boolean recall(PlayerRef player, UUID projectile) {
    return deliver(player, recoveryKey(projectile));
  }

  /**
   * Moves the stamp of {@code projectile} to a held key, so Throwing Axe leaves the axe alone while it is on its way
   * back. A held stamp is still a recovery stamp: a quit, crash or restart hands it back on the next join. Null when
   * there was no stamp.
   */
  public static @Nullable Id hold(PlayerRef player, UUID projectile) {
    DataHolder data = player.data();
    DataKey<byte[]> from = stamp(recoveryKey(projectile));
    byte[] encoded = data.get(from);
    if (encoded == null) {
      return null;
    }
    Id held = heldKey(projectile);
    data.set(stamp(held), encoded);
    data.remove(from.id());
    return held;
  }

  private static Id heldKey(UUID projectile) {
    return Id.adapt(RECOVERY_PREFIX + projectile.toString().replace("-", "") + "_held");
  }

  /**
   * Hands the axe stamped under {@code key} to the player; false when it was already handed back, or when the player is
   * dead and the axe drops where they lie instead of into an inventory the respawn would discard.
   */
  public static boolean deliver(PlayerRef player, Id key) {
    DataHolder data = player.data();
    DataKey<byte[]> stamp = stamp(key);
    byte[] encoded = data.get(stamp);
    if (encoded == null || !player.isOnline()) {
      return false;
    }
    ItemRef axe;
    try {
      axe = AdaptApi.platform().host().items().deserialize(encoded);
    } catch (Throwable error) {
      return false;
    }
    data.remove(key);
    if (player.isDead()) {
      player.world().dropItem(player.location().position(), axe);
      return false;
    }
    ItemRef main = player.inventory().mainHand();
    if (main == null || main.isEmpty()) {
      player.inventory().setMainHand(axe);
    } else {
      for (ItemRef left : player.inventory().addItem(axe)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    return true;
  }

  /**
   * Runs {@code gone} once {@code flying} has left the world, checked every few ticks, or when the player's tasks
   * retire, so a throw that never lands still lets go of what it carried. Stops checking after a minute. {@code gone}
   * may run more than once and must be safe to repeat.
   */
  public static void whenGone(PlayerRef player, EntityRef flying, Runnable gone) {
    watch(player, flying, gone, GONE_CHECKS);
  }

  private static void watch(PlayerRef player, EntityRef flying, Runnable gone, int left) {
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      if (flying.isValid() && left > 1) {
        watch(player, flying, gone, left - 1);
      } else {
        gone.run();
      }
    }, GONE_CHECK_TICKS, gone)) {
      gone.run();
    }
  }

  /**
   * For {@code audience}: the axe as an item display arcing from {@code from} to the player's body centre over
   * {@code ticks}, spinning, then {@code arrive} runs once at the player.
   */
  public static void returnArc(PairAbility<?> owner, PlayerRef player, ItemRef axe, Loc from, int ticks,
                               Predicate<PlayerRef> audience, Runnable arrive) {
    int span = Math.max(2, ticks);
    DisplayRig rig = axe == null || axe.isEmpty() ? null
        : DisplayRig.open(owner, from, 32D, span + 2, FxKind.AESTHETIC, player, audience);
    if (rig == null) {
      arrive.run();
      return;
    }
    Vec3 home = player.location().add(0D, RETURN_HEIGHT, 0D).position().subtract(rig.anchor().position());
    ItemDisplayRef shown = rig.item(axe, arcPose(home, 0D), Billboard.FIXED, null);
    if (shown == null) {
      rig.close();
      arrive.run();
      return;
    }
    rig.reveal();
    for (int step = 2; step <= span; step += 2) {
      double t = Math.min(1D, step / (double) span);
      rig.later(step - 1, () -> rig.pose(shown, arcPose(home, t), 2));
    }
    rig.later(span, () -> {
      rig.close();
      arrive.run();
    });
  }

  /** Plays {@code sound} at {@code at} to the players within 16 blocks whose client draws no cues. */
  public static void plainSound(ContentComponent owner, Loc at, @Nullable PlayerRef cause, Id sound, float volume, float pitch) {
    sound(owner, at, cause, sound, volume, pitch, DisplayRig::fallbackViewer);
  }

  /** As {@link #plainSound}, to the players in reach that {@code audience} accepts. */
  public static void sound(ContentComponent owner, Loc at, @Nullable PlayerRef cause, Id sound, float volume, float pitch,
                           Predicate<PlayerRef> audience) {
    if (at == null || at.world() == null) {
      return;
    }
    for (PlayerRef viewer : at.world().players()) {
      Loc stands = viewer.location();
      if (stands != null && stands.distanceSquared(at) <= PLAIN_SOUND_REACH * PLAIN_SOUND_REACH && audience.test(viewer)) {
        Fx.now(owner, at, FxPriority.TRAIL, FxKind.AESTHETIC, cause).only(viewer).sound(sound, volume, pitch);
      }
    }
  }

  private static Transform arcPose(Vec3 home, double t) {
    Vec3 at = home.multiply(t).add(0D, Math.sin(Math.PI * t) * RETURN_LIFT, 0D);
    Quat spin = Quat.axisAngle(0F, 0F, 1F, (float) (t * Math.PI * 4D));
    return new Transform(at, spin, new Vec3(0.6D, 0.6D, 0.6D), Quat.IDENTITY);
  }

  /** Whether Throwing Axe still keeps a recovery stamp for the axe riding {@code projectile}. */
  public static boolean stamped(PlayerRef player, UUID projectile) {
    return player.data().has(stamp(recoveryKey(projectile)));
  }

  /**
   * Stamps {@code axe} under the held key of {@code projectile}, as {@link #hold} would leave it, for an axe Throwing
   * Axe no longer keeps. Null when that key is already taken.
   */
  public static @Nullable Id keep(PlayerRef player, UUID projectile, ItemRef axe) {
    Id held = heldKey(projectile);
    DataHolder data = player.data();
    if (data.has(stamp(held))) {
      return null;
    }
    data.set(stamp(held), AdaptApi.platform().host().items().serialize(axe));
    return held;
  }


  /**
   * Replaces the axe Throwing Axe's recovery stamp holds for {@code projectile} with {@code axe}, so that copy is the
   * one handed back. False, and nothing stamped, when there was no stamp to rewrite.
   */
  public static boolean restamp(PlayerRef player, UUID projectile, ItemRef axe) {
    DataKey<byte[]> stamp = stamp(recoveryKey(projectile));
    DataHolder data = player.data();
    if (!data.has(stamp)) {
      return false;
    }
    data.set(stamp, AdaptApi.platform().host().items().serialize(axe));
    return true;
  }

  /** The axe riding the thrown axe {@code projectile}, read from its recovery stamp; null when there is none. */
  public static @Nullable ItemRef carriedAxe(PlayerRef player, UUID projectile) {
    byte[] encoded = player.data().get(stamp(recoveryKey(projectile)));
    if (encoded == null) {
      return null;
    }
    try {
      return AdaptApi.platform().host().items().deserialize(encoded);
    } catch (Throwable error) {
      return null;
    }
  }

  private static DataKey<byte[]> stamp(Id key) {
    return DataKey.of(key, DataCodecs.BYTE_ARRAY);
  }

  /**
   * The level {@code parent} works at for the player: its own level, or the level a held upgrade it is a source of
   * lends it. A player who mutated a skill reads 0 on the originals its upgrades stand in for, so the abilities read
   * their parents through this.
   */
  public static int level(PlayerRef player, @Nullable Adaptation<?> parent) {
    return Mutations.workingLevel(parent, player);
  }

  /** {@link #level} of the registered adaptation {@code id}; 0 when it is missing. */
  public static int level(PlayerRef player, Id id) {
    return level(player, AdaptApi.content().adaptation(id).orElse(null));
  }

  /** The Sundering Cleave the player holds, or null; on a mutated Axes line it is what Sunder and Cleave became. */
  public static @Nullable SunderingCleave sunderingCleave(PlayerRef player) {
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    return cleave == null || !cleave.isEnabled() || cleave.getActiveLevel(player) <= 0 ? null : cleave;
  }

  /** Sunder stacks {@code attacker}'s Sundering Cleave has put on {@code target}; 0 without it or a layer. */
  public static int sunderStacks(PlayerRef attacker, LivingRef target) {
    SunderingCleave cleave = sunderingCleave(attacker);
    if (cleave == null || !target.hasAttribute(Attributes.ARMOR)) {
      return 0;
    }
    AttributeMod layer = target.modifier(Attributes.ARMOR, SUNDER_KEY);
    double shred = cleave.getShredPerStack(cleave.getActiveLevel(attacker));
    return layer == null || shred <= 0D ? 0 : (int) Math.round(-layer.amount() / shred);
  }

  /** The Sunder stack cap at {@code attacker}'s Sundering Cleave level; 0 without it. */
  public static int sunderCap(PlayerRef attacker) {
    SunderingCleave cleave = sunderingCleave(attacker);
    return cleave == null ? 0 : cleave.getMaxStacks(cleave.getActiveLevel(attacker));
  }

  /**
   * Bark Hide stacks the player still carries: the stacks of their last chop while its grace lasts, no more than the
   * absorption left to hold them.
   */
  public static int barkStacks(PlayerRef player) {
    AxeBarkHide bark = barkHide();
    int level = bark == null ? 0 : bark.getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    AxeBarkHide.BarkState state = bark.states.get(player.uuid());
    int stacks = AxeBarkHide.currentStacks(state, System.currentTimeMillis(), bark.getGracePeriodTicks(level) * 50L);
    return Math.min(stacks, (int) Math.ceil(player.absorption() / BARK_POINTS - 1.0E-6D));
  }

  /** Removes {@code count} Bark Hide stacks with their absorption; the stacks actually removed. */
  public static int spendBark(PlayerRef player, int count) {
    AxeBarkHide bark = barkHide();
    int carried = barkStacks(player);
    int spent = Math.min(carried, Math.max(0, count));
    if (bark == null || spent <= 0) {
      return 0;
    }
    AxeBarkHide.BarkState state = bark.states.get(player.uuid());
    int left = carried - spent;
    long lastWork = state == null ? System.currentTimeMillis() : state.lastWorkAt();
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(left, lastWork, false));
    int level = bark.getActiveLevel(player);
    long graceLeft = Math.max(1L, (lastWork + bark.getGracePeriodTicks(level) * 50L - System.currentTimeMillis()) / 50L);
    if (!AxeFidelity.barkHide(player, left, (int) graceLeft) && absorptionCeiling(player)) {
      AdaptAttributeService.get().applyTimed(player, bark.getId().toString(), BARK_SLOT, Attributes.MAX_ABSORPTION,
          AxeBarkHide.absorptionPoints(left), AttributeOperation.ADD_VALUE, (int) graceLeft);
    }
    player.setAbsorption(Math.min(player.absorption(), AxeBarkHide.absorptionPoints(left)));
    AxeFidelity.layer(player, AxesDeclarations.LAYER_BARK, left, (int) graceLeft);
    return spent;
  }

  /** Adds {@code count} Bark Hide stacks, up to its cap, as chopping logs would; the stacks actually added. */
  public static int addBark(PlayerRef player, int count) {
    AxeBarkHide bark = barkHide();
    int level = bark == null ? 0 : bark.getActiveLevel(player);
    return level <= 0 ? 0 : addBark(player, bark, level, count, bark.getGracePeriodTicks(level));
  }

  /**
   * Adds {@code count} Bark Hide stacks held for {@code holdTicks} in place of Bark Hide's chop grace, still capped by
   * its level cap; the stacks actually added, 0 without Bark Hide.
   */
  public static int addBark(PlayerRef player, int count, int holdTicks) {
    AxeBarkHide bark = barkHide();
    int level = bark == null ? 0 : bark.getActiveLevel(player);
    return level <= 0 ? 0 : addBark(player, bark, level, count, Math.max(1, holdTicks));
  }

  private static int addBark(PlayerRef player, AxeBarkHide bark, int level, int count, int holdTicks) {
    if (count <= 0) {
      return 0;
    }
    long now = System.currentTimeMillis();
    int grace = bark.getGracePeriodTicks(level);
    int current = AxeBarkHide.currentStacks(bark.states.get(player.uuid()), now, grace * 50L);
    int next = Math.min(bark.getAbsorptionCap(level), current + count);
    // The stacks decay grace ticks after the last work, so a hold is written as work done that far ahead.
    long lastWork = now + (holdTicks - grace) * 50L;
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(next, lastWork, false));
    grace = holdTicks;
    double points = AxeBarkHide.absorptionPoints(next);
    if (!AxeFidelity.barkHide(player, next, grace) && absorptionCeiling(player)) {
      AdaptAttributeService.get().applyTimed(player, bark.getId().toString(), BARK_SLOT, Attributes.MAX_ABSORPTION, points,
          AttributeOperation.ADD_VALUE, grace);
    }
    if (next > current) {
      player.setAbsorption(Math.max(player.absorption(), points));
    }
    AxeFidelity.layer(player, AxesDeclarations.LAYER_BARK, next, grace);
    return next - current;
  }

  /** Whether the player has an absorption ceiling Bark Hide can raise, natively or through the emulator. */
  private static boolean absorptionCeiling(PlayerRef player) {
    return player.hasAttribute(Attributes.MAX_ABSORPTION) || AdaptAttributeService.get().isEmulated(Attributes.MAX_ABSORPTION);
  }

  /** The Bark Hide stack cap at the player's level; 0 without Bark Hide. */
  public static int barkCap(PlayerRef player) {
    AxeBarkHide bark = barkHide();
    int level = bark == null ? 0 : bark.getActiveLevel(player);
    return level <= 0 ? 0 : bark.getAbsorptionCap(level);
  }

  private static @Nullable AxeBarkHide barkHide() {
    AxeBarkHide bark = PairAbility.owned(AxeBarkHide.ID, AxeBarkHide.class);
    return bark == null || !bark.isEnabled() ? null : bark;
  }

  /**
   * The creatures Sundering Cleave's arc strikes besides {@code primary} on this axe hit, as it finds them: its cone out
   * to {@link #cleaveRadius}, where targets past its own radius need line of sight from {@code primary}, then the extra
   * targets of {@link #onCleaveTargets}. Empty without it.
   */
  public static List<LivingRef> cleaveTargets(AxeCleaveArc arc, PlayerRef player, LivingRef primary) {
    SunderingCleave cleave = sunderingCleave(player);
    if (cleave == null) {
      return List.of();
    }
    double base = cleave.getConfig().radius;
    double radius = cleaveRadius(player);
    List<LivingRef> found = arc.targets(player, primary, radius, cleave.getHalfArcDegrees(cleave.getActiveLevel(player)),
        cleave.getConfig().maxTargets, cleave.preferenceEnabled(player, AxePreferences.PLAYERS),
        cleave.ignoresPassive(player));
    List<LivingRef> targets = new ArrayList<>(found.size());
    Set<UUID> seen = new HashSet<>();
    seen.add(primary.uuid());
    seen.add(player.uuid());
    Vec3 at = primary.location().position();
    for (LivingRef target : found) {
      if (radius <= base || target.location().position().distanceSquared(at) <= base * base
          || primary.hasLineOfSight(target)) {
        targets.add(target);
        seen.add(target.uuid());
      }
    }
    for (BiFunction<PlayerRef, LivingRef, List<LivingRef>> provider : CLEAVE_TARGETS.values()) {
      List<LivingRef> extra = provider.apply(player, primary);
      if (extra == null) {
        continue;
      }
      for (LivingRef target : extra) {
        if (target != null && !target.isDead() && seen.add(target.uuid()) && extraAllowed(cleave, player, target)) {
          targets.add(target);
        }
      }
    }
    return targets;
  }

  private static boolean extraAllowed(SunderingCleave cleave, PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef) {
      if (!cleave.preferenceEnabled(player, AxePreferences.PLAYERS)) {
        return false;
      }
    } else if (TargetRules.claimed(target)) {
      return false;
    }
    return AdaptationDamageTargets.allows(target, cleave.ignoresPassive(player))
        && TargetRules.harmable(cleave, player, target);
  }

  /** Sundering Cleave's arc radius for the player, or Cleave's default reach without it, raised by {@link #onCleaveRadius}. */
  public static double cleaveRadius(PlayerRef player) {
    SunderingCleave cleave = sunderingCleave(player);
    double radius = cleave == null ? 3D : cleave.getConfig().radius;
    for (ToDoubleFunction<PlayerRef> provider : CLEAVE_RADII.values()) {
      radius = Math.max(radius, provider.applyAsDouble(player));
    }
    return radius;
  }

  /**
   * Lets {@code owner} raise the player's Sundering Cleave radius; the largest provided radius wins, and targets past
   * the base radius need line of sight from the struck target. Registering again replaces the earlier provider.
   */
  public static void onCleaveRadius(PairAbility<?> owner, ToDoubleFunction<PlayerRef> radius) {
    CLEAVE_RADII.put(owner.getId(), radius);
  }

  static void removeCleaveRadius(PairAbility<?> owner) {
    CLEAVE_RADII.remove(owner.getId());
  }

  /**
   * Lets {@code owner} add targets to a Sundering Cleave swing's arc, deduplicated and capped by the provider; extras
   * still pass the damage, PvP and passive rules, the player's allies are spared and creatures {@link TargetRules#claimed}
   * (other than players) are dropped.
   */
  public static void onCleaveTargets(PairAbility<?> owner, BiFunction<PlayerRef, LivingRef, List<LivingRef>> extra) {
    CLEAVE_TARGETS.put(owner.getId(), extra);
  }

  /**
   * Hears every axe swing Sundering Cleave handles, once, after its arc targets are found; arc strikes never call it
   * again. Registering again under the same owner replaces the earlier listener.
   */
  public static void onCleave(PairAbility<?> owner, BiConsumer<PlayerRef, SunderingCleave.Cleave> listener) {
    keep(owner, "cleave", SunderingCleave.onCleave(listener));
  }

  /**
   * Hears Sundering Cleave's marks gain stacks from a swing, its arc, a throw or a hook call. Registering again under
   * the same owner replaces the earlier listener.
   */
  public static void onShred(PairAbility<?> owner, SunderingCleave.ShredListener listener) {
    keep(owner, "shred", SunderingCleave.onShred(listener));
  }

  private static void keep(PairAbility<?> owner, String event, Subscription subscription) {
    Subscription old = SUBSCRIPTIONS.put(owner.getId() + "#" + event, subscription);
    if (old != null) {
      old.cancel();
    }
  }

  /**
   * Adds {@code stacks} Sunder stacks through the attacker's Sundering Cleave; the stacks the target gained, 0 without
   * it.
   */
  public static int addSunder(PlayerRef attacker, LivingRef target, int stacks) {
    SunderingCleave cleave = sunderingCleave(attacker);
    if (cleave == null || stacks <= 0) {
      return 0;
    }
    int before = cleave.stacks(attacker, target);
    cleave.shred(attacker, target, stacks);
    return Math.max(0, cleave.stacks(attacker, target) - before);
  }

  /**
   * Hits {@code target} for {@code damage} as the player with {@code weapon}, which need not be in hand: ability damage
   * under the PvP, protection and ally rules, then, when the weapon counts as an axe and the player holds Sundering
   * Cleave, its shred and arc at their level. Charges one durability to {@code weapon} (Unbreaking applies, never
   * breaking it), which the caller writes back when it passed a copy. False and nothing done when the target may not be
   * hit or no Sundering Cleave is registered to answer for the rules.
   */
  public static boolean strikeWith(PlayerRef player, ItemRef weapon, LivingRef target, double damage) {
    SunderingCleave rules = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (rules == null || damage <= 0D || target.isDead() || !target.isValid()
        || !TargetRules.harmable(rules, player, target)) {
      return false;
    }
    AbilityDamage.deal(target, damage, player);
    SunderingCleave cleave = sunderingCleave(player);
    if (cleave != null && countsAsAxe(player, weapon)) {
      int level = cleave.getActiveLevel(player);
      cleave.cleave(player, target, damage, level, cleave.getDamageShare(level), cleave.getMaxTargets());
    }
    wear(weapon);
    return true;
  }

  private static void wear(ItemRef weapon) {
    if (weapon == null || weapon.isEmpty() || weapon.isUnbreakable() || weapon.maxDamage() <= 0
        || weapon.damage() >= weapon.maxDamage() - 1) {
      return;
    }
    int unbreaking = weapon.enchantmentLevel(UNBREAKING);
    if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
      return;
    }
    weapon.setDamage(weapon.damage() + 1);
  }

  /** Whether an item counts as an axe for the player's Sundering Cleave swings and axe pair hits. */
  public static boolean countsAsAxe(PlayerRef player, ItemRef item) {
    if (ItemKinds.isAxe(item)) {
      return true;
    }
    if (item == null || item.isEmpty()) {
      return false;
    }
    for (BiPredicate<PlayerRef, ItemRef> also : AXE_ALSO.values()) {
      if (also.test(player, item)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Lets {@code owner} count more items as axes in {@link #countsAsAxe}; Shield Splitter and the vanilla shield
   * disable keep the plain axe test. Registering again replaces the earlier rule.
   */
  public static void extendAxe(PairAbility<?> owner, BiPredicate<PlayerRef, ItemRef> also) {
    AXE_ALSO.put(owner.getId(), also);
  }

  static void removeAxeExtension(PairAbility<?> owner) {
    AXE_ALSO.remove(owner.getId());
  }

  /** Whether the player was sneaking as they threw the axe riding {@code projectile}, on either throw path. */
  public static boolean thrownSneaking(PlayerRef player, UUID projectile) {
    return AxeThrow.thrownSneaking(player.uuid(), projectile);
  }

  /** Whether one of the player's thrown axes is still away. */
  public static boolean inFlight(PlayerRef player) {
    return AxeThrow.inFlight(player.uuid());
  }

  /** Cue arguments for a sweep arc in front of {@code player}: radius, span and the facing yaw. */
  public static FxArgs arcArgs(PlayerRef player, double radius) {
    SunderingCleave cleave = sunderingCleave(player);
    double span = cleave == null ? 90D : cleave.getHalfArcDegrees(cleave.getActiveLevel(player)) * 2D;
    return FxArgs.builder().number("radius", radius).number("span", span)
        .number("yaw", player.location().yaw()).build();
  }

  /** The share of a hit Sundering Cleave deals to each side target, or 0 without it. */
  public static double cleaveShare(PlayerRef player) {
    SunderingCleave cleave = sunderingCleave(player);
    return cleave == null ? 0D : cleave.getDamageShare(cleave.getActiveLevel(player));
  }

  /**
   * Up to {@code max} blocks joined to {@code origin} through any of their 26 neighbours that {@code accept} takes,
   * nearest first, {@code origin} included when accepted.
   */
  public static List<BlockRef> connected(BlockRef origin, int max, Predicate<BlockRef> accept) {
    List<BlockRef> found = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(origin);
    seen.add(origin);
    while (!open.isEmpty() && found.size() < max) {
      BlockRef block = open.poll();
      if (!accept.test(block)) {
        continue;
      }
      found.add(block);
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            BlockRef next = block.relative(x, y, z);
            if (seen.add(next) && seen.size() < max * 32) {
              open.add(next);
            }
          }
        }
      }
    }
    return found;
  }

  /** The living creatures within {@code radius} of {@code center}, the player excluded, at most 32. */
  public static List<LivingRef> around(PlayerRef player, Loc center, double radius) {
    Vec3 at = center.position();
    double reach = radius * radius;
    return center.world().entitiesIn(Box.around(at, radius, radius, radius),
            (EntityRef entity) -> entity instanceof LivingRef living && !living.uuid().equals(player.uuid())
                && !living.isDead() && living.location().position().distanceSquared(at) <= reach)
        .stream().limit(32).map((EntityRef entity) -> (LivingRef) entity).toList();
  }
}
