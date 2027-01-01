package art.arcane.adapt.platform.event;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AddonEventUnloadTest {
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> {
    throw new AssertionError(error);
  }, () -> 0L);

  /** Loaded a second time by {@link AddonLoader}, so it must not use package-private types. */
  public static final class AddonEvent extends CancellableEvent {
    public AddonEvent() {
    }
  }

  private static final class AddonLoader extends ClassLoader {
    private AddonLoader() {
      super(AddonEventUnloadTest.class.getClassLoader());
    }

    private AdaptEvent event() throws IOException, ReflectiveOperationException {
      String name = AddonEvent.class.getName();
      Class<?> type = findLoadedClass(name);
      if (type == null) {
        try (InputStream stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
          byte[] bytes = stream.readAllBytes();
          type = defineClass(name, bytes, 0, bytes.length);
        }
      }
      return (AdaptEvent) type.getConstructor().newInstance();
    }
  }

  @Test
  void anAddonListeningOnlyToAnotherEventUnloadsAfterPostingItsOwn() throws Exception {
    assertUnloads(postAndUnregister(false));
  }

  @Test
  void anEventPostedAfterTheAddonUnregisteredDoesNotKeepItLoaded() throws Exception {
    List<String> calls = new ArrayList<>();
    bus.register(this, AdaptEvent.class, EventPriority.NORMAL, false, event -> calls.add("posted"));

    assertUnloads(postAndUnregister(true));

    assertThat(calls).containsExactly("posted", "posted");
  }

  @Test
  void addonEventsFollowRegistrationChanges() throws Exception {
    AddonLoader addon = new AddonLoader();
    AdaptEvent event = addon.event();
    assertThat(event.getClass()).isNotEqualTo(AddonEvent.class);
    List<String> calls = new ArrayList<>();
    bus.post(event);
    Subscription every = bus.register(this, AdaptEvent.class, EventPriority.HIGH, false, posted -> calls.add("every"));
    EventListener<AdaptEvent> own = posted -> calls.add("own");
    bus.register(addon, event.getClass(), EventPriority.LOW, false, own);
    bus.register(addon, TestEvents.Plain.class, EventPriority.LOW, false, posted -> calls.add("plain"));

    bus.post(event);
    every.unregister();
    bus.post(event);
    bus.unregisterAll(addon);
    bus.post(event);

    assertThat(calls).containsExactly("own", "every", "own");
    assertThat(bus.hasListeners(event.getClass())).isFalse();
  }

  /** A separate method, so no local of the test still holds the loader. */
  private WeakReference<ClassLoader> postAndUnregister(boolean postAgain) throws Exception {
    AddonLoader addon = new AddonLoader();
    bus.register(addon, TestEvents.Plain.class, EventPriority.NORMAL, false, event -> {
    });
    bus.post(addon.event());
    bus.unregisterAll(addon);
    if (postAgain) {
      bus.post(addon.event());
    }
    return new WeakReference<>(addon);
  }

  private void assertUnloads(WeakReference<ClassLoader> addon) throws InterruptedException {
    for (int i = 0; i < 100 && addon.get() != null; i++) {
      System.gc();
      Thread.sleep(10L);
    }
    assertThat(addon.get()).isNull();
  }
}
