package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.AddonHandle;
import art.arcane.adapt.api.addon.AddonState;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentCatalog;
import art.arcane.adapt.api.content.ContentVeto;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AddonInstalledEvent;
import art.arcane.adapt.api.event.AddonUninstalledEvent;
import art.arcane.adapt.api.event.CatalogChangedEvent;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The catalog's items while addons come, go, install each other and register more on a running core. */
class CatalogItemsTest {
  private static final Id BENCH = Id.of("smithy", "bench");
  private static final Id VICE = Id.of("smithy", "bench/vice");
  private static final Id HAMMER = Id.of("smithy", "hammer");
  private static final CustomItem.Definition<?> CRATE = item(Id.of("smithy", "crate"));
  private static final CustomItem.Definition<?> TONGS = item(Id.of("smithy", "tongs"));
  private static final CustomItem.Definition<?> LAMP = item(Id.of("annex", "lamp"));
  private static final int RIVETS = 200;
  private static final int LOOKUPS = 1_000;
  private static final long BYTES_PER_LOOKUP = 128L;

  @TempDir
  Path data;

  private TestAdapt adapt;
  private ContentCatalog catalog;
  private EventSubscription subscription;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build());
    catalog = AdaptApi.content();
  }

  @AfterEach
  void stop() {
    if (subscription != null) {
      subscription.unsubscribe();
    }
    if (adapt != null) {
      adapt.close();
    }
  }

  @Test
  void itemsFollowInstallRefreshAndUninstall() {
    assertThat(catalog.item(HAMMER)).isEmpty();

    AddonHandle handle = AdaptApi.addons().install(new Smithy());
    CustomItem.Definition<?> first = vice().hammer;
    assertThat(catalog.item(HAMMER)).containsSame(first);
    assertThat(catalog.item(CRATE.id())).containsSame(CRATE);
    assertThat(catalog.items()).containsSubsequence(CRATE, first);

    handle.refresh();
    assertThat(vice().hammer).isNotSameAs(first);
    assertThat(catalog.item(HAMMER)).containsSame(vice().hammer);

    handle.uninstall();
    assertThat(catalog.item(HAMMER)).isEmpty();
    assertThat(catalog.item(CRATE.id())).isEmpty();
  }

  @Test
  void eventListenersSeeTheItemsOfTheMoment() {
    Recorder recorder = new Recorder();
    subscription = AdaptApi.events().subscribe(recorder);

    AdaptApi.addons().install(new Smithy()).uninstall();

    assertThat(recorder.seen).containsSubsequence(
        new Seen("catalog", true, false),
        new Seen("installed", true, true),
        new Seen("catalog", false, false),
        new Seen("uninstalled", false, false));
  }

  @Test
  void anAddonInstalledByACatalogListenerIsListedAtOnce() {
    FollowUp followUp = new FollowUp();
    subscription = AdaptApi.events().subscribe(followUp);

    AdaptApi.addons().install(new Smithy());

    assertThat(adapt.handlerFailures()).isEmpty();
    assertThat(followUp.listed).isTrue();
    assertThat(catalog.item(LAMP.id())).containsSame(LAMP);
    assertThat(catalog.item(CRATE.id())).containsSame(CRATE);
    assertThat(catalog.item(HAMMER)).containsSame(vice().hammer);
  }

  @Test
  void anItemRegisteredAfterActivationIsListed() {
    AdaptApi.addons().install(new Smithy());
    long revision = catalog.revision();
    assertThat(catalog.item(TONGS.id())).isEmpty();

    vice().stock(TONGS);

    assertThat(catalog.item(TONGS.id())).containsSame(TONGS);
    assertThat(catalog.revision()).isEqualTo(revision);
  }

  @Test
  void aVetoedAdaptationTakesItsItemsAlongUntilItReturns() {
    AdaptApi.addons().install(new Smithy());
    AddonHandle annex = AdaptApi.addons().install(new Annex());
    assertThat(catalog.item(HAMMER)).isPresent();

    ContentVeto veto = annex.veto(VICE);
    assertThat(catalog.item(HAMMER)).isEmpty();
    assertThat(catalog.item(CRATE.id())).containsSame(CRATE);

    veto.lift();
    assertThat(catalog.item(HAMMER)).containsSame(vice().hammer);
  }

  @Test
  void aReloadThatFailsToActivateDoesNotKeepTheReplacedContent() {
    AdaptApi.addons().install(new Smithy());
    SkillRegistry registry = registry();
    Vice replaced = vice();
    File config = ComponentHost.of(replaced).getConfigFile();
    assertThat(catalog.item(HAMMER)).containsSame(replaced.hammer);
    assertThat(catalog.adaptation(VICE).orElseThrow()).isSameAs(replaced);

    Bench.failing = catalog;
    try {
      assertThatThrownBy(() -> registry.hotReloadAdaptationConfig(VICE, "enabled = false\n", config))
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("activation failed");
    } finally {
      Bench.failing = null;
    }

    Vice live = (Vice) registry.getAnySkill(BENCH).getAdaptations().getFirst();
    assertThat(live).isNotSameAs(replaced);
    assertThat(catalog.item(HAMMER)).containsSame(live.hammer);
    assertThat(catalog.adaptation(VICE).orElseThrow()).isSameAs(live);
  }

  @Test
  void aStoppedCoreListsNoItems() {
    AdaptApi.addons().install(new Smithy());
    assertThat(catalog.items()).isNotEmpty();

    adapt.close();
    adapt = null;

    assertThat(catalog.items()).isEmpty();
    assertThat(catalog.item(HAMMER)).isEmpty();
  }

  @Test
  void aLookupHoldingTheRegistryLockDoesNotWaitForAnInstall() throws Exception {
    AdaptApi.addons().install(new Smithy());
    SkillRegistry registry = registry();
    CountDownLatch registering = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
      try {
        Future<AddonHandle> install = threads.submit(() -> AdaptApi.addons().install(new Stalled(registering, release)));
        assertThat(registering.await(10L, TimeUnit.SECONDS)).isTrue();

        Future<Boolean> lookup = threads.submit(() -> {
          synchronized (registry) {
            return catalog.item(CRATE.id()).isPresent() && catalog.item(HAMMER).isPresent();
          }
        });

        assertThat(lookup.get(10L, TimeUnit.SECONDS)).isTrue();
        release.countDown();
        assertThat(install.get(10L, TimeUnit.SECONDS).state()).isEqualTo(AddonState.REJECTED);
      } finally {
        release.countDown();
      }
    }
  }

  @Test
  void repeatedLookupsDoNotCopyTheItems() {
    AdaptApi.addons().install(new Smithy());
    com.sun.management.ThreadMXBean threads =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    Id last = rivet(RIVETS - 1);
    countFound(last);
    threads.getCurrentThreadAllocatedBytes();

    long before = threads.getCurrentThreadAllocatedBytes();
    int found = countFound(last);
    long allocated = threads.getCurrentThreadAllocatedBytes() - before;

    assertThat(found).isEqualTo(LOOKUPS);
    assertThat(allocated).isLessThan(LOOKUPS * BYTES_PER_LOOKUP);
  }

  private int countFound(Id id) {
    int found = 0;
    for (int lookup = 0; lookup < LOOKUPS; lookup++) {
      if (catalog.item(id).isPresent()) {
        found++;
      }
    }
    return found;
  }

  private SkillRegistry registry() {
    return adapt.core().getAdaptServer().getSkillRegistry();
  }

  private Vice vice() {
    return (Vice) registry().getAdaptation(VICE);
  }

  private static Id rivet(int index) {
    return Id.of("smithy", "rivet_" + index);
  }

  private static CustomItem.Definition<?> item(Id id) {
    return CustomItem.builder(id, Id.minecraft("paper")).build();
  }

  private record Seen(String event, boolean hammer, boolean crate) {
  }

  public static final class Recorder {
    private final List<Seen> seen = new CopyOnWriteArrayList<>();

    @Handle
    public void on(CatalogChangedEvent event) {
      note("catalog");
    }

    @Handle
    public void on(AddonInstalledEvent event) {
      note("installed");
    }

    @Handle
    public void on(AddonUninstalledEvent event) {
      note("uninstalled");
    }

    private void note(String event) {
      ContentCatalog content = AdaptApi.content();
      seen.add(new Seen(event, content.item(HAMMER).isPresent(), content.item(CRATE.id()).isPresent()));
    }
  }

  public static final class FollowUp {
    private boolean installed;
    private boolean listed;

    @Handle
    public void on(CatalogChangedEvent event) {
      if (installed) {
        return;
      }
      installed = true;
      AdaptApi.addons().install(new Annex());
      listed = AdaptApi.content().item(LAMP.id()).isPresent();
    }
  }

  private static final class Smithy implements AdaptAddon {
    @Override
    public String namespace() {
      return "smithy";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.skill(BENCH, Bench::new);
      registrar.item(CRATE);
    }
  }

  private static final class Annex implements AdaptAddon {
    @Override
    public String namespace() {
      return "annex";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.item(LAMP);
    }
  }

  /** Holds the install open until released, then fails it. */
  private record Stalled(CountDownLatch registering, CountDownLatch release) implements AdaptAddon {
    @Override
    public String namespace() {
      return "stalled";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registering.countDown();
      try {
        release.await();
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
      throw new IllegalStateException("released");
    }
  }

  /**
   * While {@code failing} is set, activation throws, and the enabled check the registry makes between building and
   * placing the skill lets another thread read the catalog first.
   */
  public static final class Bench extends SimpleSkill<SkillConfig> {
    private static volatile ContentCatalog failing;

    public Bench() {
      super(BENCH);
      registerConfiguration(SkillConfig.class);
      registerAdaptation(VICE, Vice::new);
    }

    @Override
    public boolean isEnabled() {
      ContentCatalog read = failing;
      if (read != null) {
        CompletableFuture.runAsync(() -> {
          read.item(HAMMER);
          read.adaptation(VICE);
        }).orTimeout(10L, TimeUnit.SECONDS).join();
      }
      return true;
    }

    @Override
    protected void onRuntimeActivated() {
      if (failing != null) {
        throw new IllegalStateException("activation failed");
      }
    }
  }

  public static final class Vice extends SimpleAdaptation<AdaptationConfig> {
    private final CustomItem.Definition<?> hammer = item(HAMMER);

    public Vice() {
      super(VICE);
      registerConfiguration(AdaptationConfig.class);
      setLocalizationKey("pickaxe.chisel");
      registerItem(hammer);
      for (int index = 0; index < RIVETS; index++) {
        registerItem(item(rivet(index)));
      }
    }

    private void stock(CustomItem.Definition<?> late) {
      registerItem(late);
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }
}
