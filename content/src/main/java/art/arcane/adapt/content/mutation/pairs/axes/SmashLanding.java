package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.axe.AxeGroundSmash;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

/**
 * The Axe Ground Smash an Axes smash ability brings with it. Mutating Axes hands Ground Smash's code to Worldsplitter,
 * so on a mutated line the crouch landing does nothing by itself; an ability built on it watches the same gesture
 * (crouch in the air, land holding an axe) and smashes with Ground Smash's own numbers and cooldown at the level the
 * player works it at, at least its first.
 */
public final class SmashLanding {
  private final Map<UUID, Boolean> armed = new ConcurrentHashMap<>();
  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();
  private final Adaptation<?> owner;
  private final AxeSmash smasher;
  private Subscription keys = Subscription.NONE;

  public SmashLanding(Adaptation<?> owner) {
    this(owner, (PlayerRef player, List<LivingRef> hits) -> {
    });
  }

  /** {@code onHits} runs on the player's thread with the creatures each smash struck, when there are any. */
  public SmashLanding(Adaptation<?> owner, BiConsumer<PlayerRef, List<LivingRef>> onHits) {
    this.owner = owner;
    smasher = new AxeSmash(owner, onHits);
  }

  /** A smash's reach, damage at its center and edge, push and cooldown. */
  public record Smash(double radius, double damage, double edgeDamage, double force, long cooldownMillis) {
    public Smash wider(double blocks) {
      return new Smash(radius + blocks, damage, edgeDamage, force, cooldownMillis);
    }

    public Smash harder(double extra) {
      return new Smash(radius, damage + extra, edgeDamage + extra, force, cooldownMillis);
    }

    public Smash scaled(double factor) {
      return new Smash(radius, damage * factor, edgeDamage * factor, force, cooldownMillis);
    }
  }

  /** Ground Smash's numbers at the level the player works it at, at least its first; null when it is not registered. */
  public static @Nullable Smash numbers(PlayerRef player) {
    AxeGroundSmash smash = PairAbility.owned(AxeGroundSmash.ID, AxeGroundSmash.class);
    if (smash == null || !smash.isEnabled()) {
      return null;
    }
    double factor = smash.getLevelPercent(Math.max(1, AxesKit.level(player, smash)));
    return new Smash(smash.getRadius(factor), smash.getDamage(factor), smash.getFalloffDamage(factor),
        smash.getForce(factor), smash.getCooldownTime(factor) * 50L);
  }

  /** Arms the smash when a player who has the ability crouches in the air holding an axe. */
  public void sneak(PlayerToggleSneakEvent e, int level) {
    if (!BindingRoute.vanilla(e.player(), AxesDeclarations.Bindings.GROUND_SMASH)) {
      return;
    }
    arm(e.player(), e.isSneaking(), level);
  }

  /** Arms the smash on a press of the Ground Smash key in the air holding an axe, and disarms it on release. */
  public void arm(PlayerRef player, boolean down, int level) {
    if (!down) {
      armed.remove(player.uuid());
    } else if (level > 0 && !player.isOnGround() && ItemKinds.isAxe(player.inventory().mainHand())) {
      armed.put(player.uuid(), Boolean.TRUE);
    }
  }

  /** Whether the player holds the Ground Smash key: its binding where key edges reach the server, else Sneak. */
  public static boolean held(PlayerRef player) {
    return BindingRoute.vanilla(player, AxesDeclarations.Bindings.GROUND_SMASH) ? player.isSneaking() : BindingRoute.down(player, AxesDeclarations.Bindings.GROUND_SMASH);
  }

  /** Starts arming from the Ground Smash binding where key edges reach the server. */
  public synchronized void listen() {
    if (keys != Subscription.NONE) {
      return;
    }
    keys = BindingRoute.hold(owner, AxesDeclarations.Bindings.GROUND_SMASH,
        (PlayerRef player) -> arm(player, true, owner.getActiveLevel(player)), (PlayerRef player) -> arm(player, false, 0));
  }

  /** Stops listening to the binding and forgets every armed player. */
  public synchronized void close() {
    keys.cancel();
    keys = Subscription.NONE;
    armed.clear();
  }

  /** The smash this move lands, starting its cooldown, or null when it lands none. */
  public @Nullable Smash lands(PlayerMoveEvent e, int level) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (!held(player)) {
      armed.remove(id);
      return null;
    }
    if (e.to() == null || !player.isOnGround() || armed.remove(id) == null || level <= 0
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return null;
    }
    Smash smash = numbers(player);
    long now = System.currentTimeMillis();
    Long ready = readyAt.get(id);
    if (smash == null || (ready != null && ready > now)) {
      return null;
    }
    readyAt.put(id, now + smash.cooldownMillis());
    HudStatus.cooldown(player, owner, smash.cooldownMillis());
    return smash;
  }

  /** Smashes at {@code center}: damage and push fall off from the center to the edge. */
  public void smash(PlayerRef player, Loc center, Smash smash) {
    smasher.smash(player, center, smash.radius(), smash.damage(), smash.edgeDamage(), smash.force(),
        owner.preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE));
  }

  /** As {@link #smash(PlayerRef, Loc, Smash)}, with the ripple reshaped by {@code shape}. */
  public void smash(PlayerRef player, Loc center, Smash smash, UnaryOperator<ShockSpec> shape) {
    smasher.smash(player, center, smash.radius(), smash.damage(), smash.edgeDamage(), smash.force(),
        owner.preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE), shape);
  }

  /** Forgets a player who left. */
  public void forget(UUID player) {
    armed.remove(player);
    readyAt.remove(player);
  }
}
