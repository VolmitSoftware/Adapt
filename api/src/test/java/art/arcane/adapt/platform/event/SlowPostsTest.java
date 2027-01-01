package art.arcane.adapt.platform.event;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SlowPostsTest {
  private static final long QUICK = 1_000L;
  private static final long SLOW = 3_000_000L;

  private long now;
  private long slowFor = SLOW;
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> {
    throw new AssertionError(error);
  }, () -> now);

  private final class Handlers {
    @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
    public void quick(TestEvents.Base event) {
      now += QUICK;
    }

    @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
    public void slow(TestEvents.Base event) {
      now += slowFor;
    }

    @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void late(TestEvents.Base event) {
      now += QUICK;
    }
  }

  @Test
  void quickPostsLeaveNoSample() {
    slowFor = QUICK;
    AnnotatedHandlers.register(bus, new Handlers());
    for (int i = 0; i < 100; i++) {
      bus.post(new TestEvents.Base());
    }
    assertThat(samples()).isEmpty();
  }

  @Test
  void aSlowPostNamesTheSlowHandlerOnTheNextPostWithItsObservedTime() {
    AnnotatedHandlers.register(bus, new Handlers());

    bus.post(new TestEvents.Base(), EventPriority.LOW);
    assertThat(samples()).singleElement().satisfies(sample -> {
      assertThat(sample.handler()).isNull();
      assertThat(sample.priority()).isEqualTo(EventPriority.LOW);
      assertThat(sample.nanos()).isEqualTo(SLOW + QUICK);
    });

    bus.post(new TestEvents.Base(), EventPriority.LOW);
    List<SlowPosts.Sample> named = samples().stream().filter(sample -> sample.handler() != null).toList();
    assertThat(named).singleElement().satisfies(sample -> {
      assertThat(sample.handler()).contains("Handlers#slow(Base)");
      assertThat(sample.event()).isEqualTo("Base");
      assertThat(sample.nanos()).isEqualTo(SLOW);
    });
  }

  @Test
  void anEventThatStaysSlowIsTimedForAFewPostsASecond() {
    AnnotatedHandlers.register(bus, new Handlers());
    long end = now + 2L * SlowPosts.REARM_NANOS;
    int posts = 0;
    while (now < end) {
      bus.post(new TestEvents.Base(), EventPriority.LOW);
      posts++;
    }
    long timed = samples().stream().filter(sample -> sample.handler() != null).count();
    assertThat(posts).isGreaterThan(600);
    assertThat(timed).isEqualTo(2L * SlowPosts.TIMED_POSTS);

    bus.slowPosts().clear();
    now += SlowPosts.REARM_NANOS;
    bus.post(new TestEvents.Base(), EventPriority.LOW);
    bus.post(new TestEvents.Base(), EventPriority.LOW);
    assertThat(samples()).filteredOn(sample -> sample.handler() != null).hasSize(1);
  }

  @Test
  void postsOfAnotherPriorityDoNotUseUpTheTimedOnes() {
    AnnotatedHandlers.register(bus, new Handlers());
    bus.post(new TestEvents.Base(), EventPriority.LOW);
    for (int i = 0; i < 10; i++) {
      bus.post(new TestEvents.Base(), EventPriority.HIGH);
    }
    bus.post(new TestEvents.Base(), EventPriority.LOW);

    assertThat(samples()).filteredOn(sample -> sample.handler() != null).singleElement()
        .satisfies(sample -> assertThat(sample.priority()).isEqualTo(EventPriority.LOW));
  }

  @Test
  void aGroupTimesItsOwnHandlers() {
    Object inner = new Object();
    SlowPosts.Group group = (event, timer) -> {
      long started = timer == null ? 0L : timer.start();
      now += SLOW;
      if (timer != null) {
        timer.handled(inner, EventPriority.HIGHEST, started);
      }
    };
    bus.register(this, TestEvents.Base.class, EventPriority.HIGHEST, false, group);
    bus.post(new TestEvents.Base());
    bus.post(new TestEvents.Base());

    assertThat(samples()).extracting(SlowPosts.Sample::handler).contains("java.lang.Object", getClass().getName());
  }

  private List<SlowPosts.Sample> samples() {
    return bus.slowPosts().recent(Integer.MAX_VALUE);
  }
}
