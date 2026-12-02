package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.engine.ComponentRegistrar;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.util.common.scheduling.Tasks;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PlayerStateRegistry {
  private static final Queue<WeakReference<Map<UUID, ?>>> MAPS = new ConcurrentLinkedQueue<>();
  private static final ReferenceQueue<Map<UUID, ?>> COLLECTED_MAPS = new ReferenceQueue<>();
  private static final Queue<WeakReference<PlayerCooldowns>> COOLDOWNS = new ConcurrentLinkedQueue<>();
  private static final ReferenceQueue<PlayerCooldowns> COLLECTED_COOLDOWNS = new ReferenceQueue<>();
  private static final AtomicBoolean LISTENER_REGISTERED = new AtomicBoolean(false);
  private static volatile ComponentRegistrar listenerRegistrar;
  private static volatile QuitListener quitListener;

  private PlayerStateRegistry() {
  }

  public static <V> Map<UUID, V> newPlayerMap() {
    ensureListener();
    ConcurrentHashMap<UUID, V> map = new ConcurrentHashMap<>();
    pruneCollectedMaps();
    MAPS.add(new WeakReference<>(map, COLLECTED_MAPS));
    return map;
  }

  /** Cooldowns that outlast the player's quit while they still run, so a relog does not reset them. */
  public static Cooldowns newCooldowns() {
    return track(new PlayerCooldowns(new ConcurrentHashMap<>(), null));
  }

  /** Cooldowns whose {@link Cooldowns#mark(UUID, long)} shows {@code owner}'s cooldown on the client HUD. */
  public static Cooldowns newCooldowns(Adaptation<?> owner) {
    return track(new PlayerCooldowns(new ConcurrentHashMap<>(), Objects.requireNonNull(owner, "owner")));
  }

  private static PlayerCooldowns track(PlayerCooldowns cooldowns) {
    ensureListener();
    pruneCollectedMaps();
    COOLDOWNS.add(new WeakReference<>(cooldowns, COLLECTED_COOLDOWNS));
    return cooldowns;
  }

  public static void start() {
    ensureListener();
  }

  public static synchronized void reset() {
    pruneCollectedMaps();
    for (WeakReference<Map<UUID, ?>> reference : MAPS) {
      Map<UUID, ?> map = reference.get();
      if (map != null) {
        map.clear();
      }
    }
    for (WeakReference<PlayerCooldowns> reference : COOLDOWNS) {
      PlayerCooldowns cooldowns = reference.get();
      if (cooldowns != null) {
        cooldowns.forgetAll();
      }
    }
    AbilityGlyphs.forgetAll();
    ComponentRegistrar registrar = listenerRegistrar;
    QuitListener listener = quitListener;
    if (registrar != null && listener != null) {
      registrar.unregister(listener);
    }
    listenerRegistrar = null;
    quitListener = null;
    LISTENER_REGISTERED.set(false);
  }

  private static synchronized void ensureListener() {
    if (!LISTENER_REGISTERED.compareAndSet(false, true)) {
      return;
    }

    AdaptCore core = AdaptCore.current();
    if (core == null) {
      LISTENER_REGISTERED.set(false);
      return;
    }

    QuitListener listener = new QuitListener();
    ComponentRegistrar registrar = core.getRegistrar();
    listenerRegistrar = registrar;
    quitListener = listener;
    registrar.register(listener);
  }

  /** Removes the player's state; cooldowns only lose the entries that are over, theirs and everyone else's. */
  public static void clearPlayer(UUID id) {
    pruneCollectedMaps();
    for (WeakReference<Map<UUID, ?>> reference : MAPS) {
      Map<UUID, ?> map = reference.get();
      if (map != null) {
        map.remove(id);
      }
    }
    for (WeakReference<PlayerCooldowns> reference : COOLDOWNS) {
      PlayerCooldowns cooldowns = reference.get();
      if (cooldowns != null) {
        cooldowns.forgetExpired();
      }
    }
    AbilityGlyphs.forgetExpired();
  }

  private static void pruneCollectedMaps() {
    Reference<? extends Map<UUID, ?>> reference;
    while ((reference = COLLECTED_MAPS.poll()) != null) {
      MAPS.remove(reference);
    }
    Reference<? extends PlayerCooldowns> cooldowns;
    while ((cooldowns = COLLECTED_COOLDOWNS.poll()) != null) {
      COOLDOWNS.remove(cooldowns);
    }
  }

  public static final class QuitListener {
    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerQuitEvent e) {
      UUID playerId = e.player().uuid();
      Tasks.s(() -> {
        AdaptCore core = AdaptCore.current();
        AdaptServer server = core == null ? null : core.getAdaptServer();
        AdaptPlayer current = server == null ? null : server.getOnlineAdaptPlayer(playerId);
        if (current == null || !current.isRuntimeReady()) {
          clearPlayer(playerId);
        }
      }, 1);
    }
  }
}
