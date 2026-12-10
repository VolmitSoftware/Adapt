package art.arcane.adapt.command;

import static org.mockito.ArgumentMatchers.any;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.internal.HostScheduler;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.tick.Ticked;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.MockedEngine;
import art.arcane.adapt.util.config.ConfigHotload;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.volmlib.util.localization.TextKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommandConfigTest extends AdaptTestBase {
  /** Longer than the watcher's cooldown between two batches, so a second batch is seen too. */
  private static final long WATCH_MILLIS = 4_500L;
  private static final long TICK_MILLIS = 25L;
  /** Reloads that replaced a live config, by component; the first load is not counted. */
  private static final Map<Id, AtomicInteger> RELOADS = new ConcurrentHashMap<>();

  private Field configField;
  private AdaptConfig previousConfig;
  private AdaptConfig.Binding previousBinding;
  private AdaptServer server;
  private CommandSource sender;
  private TestSkill mining;
  private TestSkill fishing;
  private TestAdaptation veinMiner;
  private TestAdaptation autosmelt;
  private TestAdaptation lure;
  private MockedEngine engine;

  @BeforeEach
  void prepareRuntime() throws Exception {
    configField = AdaptConfig.class.getDeclaredField("config");
    configField.setAccessible(true);
    previousConfig = (AdaptConfig) configField.get(null);
    configField.set(null, null);

    engine = new MockedEngine(core);
    mining = engine.skill(() -> new TestSkill("mining"));
    fishing = engine.skill(() -> new TestSkill("fishing"));
    veinMiner = engine.adaptation(mining, () -> new TestAdaptation("mining-vein-miner", false));
    autosmelt = engine.adaptation(mining, () -> new TestAdaptation("mining-autosmelt", false));
    lure = engine.adaptation(fishing, () -> new TestAdaptation("fishing-lure", false));

    server = mock(AdaptServer.class);
    SkillRegistry registry = mock(SkillRegistry.class);
    doReturn(server).when(core).getAdaptServer();
    when(server.getSkillRegistry()).thenReturn(registry);
    when(registry.getAllSkills()).thenAnswer(invocation -> new ArrayList<Skill<?>>(List.of(mining, fishing)));
    when(registry.getAnySkill(any(Id.class))).thenAnswer(invocation -> skill(invocation.getArgument(0).toString()));
    when(registry.hotReloadSkillConfig(any(Id.class))).thenAnswer(invocation -> hotReloadSkill(invocation.getArgument(0)));
    when(registry.hotReloadAdaptationConfig(any(Id.class))).thenAnswer(invocation -> hotReloadAdaptation(invocation.getArgument(0)));
    when(registry.hotReloadSkillConfig(any(Id.class), anyString(), any(File.class))).thenAnswer(invocation ->
        skill(invocation.getArgument(0).toString()) instanceof TestSkill skill
            && ComponentHost.of(skill).reloadConfigSnapshot(invocation.getArgument(1), invocation.getArgument(2), true));
    when(registry.hotReloadAdaptationConfig(any(Id.class), anyString(), any(File.class))).thenAnswer(invocation ->
        adaptation(invocation.getArgument(0)) instanceof SimpleAdaptation<?> adaptation
            && ComponentHost.of(adaptation).reloadConfigSnapshot(invocation.getArgument(1), invocation.getArgument(2), true));

    sender = mock(CommandSource.class);
    CommandContext.touch(sender);
    previousBinding = AdaptEnvironment.configBinding();
  }

  @AfterEach
  void restoreRuntime() throws Exception {
    CommandContext.remove();
    engine.close();
    configField.set(null, previousConfig);
    AdaptEnvironment.bindConfig(previousBinding);
  }

  @Test
  void allArchivesEveryConfigThenRecreatesItWithDefaults() throws IOException {
    customizeEverything();

    reset("all");

    assertThat(archived("adapt.toml")).contains("welcomeMessage = false");
    assertThat(archived("skills/adapt/mining.toml")).contains("reward = 77");
    assertThat(archived("skills/adapt/fishing.toml")).contains("reward = 77");
    assertThat(archived("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 9");
    assertThat(archived("adaptations/adapt/mining-autosmelt.toml")).contains("retainedValue = 9");
    assertThat(archived("adaptations/adapt/fishing-lure.toml")).contains("retainedValue = 9");

    assertThat(live("adapt.toml")).contains("welcomeMessage = true");
    assertThat(live("skills/adapt/mining.toml")).contains("reward = 10");
    assertThat(live("skills/adapt/fishing.toml")).contains("reward = 10");
    assertThat(live("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 3");
    assertThat(live("adaptations/adapt/mining-autosmelt.toml")).contains("retainedValue = 3");
    assertThat(live("adaptations/adapt/fishing-lure.toml")).contains("retainedValue = 3");

    assertThat(AdaptConfig.get().isWelcomeMessage()).isTrue();
    assertThat(mining.getConfig().reward).isEqualTo(10D);
    assertThat(fishing.getConfig().reward).isEqualTo(10D);
    assertThat(veinMiner.getConfig().retainedValue).isEqualTo(3);
    assertThat(autosmelt.getConfig().retainedValue).isEqualTo(3);
    assertThat(lure.getConfig().retainedValue).isEqualTo(3);

    assertThat(messages()).anySatisfy(message -> assertThat(message).contains("Archived 6 config files"));
    assertThat(messages()).anySatisfy(message -> assertThat(message).contains("Reset 6 configs"));
    assertThat(messages()).noneSatisfy(message -> assertThat(message).contains("Failed"));
  }

  @Test
  void allAppliesEachConfigOnceWhileTheWatcherPolls() throws Exception {
    customizeEverything();
    AtomicInteger coreReloads = countCoreReloads();
    PlayerRef op = mock(PlayerRef.class);
    when(op.isOp()).thenReturn(true);
    when(server.getOnlinePlayerSnapshot()).thenReturn(List.of(op));
    Queue<Runnable> serverThread = runOnServerThread();
    ConfigHotload hotload = core.getHotload();
    hotload.start();
    try {
      ArgumentCaptor<Ticked> registered = ArgumentCaptor.forClass(Ticked.class);
      verify(ticker, atLeastOnce()).register(registered.capture());
      TickedObject poll = registered.getAllValues().stream()
          .filter((Ticked ticked) -> ticked.getTickId().equals("config-hotload-service"))
          .map(TickedObject.class::cast)
          .findFirst()
          .orElseThrow();
      RELOADS.clear();

      reset("all");
      serve(poll, serverThread, () -> false, WATCH_MILLIS);

      assertThat(coreReloads).as("adapt.toml applies").hasValue(1);
      Map<Id, Integer> applies = new LinkedHashMap<>();
      for (Id id : List.of(mining.getId(), fishing.getId(), veinMiner.getId(), autosmelt.getId(), lure.getId())) {
        AtomicInteger count = RELOADS.get(id);
        applies.put(id, count == null ? 0 : count.get());
      }
      assertThat(applies).as("config applies").allSatisfy((Id id, Integer count) -> assertThat(count).isOne());
      assertThat(messagesTo(op)).as("operator notices").isEmpty();
      assertThat(AdaptConfig.get().isWelcomeMessage()).isTrue();
      assertThat(mining.getConfig().reward).isEqualTo(10D);
      assertThat(veinMiner.getConfig().retainedValue).isEqualTo(3);

      Files.writeString(file("skills/adapt/mining.toml"), "enabled = true\nreward = 55\n");
      serve(poll, serverThread, () -> mining.getConfig().reward == 55D && !messagesTo(op).isEmpty(), WATCH_MILLIS);
      assertThat(mining.getConfig().reward).as("a later disk edit still hotloads").isEqualTo(55D);
      assertThat(messagesTo(op)).anySatisfy((String message) -> assertThat(message).contains("reward"));
    } finally {
      hotload.stop();
    }
  }

  @Test
  void allNamesTheConfigThatFailedAndStillResetsTheRest() throws IOException {
    TestAdaptation broken = engine.adaptation(mining, () -> new TestAdaptation("mining-broken", true));
    customizeEverything();
    Files.writeString(file("adaptations/adapt/mining-broken.toml"), "enabled = true\nretainedValue = 9\n");
    assertThat(ComponentHost.of(broken).reloadConfigFromDisk(false)).isTrue();

    reset("all");

    assertThat(archived("adaptations/adapt/mining-broken.toml")).contains("retainedValue = 9");
    assertThat(live("adaptations/adapt/mining-broken.toml")).contains("retainedValue = 9");
    assertThat(broken.getConfig().retainedValue).isEqualTo(9);

    assertThat(live("skills/adapt/mining.toml")).contains("reward = 10");
    assertThat(live("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 3");
    assertThat(live("adaptations/adapt/fishing-lure.toml")).contains("retainedValue = 3");
    assertThat(mining.getConfig().reward).isEqualTo(10D);
    assertThat(veinMiner.getConfig().retainedValue).isEqualTo(3);
    assertThat(AdaptConfig.get().isWelcomeMessage()).isTrue();

    assertThat(messages()).anySatisfy(message -> assertThat(message).contains("Archived 7 config files"));
    assertThat(messages()).anySatisfy(message -> assertThat(message).contains("Reset 6 configs"));
    assertThat(messages()).filteredOn(message -> message.contains("Failed"))
        .singleElement()
        .satisfies(message -> assertThat(message).contains("mining-broken"));
  }

  @Test
  void skillResetRecreatesOnlyThatSkillConfigWithDefaults() throws IOException {
    customizeEverything();

    reset("mining");

    assertThat(live("skills/adapt/mining.toml")).contains("reward = 10");
    assertThat(mining.getConfig().reward).isEqualTo(10D);
    assertThat(live("skills/adapt/fishing.toml")).contains("reward = 77");
    assertThat(live("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 9");
    assertThat(veinMiner.getConfig().retainedValue).isEqualTo(9);
    assertThat(messages()).singleElement().satisfies(message -> assertThat(message).contains("Reset config for skill adapt:mining"));
  }

  @Test
  void adaptationResetRecreatesOnlyThatAdaptationConfigWithDefaults() throws IOException {
    customizeEverything();

    reset("mining-vein-miner");

    assertThat(live("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 3");
    assertThat(veinMiner.getConfig().retainedValue).isEqualTo(3);
    assertThat(live("adaptations/adapt/mining-autosmelt.toml")).contains("retainedValue = 9");
    assertThat(autosmelt.getConfig().retainedValue).isEqualTo(9);
    assertThat(live("skills/adapt/mining.toml")).contains("reward = 77");
    assertThat(messages()).singleElement()
        .satisfies(message -> assertThat(message).contains("Reset config for adaptation adapt:mining-vein-miner"));
  }

  @Test
  void resetReportsTheConfigByNameWhenDefaultsCannotBeWritten() throws IOException {
    TestAdaptation broken = engine.adaptation(mining, () -> new TestAdaptation("mining-broken", true));
    Files.createDirectories(file("adaptations/adapt"));
    Files.writeString(file("adaptations/adapt/mining-broken.toml"), "enabled = true\nretainedValue = 9\n");
    assertThat(ComponentHost.of(broken).reloadConfigFromDisk(false)).isTrue();

    reset("mining-broken");

    assertThat(live("adaptations/adapt/mining-broken.toml")).contains("retainedValue = 9");
    assertThat(messages()).singleElement()
        .satisfies(message -> assertThat(message).contains("Failed").contains("mining-broken"));
  }

  @Test
  void aSkillIdResetsThatSkill() throws IOException {
    customizeEverything();

    reset("adapt:fishing");

    assertThat(live("skills/adapt/fishing.toml")).contains("reward = 10");
    assertThat(live("skills/adapt/mining.toml")).contains("reward = 77");
    assertThat(messages()).singleElement().satisfies(message -> assertThat(message).contains("Reset config for skill adapt:fishing"));
  }

  @Test
  void anUnknownTargetIsNamedAndNothingIsReset() throws IOException {
    customizeEverything();

    reset("nothing");

    assertThat(live("skills/adapt/mining.toml")).contains("reward = 77");
    assertThat(live("adaptations/adapt/mining-vein-miner.toml")).contains("retainedValue = 9");
    assertThat(messages()).singleElement().satisfies(message -> assertThat(message).contains("Unknown skill or adaptation: adapt:nothing."));
  }

  private static void reset(String target) {
    new CommandConfig().reset(new AdaptationListingHandler.ConfigTarget(target));
  }

  private void customizeEverything() throws IOException {
    Files.createDirectories(file("skills/adapt"));
    Files.createDirectories(file("adaptations/adapt"));
    Files.writeString(file("adapt.toml"), "welcomeMessage = false\n");
    assertThat(AdaptConfig.get().isWelcomeMessage()).isFalse();
    for (TestSkill skill : List.of(mining, fishing)) {
      Files.writeString(file("skills/adapt/" + skill.getId().path() + ".toml"), "enabled = true\nreward = 77\n");
      assertThat(ComponentHost.of(skill).reloadConfigFromDisk(false)).isTrue();
      assertThat(skill.getConfig().reward).isEqualTo(77D);
    }
    for (TestAdaptation adaptation : List.of(veinMiner, autosmelt, lure)) {
      Files.writeString(file("adaptations/adapt/" + adaptation.getId().path() + ".toml"), "enabled = true\nretainedValue = 9\n");
      assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();
      assertThat(adaptation.getConfig().retainedValue).isEqualTo(9);
    }
  }

  private Path file(String relative) {
    return dataFolder.toPath().resolve(relative);
  }

  private String live(String relative) throws IOException {
    Path path = file(relative);
    assertThat(path).exists();
    return Files.readString(path);
  }

  private String archived(String relative) throws IOException {
    Path archiveRoot = file("config-archive");
    assertThat(archiveRoot).isDirectory();
    try (Stream<Path> archives = Files.list(archiveRoot)) {
      Path archive = archives.findFirst().orElseThrow();
      Path path = archive.resolve(relative);
      assertThat(path).exists();
      return Files.readString(path);
    }
  }

  private List<String> messages() {
    List<String> sent = new ArrayList<>();
    for (Invocation invocation : Mockito.mockingDetails(sender).getInvocations()) {
      String method = invocation.getMethod().getName();
      if (method.equals("sendSection") && invocation.getArguments().length == 1
          && invocation.getArgument(0) instanceof String text) {
        sent.add(text);
      }
    }
    return sent;
  }

  private Skill<?> skill(String name) {
    for (TestSkill skill : List.of(mining, fishing)) {
      if (skill.getId().equals(Id.tryParseAdapt(name))) {
        return skill;
      }
    }
    return null;
  }

  private boolean hotReloadSkill(Id name) {
    if (!(skill(name.toString()) instanceof TestSkill skill) || !ComponentHost.of(skill).validateConfigFromDisk()) {
      return false;
    }
    List<SimpleAdaptation<?>> adaptations = new ArrayList<>();
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (!(adaptation instanceof SimpleAdaptation<?> simple)) {
        continue;
      }
      if (!ComponentHost.of(simple).validateConfigFromDisk()) {
        return false;
      }
      adaptations.add(simple);
    }
    if (!ComponentHost.of(skill).reloadConfigFromDisk(true)) {
      return false;
    }
    for (SimpleAdaptation<?> adaptation : adaptations) {
      if (!ComponentHost.of(adaptation).reloadConfigFromDisk(false)) {
        return false;
      }
    }
    return true;
  }

  private boolean hotReloadAdaptation(Id name) {
    return adaptation(name) instanceof SimpleAdaptation<?> simple
        && ComponentHost.of(simple).validateConfigFromDisk()
        && ComponentHost.of(simple).reloadConfigFromDisk(true);
  }

  private Adaptation<?> adaptation(Id name) {
    for (TestSkill skill : List.of(mining, fishing)) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (adaptation.getId().equals(name)) {
          return adaptation;
        }
      }
    }
    return null;
  }

  private static AtomicInteger countCoreReloads() {
    AtomicInteger reloads = new AtomicInteger();
    AdaptConfig.Binding bound = AdaptEnvironment.configBinding();
    AdaptEnvironment.bindConfig(new AdaptConfig.Binding() {
      @Override
      public String blockName(String configured) {
        return bound.blockName(configured);
      }

      @Override
      public void reloaded() {
        reloads.incrementAndGet();
        bound.reloaded();
      }
    });
    return reloads;
  }

  /** Global and entity tasks queue up for the test thread, which stands in for the server thread. */
  private Queue<Runnable> runOnServerThread() {
    Queue<Runnable> queued = new ConcurrentLinkedQueue<>();
    HostScheduler scheduler = core.getPlatform().scheduler();
    doAnswer(call -> queued.add(call.getArgument(0))).when(scheduler).runGlobal(any(Runnable.class), anyLong());
    doAnswer(call -> queued.add(call.getArgument(0))).when(scheduler).runGlobal(any(Runnable.class));
    doAnswer(call -> queued.add(call.getArgument(1))).when(scheduler)
        .runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any());
    return queued;
  }

  /** Ticks the watcher and runs what it hands the server thread until {@code done} holds or the time is up. */
  private static void serve(TickedObject watcher, Queue<Runnable> serverThread, BooleanSupplier done, long millis)
      throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
    while (!done.getAsBoolean() && System.nanoTime() < deadline) {
      watcher.onTick();
      Runnable task = serverThread.poll();
      while (task != null) {
        task.run();
        task = serverThread.poll();
      }
      Thread.sleep(TICK_MILLIS);
    }
  }

  private static List<String> messagesTo(PlayerRef player) {
    List<String> sent = new ArrayList<>();
    for (Invocation invocation : Mockito.mockingDetails(player).getInvocations()) {
      if (invocation.getMethod().getName().equals("sendMessage")) {
        sent.add(invocation.getArgument(0));
      }
    }
    return sent;
  }

  private static void countReload(Id id, Object previous) {
    if (previous != null) {
      RELOADS.computeIfAbsent(id, (Id ignored) -> new AtomicInteger()).incrementAndGet();
    }
  }

  private static final class TestSkill extends SimpleSkill<TestSkillConfig> {
    private TestSkill(String name) {
      super(Id.adapt(name));
      registerConfiguration(TestSkillConfig.class);
    }

    @Override
    public boolean isEnabled() {
      return getConfig().enabled;
    }

    @Override
    protected void onConfigReload(TestSkillConfig previousConfig, TestSkillConfig newConfig) {
      countReload(getId(), previousConfig);
    }
  }

  public static final class TestSkillConfig extends SkillConfig {
    double reward = 10D;

    public TestSkillConfig() {
    }
  }

  private static final class TestAdaptation extends SimpleAdaptation<TestAdaptationConfig> {
    private final boolean rejectsDefaults;

    private TestAdaptation(String name, boolean rejectsDefaults) {
      super(Id.parseAdapt(name));
      this.rejectsDefaults = rejectsDefaults;
      registerConfiguration(TestAdaptationConfig.class);
    }

    @Override
    protected void normalizeLoadedConfig(TestAdaptationConfig loadedConfig) {
      if (rejectsDefaults && loadedConfig.retainedValue == 3) {
        throw new IllegalStateException("defaults rejected");
      }
    }

    @Override
    protected void onConfigReload(TestAdaptationConfig previousConfig, TestAdaptationConfig newConfig) {
      countReload(getId(), previousConfig);
    }

    @Override
    public void addStats(int level, StatLines element) {
    }
  }

  public static final class TestAdaptationConfig extends AdaptationConfig {
    private int retainedValue = 3;

    public TestAdaptationConfig() {
    }
  }
}
