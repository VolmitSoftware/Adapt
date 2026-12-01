package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * What the Axes abilities read from the adaptations they build on: parent levels on a mutated line, thrown axes and
 * their recovery stamps, Sundering Cleave's stacks and arc, and Bark Hide stacks.
 */
public final class AxesKit {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final String RECOVERY_PREFIX = "throwing_axe_recovery_";
  private static final Id SUNDER_KEY = Id.of("adapt", "upgraded-axes-sundering-cleave");
  private static final String BARK_SLOT = "bark";
  private static final double BARK_POINTS = 4D;

  private AxesKit() {
  }

  /** Whether {@code projectile} is an axe a player threw with Throwing Axe or Worldsplitter. */
  public static boolean isThrownAxe(@Nullable EntityRef projectile) {
    if (!(projectile instanceof ProjectileRef ball) || !SNOWBALL.equals(ball.type()) || ball.data().has(AxeThrow.FLUNG_KEY)) {
      return false;
    }
    ItemRef look = ball.item();
    return look != null && !look.isEmpty() && ItemKinds.isAxe(look) && ball.shooter() instanceof PlayerRef;
  }

  /** The player who threw {@code projectile}, when it is a thrown axe. */
  public static @Nullable PlayerRef thrower(@Nullable EntityRef projectile) {
    return isThrownAxe(projectile) && ((ProjectileRef) projectile).shooter() instanceof PlayerRef player ? player : null;
  }

  /** The axe a player threw this moment, flying from their eyes, or null. */
  public static @Nullable ProjectileRef justThrown(PlayerRef player) {
    Loc eye = player.eyeLocation();
    for (EntityRef entity : player.world().entitiesIn(Box.around(eye.position(), 2D, 2D, 2D), AxesKit::isThrownAxe)) {
      ProjectileRef ball = (ProjectileRef) entity;
      if (ball.ticksLived() <= 1 && player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    return null;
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

  /** Hands the axe stamped under {@code key} to the player; false when it was already handed back. */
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
   * Ends {@code share} of what is left of the player's Worldsplitter throw cooldown, which is what lets them throw
   * again, and of the axe's cooldown bar.
   */
  public static void cutThrowCooldown(PlayerRef player, Id axe, double share) {
    Worldsplitter splitter = PairAbility.owned(Worldsplitter.ID, Worldsplitter.class);
    if (splitter != null && splitter.isEnabled()) {
      splitter.throwing.cutCooldown(player, axe, share);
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
    return parent == null || !parent.isEnabled() ? 0
        : Mutations.level(parent, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player));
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
    if (absorptionCeiling(player)) {
      AdaptAttributeService.get().applyTimed(player, bark.getId().toString(), BARK_SLOT, Attributes.MAX_ABSORPTION,
          AxeBarkHide.absorptionPoints(left), AttributeOperation.ADD_VALUE, (int) graceLeft);
    }
    player.setAbsorption(Math.min(player.absorption(), AxeBarkHide.absorptionPoints(left)));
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
    if (absorptionCeiling(player)) {
      AdaptAttributeService.get().applyTimed(player, bark.getId().toString(), BARK_SLOT, Attributes.MAX_ABSORPTION, points,
          AttributeOperation.ADD_VALUE, grace);
    }
    if (next > current) {
      player.setAbsorption(Math.max(player.absorption(), points));
    }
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

  /** The share of a hit Sundering Cleave deals to each side target, or 0 without it. */
  public static double cleaveShare(PlayerRef player) {
    SunderingCleave cleave = sunderingCleave(player);
    return cleave == null ? 0D : cleave.getDamageShare(cleave.getActiveLevel(player));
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
