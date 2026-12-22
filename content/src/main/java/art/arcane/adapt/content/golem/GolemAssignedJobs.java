package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Runs the plans {@link GolemancyRuntime#assignJob} gives to Breaker and Gatherer golems, and reloads them when a golem wakes. */
final class GolemAssignedJobs {
  static final int STEP_TICKS = 5;
  private static final DataKey<String> KIND = DataKey.of(Id.of("adapt", "golem_job_kind"), DataCodecs.STRING);
  private static final DataKey<String> PLAN = DataKey.of(Id.of("adapt", "golem_job_plan"), DataCodecs.STRING);
  private static final Map<Id, Function<String, GolemJob>> KINDS = new ConcurrentHashMap<>();
  private static final Set<UUID> RUNNING = ConcurrentHashMap.newKeySet();

  private GolemAssignedJobs() {
  }

  static Subscription kind(Id kind, Function<String, GolemJob> loader) {
    Id key = Objects.requireNonNull(kind);
    Function<String, GolemJob> registered = Objects.requireNonNull(loader);
    KINDS.put(key, registered);
    return () -> KINDS.remove(key, registered);
  }

  static boolean assign(GolemHandle golem, GolemJob job) {
    MobRef body = golem.entity();
    if (job == null || golem.isRetired() || golem.isDormant() || body == null || !body.isValid() || !KINDS.containsKey(job.kind())
        || !(golem.state().cores().contains(GolemCoreType.BREAKER) || golem.state().cores().contains(GolemCoreType.GATHERER))
        || RUNNING.contains(golem.id())) {
      return false;
    }
    body.data().set(KIND, job.kind().toString());
    body.data().set(PLAN, job.save());
    start(golem, job);
    return true;
  }

  static boolean cancel(GolemHandle golem) {
    boolean was = RUNNING.remove(golem.id());
    forget(golem);
    return was;
  }

  static boolean running(GolemHandle golem) {
    return RUNNING.contains(golem.id());
  }

  /** Picks up the plan saved with a golem that just woke. */
  static void resume(GolemHandle golem) {
    MobRef body = golem.entity();
    if (body == null || !body.isValid() || RUNNING.contains(golem.id())) {
      return;
    }
    String kind = body.data().get(KIND);
    String plan = body.data().get(PLAN);
    Id id = kind == null ? null : Id.tryParse(kind);
    Function<String, GolemJob> loader = id == null ? null : KINDS.get(id);
    if (loader == null || plan == null) {
      return;
    }
    try {
      start(golem, loader.apply(plan));
    } catch (RuntimeException unreadable) {
      AdaptApi.log().error("Dropping the unreadable " + kind + " plan saved on golem " + golem.id() + ".", unreadable);
      forget(golem);
    }
  }

  private static void start(GolemHandle golem, GolemJob job) {
    if (!RUNNING.add(golem.id())) {
      return;
    }
    schedule(golem, job);
  }

  private static void schedule(GolemHandle golem, GolemJob job) {
    Runnable end = () -> RUNNING.remove(golem.id());
    if (!AdaptApi.scheduler().runEntity(golem.entity(), () -> step(golem, job), STEP_TICKS, end)) {
      end.run();
    }
  }

  private static void step(GolemHandle golem, GolemJob job) {
    if (!RUNNING.contains(golem.id())) {
      return;
    }
    MobRef body = golem.entity();
    if (golem.isRetired() || golem.isDormant() || body == null || !body.isValid()) {
      RUNNING.remove(golem.id());
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
    if (owner == null || !owner.isOnline()) {
      RUNNING.remove(golem.id());
      return;
    }
    boolean finished;
    try {
      finished = job.step(golem, owner);
    } catch (RuntimeException failure) {
      AdaptApi.log().error("Golem job " + job.kind() + " failed on golem " + golem.id() + "; the plan is dropped.", failure);
      finished = true;
    }
    if (finished) {
      RUNNING.remove(golem.id());
      forget(golem);
      return;
    }
    try {
      body.data().set(PLAN, job.save());
    } catch (RuntimeException unsaved) {
      AdaptApi.log().error("Golem job " + job.kind() + " could not save its plan on golem " + golem.id() + ".", unsaved);
    }
    schedule(golem, job);
  }

  private static void forget(GolemHandle golem) {
    MobRef body = golem.entity();
    if (body != null && body.isValid()) {
      body.data().remove(KIND);
      body.data().remove(PLAN);
    }
  }
}
