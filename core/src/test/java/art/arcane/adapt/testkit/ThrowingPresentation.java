package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Presentation sinks (fly-ins, marks, HUD widgets, the client link, a player's own sounds and lines) that throw from
 * every call, for proving a failed cue never stops the gameplay around it. {@link TestAdapt#close()} removes them with the other ports.
 */
public final class ThrowingPresentation {
  private ThrowingPresentation() {
  }

  /** Installs each of {@code ports} as an implementation that throws the returned failure from every call. */
  public static RuntimeException install(Class<?>... ports) {
    RuntimeException failure = new IllegalStateException("presentation sink failed");
    for (Class<?> port : ports) {
      install(port, failure);
    }
    return failure;
  }

  /** Makes every action bar, title and sound sent straight to {@code player} throw the returned failure. */
  public static RuntimeException on(FakePlayer player) {
    RuntimeException failure = new IllegalStateException("presentation on " + player.name() + " failed");
    player.failPresentation(failure);
    return failure;
  }

  private static <T> void install(Class<T> port, RuntimeException failure) {
    AdaptPorts.install(port, port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port},
        (Object proxy, Method method, Object[] args) -> {
          throw failure;
        })));
  }
}
