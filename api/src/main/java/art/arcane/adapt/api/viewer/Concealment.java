package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.ViewerHost;
import org.jetbrains.annotations.ApiStatus;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether an effect drawn on an entity would reveal it to a viewer. The engine applies it to entity-anchored cues,
 * attached cues, layers, glints and marks; call it yourself for anything else you show on a source that may hide.
 * Abilities can also {@link #hide} a player for a while.
 */
@ApiStatus.Experimental
public final class Concealment {
  /** The stealth veil effect. */
  public static final Id VEIL = Id.adapt("veil");
  /** How far from a hidden player mobs lose it as their target. */
  public static final double TARGETER_RANGE = 48D;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Map<UUID, Hiding> HIDDEN = new ConcurrentHashMap<>();

  private Concealment() {
  }

  /** Invisible, under invisibility or the veil, hidden by an ability, or a spectator: hidden from every viewer but itself. */
  public static boolean concealed(EntityRef source) {
    if (source instanceof LivingRef living && (living.isInvisible() || living.hasEffect(INVISIBILITY)
        || living.hasEffect(VEIL))) {
      return true;
    }
    if (source instanceof PlayerRef player && HIDDEN.containsKey(player.uuid())) {
      return true;
    }
    return source instanceof PlayerRef player && player.gameMode() == GameMode.SPECTATOR;
  }

  /** {@link #hiddenFrom(PlayerRef, EntityRef, ViewerHost)} on the running core's viewer host. */
  public static boolean hiddenFrom(PlayerRef viewer, EntityRef source) {
    return hiddenFrom(viewer, source, AdaptApi.platform().viewers());
  }

  /** Whether {@code source} is hidden from {@code viewer}: {@link #concealed} or vanished for them. Never from itself. */
  public static boolean hiddenFrom(PlayerRef viewer, EntityRef source, ViewerHost host) {
    if (viewer == null || source == null || viewer.uuid().equals(source.uuid())) {
      return false;
    }
    return concealed(source) || !host.canSee(viewer, source);
  }

  /**
   * Hides {@code player} from every other player for {@code ticks}, drops it as the target of mobs within
   * {@link #TARGETER_RANGE} and keeps mobs from taking it as a target until then. Each owner holds its own window; a
   * second hide by the same owner keeps the later end. The player shows again when every window ends, or at once on
   * quit, death and Adapt stop. Needs {@link #register} and a running core.
   */
  public static void hide(PlayerRef player, int ticks, Adaptation<?> owner) {
    if (ticks <= 0) {
      return;
    }
    long until = AdaptApi.clock().tick() + ticks;
    Hiding hiding = HIDDEN.computeIfAbsent(player.uuid(), (UUID id) -> new Hiding(player));
    synchronized (hiding) {
      hiding.windows.merge(owner.getId(), until, Math::max);
    }
    ViewerHost host = AdaptApi.platform().viewers();
    for (PlayerRef viewer : AdaptApi.platform().host().onlinePlayers()) {
      hiding.hideFrom(viewer, host);
    }
    dropTargeters(player);
    AdaptApi.scheduler().runEntity(player, () -> expire(player.uuid()), ticks);
  }

  /** Ends {@code owner}'s hide window on {@code player}; it shows again once no other window holds it. */
  public static void reveal(PlayerRef player, Adaptation<?> owner) {
    Hiding hiding = HIDDEN.get(player.uuid());
    if (hiding == null) {
      return;
    }
    boolean empty;
    synchronized (hiding) {
      hiding.windows.remove(owner.getId());
      empty = hiding.windows.isEmpty();
    }
    if (empty) {
      show(player.uuid());
    }
  }

  /** Subscribes the listeners {@link #hide} needs: joiners, quits, deaths, mob targets and Adapt stop. */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
  }

  private static void expire(UUID player) {
    Hiding hiding = HIDDEN.get(player);
    if (hiding == null) {
      return;
    }
    long now = AdaptApi.clock().tick();
    boolean empty;
    synchronized (hiding) {
      hiding.windows.values().removeIf((Long until) -> until <= now);
      empty = hiding.windows.isEmpty();
    }
    if (empty) {
      show(player);
    }
  }

  private static void show(UUID player) {
    Hiding hiding = HIDDEN.remove(player);
    if (hiding == null) {
      return;
    }
    ViewerHost host = AdaptApi.platform().viewers();
    Set<UUID> viewers;
    synchronized (hiding) {
      viewers = Set.copyOf(hiding.hiddenFrom);
      hiding.hiddenFrom.clear();
    }
    for (UUID id : viewers) {
      PlayerRef viewer = AdaptApi.platform().host().player(id);
      if (viewer != null && viewer.isOnline()) {
        host.showEntity(viewer, hiding.player);
      }
    }
  }

  private static void dropTargeters(PlayerRef player) {
    for (EntityRef entity : player.world().entitiesIn(Box.around(player.location().position(), TARGETER_RANGE,
        TARGETER_RANGE, TARGETER_RANGE), (EntityRef candidate) -> targets(candidate, player.uuid()))) {
      MobRef mob = (MobRef) entity;
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (targets(mob, player.uuid())) {
          mob.setTarget(null);
        }
      });
    }
  }

  private static boolean targets(EntityRef entity, UUID player) {
    return entity instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player);
  }

  private static final class Hiding {
    private final PlayerRef player;
    private final Map<Id, Long> windows = new HashMap<>();
    /** Viewers this hide took the player from; players who could not see it already are left alone on reveal. */
    private final Set<UUID> hiddenFrom = new HashSet<>();

    private Hiding(PlayerRef player) {
      this.player = player;
    }

    private void hideFrom(PlayerRef viewer, ViewerHost host) {
      if (viewer.uuid().equals(player.uuid())) {
        return;
      }
      synchronized (this) {
        if (hiddenFrom.contains(viewer.uuid()) || !host.canSee(viewer, player)) {
          return;
        }
        hiddenFrom.add(viewer.uuid());
      }
      host.hideEntity(viewer, player);
    }
  }

  /** Keeps a hide whole: hides from joiners, ends on quit, death and stop, and vetoes mob targets on hidden players. */
  public static final class Watch {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerJoinEvent e) {
      ViewerHost host = AdaptApi.platform().viewers();
      for (Hiding hiding : List.copyOf(HIDDEN.values())) {
        hiding.hideFrom(e.player(), host);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerQuitEvent e) {
      UUID quitter = e.player().uuid();
      show(quitter);
      for (Hiding hiding : List.copyOf(HIDDEN.values())) {
        synchronized (hiding) {
          hiding.hiddenFrom.remove(quitter);
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerDeathEvent e) {
      show(e.player().uuid());
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(EntityTargetEvent e) {
      if (e.target() instanceof PlayerRef player && HIDDEN.containsKey(player.uuid())) {
        e.setCancelled(true);
      }
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      for (UUID player : List.copyOf(HIDDEN.keySet())) {
        show(player);
      }
    }
  }
}
