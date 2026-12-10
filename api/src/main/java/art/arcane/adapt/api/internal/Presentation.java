package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The boundary every cue, sound, particle, HUD line and client push crosses: what is only seen or heard runs here, and
 * when it fails the failure is logged under its cue and goes no further, so the gameplay around it always completes.
 * Assertion errors pass through, so tests still fail on a malformed cue.
 */
@ApiStatus.Internal
public final class Presentation {
  private static final long REPORT_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1L);
  private static final Map<String, Reports> REPORTS = new ConcurrentHashMap<>();
  private static final Map<Class<?>, Guarded> PORTS = new ConcurrentHashMap<>();

  private Presentation() {
  }

  /** Runs {@code shown}; a failure is logged under {@code cue}. */
  public static void run(String cue, Runnable shown) {
    try {
      shown.run();
    } catch (RuntimeException | LinkageError failure) {
      failed(cue, failure);
    }
  }

  /** What {@code shown} returns, or {@code fallback} when it fails; a failure is logged under {@code cue}. */
  public static <T> T get(String cue, Supplier<T> shown, T fallback) {
    try {
      return shown.get();
    } catch (RuntimeException | LinkageError failure) {
      failed(cue, failure);
      return fallback;
    }
  }

  /**
   * {@code port} with every call run as {@link #run} does: a failing call reports false, or nothing, as an absent port
   * does. {@code type} must be an interface.
   */
  public static <T> T port(Class<T> type, T port) {
    Guarded guarded = PORTS.get(type);
    if (guarded == null || guarded.port() != port) {
      guarded = new Guarded(port, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
          new PortCalls(type.getSimpleName(), port)));
      PORTS.put(type, guarded);
    }
    return type.cast(guarded.proxy());
  }

  /**
   * Logs {@code failure} under {@code cue}: the first one with its stack trace, then at most one line a minute with how
   * many were not logged since.
   */
  public static void failed(String cue, Throwable failure) {
    Reports reports = REPORTS.computeIfAbsent(cue, (String key) -> new Reports());
    int skipped;
    synchronized (reports) {
      long now = System.nanoTime();
      if (reports.reported && now - reports.nextNanos < 0L) {
        reports.skipped++;
        return;
      }
      reports.reported = true;
      reports.nextNanos = now + REPORT_INTERVAL_NANOS;
      skipped = reports.skipped;
      reports.skipped = 0;
    }
    Engine.log().error("Effect " + cue + " failed and was skipped"
        + (skipped > 0 ? "; it failed " + skipped + " more times since the last report" : ""), failure);
  }

  /** Forgets what was logged, so a new core reports its own first failures. */
  static void forget() {
    REPORTS.clear();
  }

  private record Guarded(Object port, Object proxy) {
  }

  private static final class Reports {
    private boolean reported;
    private long nextNanos;
    private int skipped;
  }

  private record PortCalls(String name, Object port) implements InvocationHandler {
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
      if (method.getDeclaringClass() == Object.class) {
        return switch (method.getName()) {
          case "equals" -> proxy == args[0];
          case "hashCode" -> System.identityHashCode(proxy);
          default -> name;
        };
      }
      try {
        return method.invoke(port, args);
      } catch (InvocationTargetException thrown) {
        Throwable failure = thrown.getCause();
        if (!(failure instanceof RuntimeException) && !(failure instanceof LinkageError)) {
          throw failure;
        }
        failed(cue(method, args), failure);
        Class<?> returns = method.getReturnType();
        return returns.isPrimitive() && returns != void.class ? Array.get(Array.newInstance(returns, 1), 0) : null;
      }
    }

    /** The port call, with the first cue or id it was given. */
    private String cue(Method method, Object[] args) {
      String call = name + "." + method.getName();
      for (Object arg : args == null ? new Object[0] : args) {
        if (arg instanceof FxCue cue) {
          return call + " " + cue.id();
        }
        if (arg instanceof Id id) {
          return call + " " + id;
        }
      }
      return call;
    }
  }
}
