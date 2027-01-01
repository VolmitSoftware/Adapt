package art.arcane.adapt.engine.world;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/**
 * While one Folia region logs a player in or changes what they learned, others read and change the learner index.
 * Each test plays one such order back on one thread.
 */
class AdaptServerLearnerListTest {
  private static final String LEAD = "chronos";
  private static final String PARTNER = "seaborne";
  private static final AbilitySlot ABILITY = AbilitySlot.SECOND;
  private static final String LEARNED_INDEX = "playersByLearnedAdaptation";
  private static final String GRANT_INDEX = "playersByGrant";

  @TempDir
  Path data;

  private final Map<String, List<AdaptPlayer>> readDuringLogin = new HashMap<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private AdaptServer server;
  private FakePlayer player;
  private FakePlayer other;
  private String learned;
  private String granted;
  private long revisionDuringLogin;
  private boolean reading;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.host().join(spy(new FakePlayer("Joiner", new Loc(platform.world(), 0.5D, 61D, 0.5D))));
    other = platform.player("Other", 4.5D, 61D, 0.5D);
    // Logging in reads the position, which is where these tests look at the lists.
    doAnswer((InvocationOnMock call) -> {
      readLists();
      return call.callRealMethod();
    }).when(player).location();
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillSeaborne.class));
    server = adapt.core().getAdaptServer();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anEmptyListReadDuringTheLoginIsReplacedAfterIt() {
    learn(player);
    adapt.post(new PlayerQuitEvent(player));

    AdaptPlayer joined = joinWhileRead();

    assertReadDuringLogin();
    assertListed(joined);
  }

  @Test
  void aListOfTheOtherLearnersReadDuringTheLoginIsReplacedAfterIt() {
    AdaptPlayer present = learn(other);
    learn(player);
    adapt.post(new PlayerQuitEvent(player));

    AdaptPlayer joined = joinWhileRead();

    assertReadDuringLogin(present);
    assertListed(present, joined);
  }

  @Test
  void anEmptyListReadWhileAReadySessionJoinsAgainIsReplacedAfterIt() {
    AdaptPlayer session = learn(player);

    assertThat(joinWhileRead()).isSameAs(session);

    assertReadDuringLogin();
    assertListed(session);
  }

  @Test
  void aListOfTheOtherLearnersReadWhileAReadySessionJoinsAgainIsReplacedAfterIt() {
    AdaptPlayer present = learn(other);
    AdaptPlayer session = learn(player);

    assertThat(joinWhileRead()).isSameAs(session);

    assertReadDuringLogin(present);
    assertListed(present, session);
  }

  @Test
  void aPlayerWhoLearnsAsTheLastLearnerQuitsStaysIndexed() {
    learn(other);
    AdaptPlayer learner = adapt.join(player);
    MutationKit kit = mutate(learner);
    quitDuringNextChange(LEARNED_INDEX, learned);

    kit.learn(LEAD, PARTNER, ABILITY, 1);

    assertOnlyLearner(learner, learned);
  }

  @Test
  void aPlayerWhoIsGrantedASignatureAsItsLastHolderQuitsStaysIndexed() {
    learn(other);
    AdaptPlayer learner = adapt.join(player);
    MutationKit kit = mutate(learner);
    quitDuringNextChange(GRANT_INDEX, granted);

    kit.learn(LEAD, PARTNER, ABILITY, 1);

    assertOnlyLearner(learner, granted);
  }

  @Test
  void aPlayerWhoLogsInAsTheLastLearnerQuitsStaysIndexed() {
    learn(other);
    learn(player);
    adapt.post(new PlayerQuitEvent(player));
    quitDuringNextChange(LEARNED_INDEX, learned);

    AdaptPlayer joined = adapt.join(player);

    assertOnlyLearner(joined, learned);
  }

  private MutationKit mutate(AdaptPlayer profile) {
    MutationKit kit = new MutationKit(adapt, profile);
    kit.mutate(LEAD, PARTNER);
    MutationAdaptation ability = kit.adaptation(LEAD, PARTNER, ABILITY);
    learned = ability.getId().toString();
    granted = ability.getSignature().getId().toString();
    return kit;
  }

  private AdaptPlayer learn(FakePlayer learner) {
    AdaptPlayer profile = adapt.join(learner);
    mutate(profile).learn(LEAD, PARTNER, ABILITY, 1);
    return profile;
  }

  private AdaptPlayer joinWhileRead() {
    reading = true;
    try {
      return adapt.join(player);
    } finally {
      reading = false;
    }
  }

  /** Reads both lists while the player is indexed but still hidden. */
  private void readLists() {
    if (!reading || server.isPlayerRuntimeAvailable(player.uuid()) || !server.hasOnlineLearner(player.uuid(), granted)) {
      return;
    }
    readDuringLogin.put(learned, server.getLearnedAdaptPlayerSnapshot(learned));
    readDuringLogin.put(granted, server.getLearnedAdaptPlayerSnapshot(granted));
    revisionDuringLogin = server.getLearnerIndexRevision();
  }

  private void assertReadDuringLogin(AdaptPlayer... expected) {
    assertThat(readDuringLogin).containsOnlyKeys(learned, granted);
    assertThat(readDuringLogin.get(learned)).containsExactlyInAnyOrder(expected);
    assertThat(readDuringLogin.get(granted)).containsExactlyInAnyOrder(expected);
  }

  private void assertListed(AdaptPlayer... expected) {
    assertThat(server.getLearnedAdaptPlayerSnapshot(learned)).containsExactlyInAnyOrder(expected);
    assertThat(server.getLearnedAdaptPlayerSnapshot(granted)).containsExactlyInAnyOrder(expected);
    assertThat(server.getLearnerIndexRevision()).isGreaterThan(revisionDuringLogin);
  }

  private void assertOnlyLearner(AdaptPlayer learner, String name) {
    assertThat(server.isPlayerRuntimeAvailable(other.uuid())).isFalse();
    assertThat(server.hasOnlineLearner(other.uuid(), name)).isFalse();
    assertThat(server.hasOnlineLearner(player.uuid(), name)).isTrue();
    assertThat(server.getLearnedAdaptPlayerSnapshot(name)).containsExactly(learner);
  }

  /** The other player quits right after the next call that looks up or changes who is indexed under {@code name}. */
  @SuppressWarnings("unchecked")
  private void quitDuringNextChange(String index, String name) {
    try {
      Field field = AdaptServer.class.getDeclaredField(index);
      field.setAccessible(true);
      field.set(server, new InterruptedIndex((Map<String, Set<UUID>>) field.get(server), name,
          () -> adapt.post(new PlayerQuitEvent(other))));
    } catch (ReflectiveOperationException failure) {
      throw new AssertionError(failure);
    }
  }

  private static final class InterruptedIndex extends ConcurrentHashMap<String, Set<UUID>> {
    private final String name;
    private transient Runnable next;

    private InterruptedIndex(Map<String, Set<UUID>> current, String name, Runnable next) {
      super(current);
      this.name = name;
      this.next = next;
    }

    @Override
    public Set<UUID> computeIfAbsent(String key, Function<? super String, ? extends Set<UUID>> creation) {
      Set<UUID> playerIds = super.computeIfAbsent(key, creation);
      interrupt(key);
      return playerIds;
    }

    @Override
    public Set<UUID> compute(String key,
                             BiFunction<? super String, ? super Set<UUID>, ? extends Set<UUID>> change) {
      Set<UUID> playerIds = super.compute(key, change);
      interrupt(key);
      return playerIds;
    }

    private void interrupt(String key) {
      Runnable action = next;
      if (action != null && key.equals(name)) {
        next = null;
        action.run();
      }
    }
  }
}
