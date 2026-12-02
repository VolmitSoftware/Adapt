package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.input.BindingPort;

/**
 * Shield raises timed on a modded client: the right click reaches the server a trip after the client raised the
 * shield, so parry windows gain {@link #LATENCY_SLACK_MILLIS} there.
 */
public final class GuardRaise {
  public static final long LATENCY_SLACK_MILLIS = 150L;

  private GuardRaise() {
  }

  /** The extra parry window for the raise to reach the server; 0 where raises are timed by the server. */
  public static long slack() {
    return BindingPort.current().available() ? LATENCY_SLACK_MILLIS : 0L;
  }
}
