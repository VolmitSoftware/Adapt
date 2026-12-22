package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Per-player damage ramp on one target: stacks climb while the same target is struck within the window. */
public final class HunterRamp {
  private static final int MAX_MARKS = 16;
  private final Map<UUID, State> ramps;

  public HunterRamp(Map<UUID, State> ramps) {
    this.ramps = ramps;
  }

  /** Sweep hits splash onto bystanders; they neither build nor break the ramp on the main target. */
  public static boolean ramps(EntityDamageByEntityEvent e) {
    return e.cause() != DamageCause.ENTITY_SWEEP_ATTACK;
  }

  public static int nextStacks(int previousStacks, boolean sameTarget, boolean withinWindow, int cap, int step) {
    int safeCap = Math.max(1, cap);
    if (!sameTarget || !withinWindow || previousStacks < 1) {
      return 1;
    }
    return Math.min(previousStacks + Math.max(1, step), safeCap);
  }

  public static double damageMultiplier(int stacks, double perStackBonus) {
    return 1.0D + (Math.max(0, stacks - 1) * Math.max(0.0D, perStackBonus));
  }

  /** Draws the focus reticle for {@code player} on {@code target} at {@code stacks}; false where no client draws it. */
  public static boolean reticle(PlayerRef player, EntityRef target, int stacks, int cap, long decayMillis) {
    return HunterFidelity.reticle(player, target, stacks, cap, decayMillis);
  }

  /**
   * Adds {@code stacks} to the player's ramp on {@code target}, switching the ramp to it and restarting its decay, up
   * to the cap. Apex Predator's ramp when held, else Predator Focus's. The new count, 0 without either.
   */
  public static int raise(PlayerRef player, EntityRef target, int stacks) {
    Live live = live(player);
    if (live == null) {
      return 0;
    }
    long now = System.currentTimeMillis();
    int current = live.ramp().stacks(player.uuid(), target.uuid(), live.decayMillis(), now);
    int raised = Math.min(live.cap(), current + Math.max(0, stacks));
    live.ramp().set(player.uuid(), target.uuid(), raised, now);
    reticle(player, target, raised, live.cap(), live.decayMillis());
    return raised;
  }

  /** Raises the ramp on {@code target} to at least {@code atLeastStacks}, capped, and never lowers it; the new count. */
  public static int openAt(PlayerRef player, EntityRef target, int atLeastStacks) {
    Live live = live(player);
    if (live == null) {
      return 0;
    }
    long now = System.currentTimeMillis();
    int current = live.ramp().stacks(player.uuid(), target.uuid(), live.decayMillis(), now);
    int opened = Math.min(live.cap(), Math.max(1, atLeastStacks));
    if (current >= opened) {
      return current;
    }
    live.ramp().set(player.uuid(), target.uuid(), opened, now);
    reticle(player, target, opened, live.cap(), live.decayMillis());
    return opened;
  }

  /** The player's ramp on {@code target} does not decay before {@code untilMillis}. */
  public static void holdDecay(PlayerRef player, UUID target, long untilMillis) {
    Live live = live(player);
    if (live != null) {
      live.ramp().holdDecay(player.uuid(), target, untilMillis);
    }
  }

  /**
   * Stores {@code stacks} that a switch back to {@code target} restores within {@code holdMillis}. A null target is a
   * carry the next hit on a new creature starts from, once.
   */
  public static void remember(PlayerRef player, @Nullable UUID target, int stacks, long holdMillis) {
    Live live = live(player);
    if (live != null) {
      live.ramp().remember(player.uuid(), target, stacks, System.currentTimeMillis() + Math.max(0L, holdMillis));
    }
  }

  /** Whenever the ramp starts on {@code target} before {@code untilMillis} it starts at no less than {@code stacks}. */
  public static void floor(PlayerRef player, UUID target, int stacks, long untilMillis) {
    Live live = live(player);
    if (live != null) {
      live.ramp().floor(player.uuid(), target, stacks, untilMillis);
    }
  }

  /** The ramp the player builds now with its cap and decay: Apex Predator's when held, else Predator Focus's. */
  private static @Nullable Live live(PlayerRef player) {
    Adaptation<?> apexAdaptation = AdaptApi.content().adaptation(ApexPredator.ID).orElse(null);
    if (apexAdaptation instanceof ApexPredator apex && apex.isEnabled()) {
      int level = apex.getActiveLevel(player);
      if (level > 0) {
        return new Live(apex.ramps, apex.getRampCap(level), apex.getDecayMillis());
      }
    }
    Adaptation<?> focusAdaptation = AdaptApi.content().adaptation(HunterPredatorFocus.ID).orElse(null);
    if (focusAdaptation instanceof HunterPredatorFocus focus && focus.isEnabled()) {
      int level = focus.getActiveLevel(player);
      if (level > 0) {
        return new Live(focus.ramps, focus.getRampCap(level), focus.getDecayMillis());
      }
    }
    return null;
  }

  private record Live(HunterRamp ramp, int cap, long decayMillis) {
  }

  /** Records a hit by {@code playerId} on {@code targetId} and returns the stacks it now holds. */
  public int hit(UUID playerId, UUID targetId, int cap, int step, long decayMillis, long now) {
    State state = ramps.computeIfAbsent(playerId, (UUID key) -> new State());
    synchronized (state) {
      boolean sameTarget = targetId.equals(state.target);
      boolean withinWindow = now - state.lastHitAt <= decayMillis || now < state.holdUntil
          || (state.target != null && decayHeld(state, state.target, now));
      if (!sameTarget && withinWindow && state.stacks > 0 && (state.holdSwitch || now < state.holdUntil)) {
        sameTarget = true;
        state.holdUntil = 0L;
      }
      int stacks = nextStacks(state.stacks, sameTarget, withinWindow, cap, step);
      if (!sameTarget || !withinWindow) {
        stacks = Math.min(Math.max(1, cap), Math.max(stacks, entry(state, targetId, now)));
      }
      state.target = targetId;
      state.stacks = stacks;
      state.lastHitAt = now;
      return stacks;
    }
  }

  /** The stacks {@code playerId} holds on {@code targetId}: 0 after a switch or once {@code decayMillis} passed. */
  public int stacks(UUID playerId, UUID targetId, long decayMillis, long now) {
    State state = ramps.get(playerId);
    if (state == null) {
      return 0;
    }
    synchronized (state) {
      return !targetId.equals(state.target)
          || (now - state.lastHitAt > decayMillis && now >= state.holdUntil && !decayHeld(state, targetId, now))
          ? 0 : state.stacks;
    }
  }

  /** Sets the ramp of {@code playerId} to {@code stacks} on {@code targetId}, as if it was hit at {@code now}. */
  public void set(UUID playerId, UUID targetId, int stacks, long now) {
    State state = ramps.computeIfAbsent(playerId, (UUID key) -> new State());
    synchronized (state) {
      state.target = targetId;
      state.stacks = Math.max(0, stacks);
      state.lastHitAt = now;
    }
  }

  /** The target {@code playerId} last struck within {@code withinMillis} of {@code now}, or null. */
  public @Nullable UUID target(UUID playerId, long withinMillis, long now) {
    State state = ramps.get(playerId);
    if (state == null) {
      return null;
    }
    synchronized (state) {
      return now - state.lastHitAt <= withinMillis ? state.target : null;
    }
  }

  /** While {@code hold} is set, a target switch keeps the stacks instead of restarting the ramp. */
  public void holdOnSwitch(UUID player, boolean hold) {
    if (!hold && !ramps.containsKey(player)) {
      return;
    }
    State state = ramps.computeIfAbsent(player, (UUID key) -> new State());
    synchronized (state) {
      state.holdSwitch = hold;
    }
  }

  /** Until {@code untilMillis} the ramp does not lapse, and the first hit on another target keeps its stacks. */
  public void hold(UUID player, long untilMillis) {
    State state = ramps.computeIfAbsent(player, (UUID key) -> new State());
    synchronized (state) {
      state.holdUntil = Math.max(state.holdUntil, untilMillis);
    }
  }

  /** Stacks on {@code target} do not decay before {@code untilMillis}. */
  public void holdDecay(UUID player, UUID target, long untilMillis) {
    State state = ramps.computeIfAbsent(player, (UUID key) -> new State());
    synchronized (state) {
      long now = System.currentTimeMillis();
      prune(state.decayHolds, now);
      state.decayHolds.merge(target, untilMillis, Math::max);
    }
  }

  /** Stacks a restart on {@code target} restores before {@code untilMillis}; a null target carries to the next one. */
  public void remember(UUID player, @Nullable UUID target, int stacks, long untilMillis) {
    State state = ramps.computeIfAbsent(player, (UUID key) -> new State());
    synchronized (state) {
      Mark mark = new Mark(Math.max(0, stacks), untilMillis);
      if (target == null) {
        state.carry = mark;
        return;
      }
      pruneMarks(state.remembered, System.currentTimeMillis());
      state.remembered.put(target, mark);
    }
  }

  /** A restart on {@code target} before {@code untilMillis} starts at no less than {@code stacks}. */
  public void floor(UUID player, UUID target, int stacks, long untilMillis) {
    State state = ramps.computeIfAbsent(player, (UUID key) -> new State());
    synchronized (state) {
      pruneMarks(state.floors, System.currentTimeMillis());
      state.floors.put(target, new Mark(Math.max(0, stacks), untilMillis));
    }
  }

  private static boolean decayHeld(State state, UUID target, long now) {
    Long until = state.decayHolds.get(target);
    return until != null && now < until;
  }

  /** The stacks a ramp restarting on {@code target} may start from: remembered, carried and floored marks. */
  private static int entry(State state, UUID target, long now) {
    int best = 0;
    Mark remembered = state.remembered.remove(target);
    if (remembered != null && now < remembered.until()) {
      best = remembered.stacks();
    }
    Mark carry = state.carry;
    if (carry != null && !target.equals(state.target)) {
      state.carry = null;
      if (now < carry.until()) {
        best = Math.max(best, carry.stacks());
      }
    }
    Mark floor = state.floors.get(target);
    if (floor != null && now < floor.until()) {
      best = Math.max(best, floor.stacks());
    }
    return best;
  }

  private static void prune(Map<UUID, Long> holds, long now) {
    holds.values().removeIf((Long until) -> until <= now);
    trim(holds);
  }

  private static void pruneMarks(Map<UUID, Mark> marks, long now) {
    marks.values().removeIf((Mark mark) -> mark.until() <= now);
    trim(marks);
  }

  private static <V> void trim(Map<UUID, V> map) {
    Iterator<UUID> keys = map.keySet().iterator();
    while (map.size() >= MAX_MARKS && keys.hasNext()) {
      keys.next();
      keys.remove();
    }
  }

  private record Mark(int stacks, long until) {
  }

  public static final class State {
    private UUID target;
    private int stacks;
    private long lastHitAt;
    private boolean holdSwitch;
    private long holdUntil;
    private Mark carry;
    private final Map<UUID, Mark> remembered = new LinkedHashMap<>();
    private final Map<UUID, Mark> floors = new LinkedHashMap<>();
    private final Map<UUID, Long> decayHolds = new LinkedHashMap<>();
  }
}
