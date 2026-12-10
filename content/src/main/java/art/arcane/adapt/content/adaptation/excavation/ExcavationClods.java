package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Every Clod Hurler clod reports its hits here, whether it flies as a registered thrown block or as a flung snowball.
 * A clod pair routes itself under its own key, so a reload replaces its route instead of adding a second one.
 */
public final class ExcavationClods {
  private static final Map<String, Consumer<Strike>> ROUTES = new ConcurrentHashMap<>();

  private ExcavationClods() {
  }

  /** One thrown clod landing on a living target, before Clod Hurler deals its damage. */
  public record Strike(PlayerRef owner, LivingRef target, Id block, Loc impact, Flight flight) {
  }

  /** One clod in the air: the damage its next hit deals, and whether a hit sent it on instead of ending it. */
  public static final class Flight {
    private double damage;
    private int bounces;
    private boolean redirected;
    private boolean unpaid;
    private boolean cooldownCut;
    private @Nullable Course course;

    Flight(double damage) {
      this.damage = damage;
    }

    public double damage() {
      return damage;
    }

    void course(Course turn) {
      this.course = turn;
    }

    /**
     * Deflects the clod off what it just hit toward {@code next}, where its next hit deals {@code nextDamage}. One
     * bounce per throw; false where the clod cannot be redirected.
     */
    public boolean bounce(EntityRef next, double nextDamage) {
      if (bounces > 0 || course == null || !course.redirect(next)) {
        return false;
      }
      bounces++;
      redirected = true;
      damage = nextDamage;
      return true;
    }

    /** A masterwork bounce: like {@link #bounce}, but the hit it leads to pays no XP or stats. */
    boolean bounceUnpaid(EntityRef next, double nextDamage) {
      if (!bounce(next, nextDamage)) {
        return false;
      }
      unpaid = true;
      return true;
    }

    /** Whether hits of this clod after a masterwork bounce go unpaid. */
    boolean unpaid() {
      return unpaid;
    }

    /** True the first time it is asked, so a clod that hits twice still counts once toward a cooldown cut. */
    public boolean claimCooldownCut() {
      if (cooldownCut) {
        return false;
      }
      cooldownCut = true;
      return true;
    }

    boolean takeRedirect() {
      boolean was = redirected;
      redirected = false;
      return was;
    }
  }

  /** How a clod in the air turns toward a new target; false where it cannot. */
  interface Course {
    boolean redirect(EntityRef next);
  }

  public static void route(String key, Consumer<Strike> route) {
    ROUTES.put(key, route);
  }

  static void publish(Strike strike) {
    for (Consumer<Strike> route : ROUTES.values()) {
      route.accept(strike);
    }
  }
}
