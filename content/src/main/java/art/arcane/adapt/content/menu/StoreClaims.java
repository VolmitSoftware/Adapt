package art.arcane.adapt.content.menu;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.menu.StorageView;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Holds a store for one viewer from the use that opens it until its view closes. Stores that move their items into a
 * view on open and back on close take a claim first: while it is held, a second use by the same player and a use of the
 * same store by anyone else are refused, so the items are never lifted twice or into two windows at once.
 *
 * <p>A claim that never got a view is let go after {@link #PENDING_TICKS}, and one whose view is no longer open is let
 * go on the next claim, so a lost callback cannot lock a player or a store out.
 */
public final class StoreClaims {
  /** Ticks a claim may wait for its view before it is treated as abandoned. */
  static final long PENDING_TICKS = 100L;

  private static final Map<UUID, Claim> BY_VIEWER = new HashMap<>();
  private static final Map<Object, Claim> BY_STORE = new HashMap<>();

  private StoreClaims() {
  }

  /**
   * Claims {@code store} for {@code viewer}, or null when the viewer already holds a store or another viewer holds
   * this one. {@code store} is any value with equality that names the backing, such as an entity or item id.
   */
  public static @Nullable Claim claim(UUID viewer, Object store) {
    Objects.requireNonNull(viewer, "viewer");
    Objects.requireNonNull(store, "store");
    synchronized (StoreClaims.class) {
      if (held(BY_VIEWER.get(viewer)) || held(BY_STORE.get(store))) {
        return null;
      }
      Claim claim = new Claim(viewer, store, AdaptApi.platform().host().currentTick());
      BY_VIEWER.put(viewer, claim);
      BY_STORE.put(store, claim);
      return claim;
    }
  }

  /** Whether {@code viewer} holds a claim that is still waiting for or showing its view. */
  public static boolean busy(UUID viewer) {
    synchronized (StoreClaims.class) {
      return held(BY_VIEWER.get(viewer));
    }
  }

  private static boolean held(@Nullable Claim claim) {
    if (claim == null) {
      return false;
    }
    if (claim.live()) {
      return true;
    }
    claim.forget();
    return false;
  }

  /** One viewer's hold on one store. Released once, by {@link #release()} or when its view closes. */
  public static final class Claim {
    private final UUID viewer;
    private final Object store;
    private final long claimedAt;
    private @Nullable StorageView view;
    private boolean released;

    private Claim(UUID viewer, Object store, long claimedAt) {
      this.viewer = viewer;
      this.store = store;
      this.claimedAt = claimedAt;
    }

    /** Marks the view that now shows the store; the claim lasts while it stays open. */
    public void shown(StorageView shown) {
      synchronized (StoreClaims.class) {
        view = shown;
      }
    }

    /** Lets the store go. Safe to call more than once, from the close callback and from every failure path. */
    public void release() {
      synchronized (StoreClaims.class) {
        released = true;
        forget();
      }
    }

    /** True until this claim was released. */
    public boolean active() {
      synchronized (StoreClaims.class) {
        return !released;
      }
    }

    private boolean live() {
      if (released) {
        return false;
      }
      if (view == null) {
        return AdaptApi.platform().host().currentTick() - claimedAt < PENDING_TICKS;
      }
      return view.isOpen();
    }

    private void forget() {
      BY_VIEWER.remove(viewer, this);
      BY_STORE.remove(store, this);
    }
  }
}
