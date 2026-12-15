package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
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
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the Axes abilities read from the adaptations they build on: parent levels on a mutated line, thrown axes and
 * their recovery stamps, Sundering Cleave's stacks and arc, and Bark Hide stacks.
 */
public final class AxesKit {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final String RECOVERY_PREFIX = "throwing_axe_recovery_";
  private static final Id SUNDER_KEY = Id.of("adapt", "upgraded-axes-sundering-cleave");
  private static final String BARK_SLOT = "bark";
  private static final double BARK_POINTS = 4D;
  private static final long GONE_CHECK_TICKS = 5L;
  private static final int GONE_CHECKS = 240;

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
    if (level <= 0 || count <= 0) {
      return 0;
    }
    long now = System.currentTimeMillis();
    int grace = bark.getGracePeriodTicks(level);
    int current = AxeBarkHide.currentStacks(bark.states.get(player.uuid()), now, grace * 50L);
    int next = Math.min(bark.getAbsorptionCap(level), current + count);
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(next, now, false));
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
   * The creatures Sundering Cleave's arc strikes besides {@code primary} on this axe hit, found the way it finds them;
   * empty without it.
   */
  public static List<LivingRef> cleaveTargets(AxeCleaveArc arc, PlayerRef player, LivingRef primary) {
    SunderingCleave cleave = sunderingCleave(player);
    if (cleave == null) {
      return List.of();
    }
    return arc.targets(player, primary, cleave.getConfig().radius, cleave.getHalfArcDegrees(cleave.getActiveLevel(player)),
        cleave.getConfig().maxTargets, cleave.preferenceEnabled(player, AxePreferences.PLAYERS),
        cleave.preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE));
  }

  /** Sundering Cleave's arc radius for the player, or Cleave's default reach without it. */
  public static double cleaveRadius(PlayerRef player) {
    SunderingCleave cleave = sunderingCleave(player);
    return cleave == null ? 3D : cleave.getConfig().radius;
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
