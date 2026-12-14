package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public final class GolemTeleport {
  private static volatile @Nullable Show show;

  private GolemTeleport() {
  }

  /** The look of a golem moving toward {@code destination}; it runs {@code jump} with the spot it lands on. */
  @FunctionalInterface
  public interface Show {
    CompletableFuture<Boolean> move(GolemHandle handle, Loc destination, Function<Loc, CompletableFuture<Boolean>> jump);
  }

  public static void show(@Nullable Show next) {
    show = next;
  }

  /** Moves the golem inside its closing statue, which opens again round it at {@code destination}. */
  public static CompletableFuture<Boolean> teleport(GolemHandle handle, Loc destination) {
    Show current = show;
    return current == null ? blink(handle, destination) : current.move(handle, destination, (Loc landing) -> blink(handle, landing));
  }

  /** Moves the golem at once, for a step meant to go unseen. */
  public static CompletableFuture<Boolean> blink(GolemHandle handle, Loc destination) {
    MobRef golem = handle.entity();
    if (crossesWorlds(golem.world(), destination.world())) {
      GolemancyRuntime.reveal().ifPresent(reveal -> reveal.forget(handle));
    }
    return golem.teleport(destination, TeleportCause.PLUGIN, true);
  }

  private static boolean crossesWorlds(WorldRef from, WorldRef to) {
    return from != null && to != null && !from.uid().equals(to.uid());
  }
}
