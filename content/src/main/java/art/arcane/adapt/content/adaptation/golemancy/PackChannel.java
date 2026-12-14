package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

final class PackChannel {
  private static final long STALE_AFTER_MILLIS = 5_000L;
  /** What a channel shows before its statue opens on the golem's thread: nothing, and nothing to wait for. */
  private static final PackShow UNSHOWN = new PackShow() {
    @Override
    public void start() {
    }

    @Override
    public void commit() {
    }

    @Override
    public CompletionStage<Void> sealed() {
      return CompletableFuture.completedFuture(null);
    }

    @Override
    public void abort() {
    }

    @Override
    public void packed(Runnable deliver) {
      deliver.run();
    }

    @Override
    public void failed() {
    }
  };

  private final PlayerRef owner;
  private final GolemHandle handle;
  private final int durationTicks;
  private final int heldSlot;
  private final AtomicBoolean finished = new AtomicBoolean();
  private volatile PackShow show = UNSHOWN;
  private volatile long lastPulseMillis;
  private int elapsedTicks;

  PackChannel(PlayerRef owner, GolemHandle handle, int durationTicks, long startedAtMillis) {
    this.owner = Objects.requireNonNull(owner);
    this.handle = Objects.requireNonNull(handle);
    this.durationTicks = Math.max(1, durationTicks);
    this.heldSlot = owner.inventory().heldSlot();
    this.lastPulseMillis = startedAtMillis;
  }

  PlayerRef owner() {
    return owner;
  }

  GolemHandle handle() {
    return handle;
  }

  MobRef golem() {
    return handle.entity();
  }

  PackShow show() {
    return show;
  }

  void show(PackShow shown) {
    show = Objects.requireNonNull(shown);
  }

  void pulsed(long nowMillis) {
    lastPulseMillis = nowMillis;
  }

  void advance() {
    elapsedTicks = Math.min(durationTicks, elapsedTicks + 1);
  }

  boolean complete() {
    return elapsedTicks >= durationTicks;
  }

  boolean finish() {
    return finished.compareAndSet(false, true);
  }

  boolean isFinished() {
    return finished.get();
  }

  boolean stale(long nowMillis) {
    return nowMillis - lastPulseMillis > STALE_AFTER_MILLIS;
  }

  boolean stillHeld() {
    return owner.inventory().heldSlot() == heldSlot
        && GolemItems.kindOf(owner.inventory().mainHand()).orElse(null) == GolemItemKind.CROOK;
  }

  boolean withinReach(double reach) {
    Loc golemAt = golem().location();
    Loc ownerAt = owner.location();
    return golemAt.sameWorld(ownerAt) && golemAt.distanceSquared(ownerAt) <= reach * reach;
  }
}
