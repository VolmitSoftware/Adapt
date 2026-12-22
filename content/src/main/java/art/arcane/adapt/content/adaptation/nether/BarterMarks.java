package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Marks the bonus stacks a barter ability added once the piglin throws them and they land. The piglin throws the whole
 * outcome in one tick, so the spawns that match an added stack are gathered and resolved a tick later; a bonus copied
 * from an outcome stack cannot be told from its twin, so the last matching spawn is the one marked.
 */
public final class BarterMarks {
  static final int MAX_OPEN = 8;
  public static final int MAX_MARKS = 2;
  static final long WINDOW_MILLIS = 2000L;
  static final double REACH = 2.5D;
  static final int SETTLE_TICKS = 12;
  static final int FOLLOW_TICKS = 20;
  private static final Deque<Pending> OPEN = new ArrayDeque<>();
  static LongSupplier clock = System::currentTimeMillis;

  private BarterMarks() {
  }

  /** One stack to mark: the cue args read from the landed item, and the plain look drawn at it. */
  public record Mark(ItemRef stack, Function<ItemEntityRef, FxArgs> args, Consumer<FxEmitter> fallback) {
  }

  /** Waits for the piglin to throw the first {@link #MAX_MARKS} of {@code marks}. */
  public static void expect(ContentComponent owner, EntityRef piglin, PlayerRef broker, Id cue, List<Mark> marks) {
    if (marks.isEmpty()) {
      return;
    }
    Pending pending = new Pending(owner, piglin.location(), broker, cue,
        List.copyOf(marks.subList(0, Math.min(MAX_MARKS, marks.size()))), clock.getAsLong() + WINDOW_MILLIS);
    synchronized (OPEN) {
      while (OPEN.size() >= MAX_OPEN) {
        OPEN.removeFirst();
      }
      OPEN.addLast(pending);
    }
  }

  /** Called from each owner's own item spawn handler; only that owner's barters are matched. */
  public static void spawned(ContentComponent owner, ItemSpawnEvent e) {
    if (e.isCancelled()) {
      return;
    }
    long now = clock.getAsLong();
    ItemEntityRef item = e.item();
    ItemRef stack = item.item();
    List<Pending> due = new ArrayList<>();
    synchronized (OPEN) {
      OPEN.removeIf((Pending p) -> p.deadline < now);
      for (Pending pending : OPEN) {
        if (pending.owner != owner || !(e.location().distance(pending.at) <= REACH)) {
          continue;
        }
        int mark = pending.match(stack);
        if (mark < 0) {
          continue;
        }
        pending.candidates[mark] = item;
        if (!pending.scheduled) {
          pending.scheduled = true;
          due.add(pending);
        }
      }
    }
    for (Pending pending : due) {
      AdaptApi.scheduler().runAt(pending.at, () -> resolve(pending), 1L);
    }
  }

  /** Forgets every open barter. */
  public static void clear() {
    synchronized (OPEN) {
      OPEN.clear();
    }
  }

  static int open() {
    synchronized (OPEN) {
      return OPEN.size();
    }
  }

  private static void resolve(Pending pending) {
    synchronized (OPEN) {
      OPEN.remove(pending);
    }
    List<ItemEntityRef> marked = new ArrayList<>();
    for (int i = 0; i < pending.marks.size(); i++) {
      ItemEntityRef item = pending.candidates[i];
      if (item != null && !marked.contains(item)) {
        marked.add(item);
        settle(pending, item, pending.marks.get(i));
      }
    }
  }

  private static void settle(Pending pending, ItemEntityRef item, Mark mark) {
    AtomicReference<FxTimeline> timeline = new AtomicReference<>();
    boolean[] sent = {false};
    FxTimeline follow = FxTimeline.follow(pending.owner, item, FxKind.AESTHETIC, pending.broker)
        .duration(FOLLOW_TICKS)
        .frame((FxEmitter fx, int tick, double progress) -> {
          if (sent[0] || !item.isValid() || (!item.isOnGround() && tick < SETTLE_TICKS)) {
            return;
          }
          sent[0] = true;
          Fx.cue(pending.owner, item, new FxCue(pending.cue, mark.args().apply(item)), FxPriority.TRANSITION,
              FxKind.AESTHETIC, pending.broker, mark.fallback());
          FxTimeline self = timeline.get();
          if (self != null) {
            self.cancel();
          }
        });
    timeline.set(follow);
    follow.start();
  }

  private static final class Pending {
    private final ContentComponent owner;
    private final Loc at;
    private final PlayerRef broker;
    private final Id cue;
    private final List<Mark> marks;
    private final long deadline;
    private final ItemEntityRef[] candidates;
    private boolean scheduled;

    private Pending(ContentComponent owner, Loc at, PlayerRef broker, Id cue, List<Mark> marks, long deadline) {
      this.owner = owner;
      this.at = at;
      this.broker = broker;
      this.cue = cue;
      this.marks = marks;
      this.deadline = deadline;
      this.candidates = new ItemEntityRef[marks.size()];
    }

    /** The mark whose stack equals {@code stack} in type and amount, preferring one not yet seen; -1 when none. */
    private int match(ItemRef stack) {
      int found = -1;
      for (int i = 0; i < marks.size(); i++) {
        ItemRef wanted = marks.get(i).stack();
        if (wanted.type().equals(stack.type()) && wanted.amount() == stack.amount()) {
          if (candidates[i] == null) {
            return i;
          }
          if (found < 0) {
            found = i;
          }
        }
      }
      return found;
    }
  }
}
