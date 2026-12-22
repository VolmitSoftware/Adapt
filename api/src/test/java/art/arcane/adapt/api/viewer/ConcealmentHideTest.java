package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.TestHost;
import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.EngineBridge;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.permission.PermissionHost;
import art.arcane.adapt.platform.protection.ProtectionHost;
import art.arcane.adapt.platform.recipe.RecipeHost;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class ConcealmentHideTest {
  private final Concealment.Watch watch = new Concealment.Watch();
  private final List<PlayerRef> online = new ArrayList<>();
  private final Set<String> hidden = new HashSet<>();
  private final Set<String> vanished = new HashSet<>();
  private final List<Pending> pending = new ArrayList<>();
  private final List<EntityRef> nearby = new ArrayList<>();
  private final Map<UUID, LivingRef> targets = new HashMap<>();
  private long tick;
  private EngineBridge running;
  private WorldRef world;

  @BeforeEach
  void start() {
    world = TestStubs.stub(WorldRef.class, Map.of("entitiesIn", (Object[] args) -> {
      @SuppressWarnings("unchecked")
      Predicate<EntityRef> filter = (Predicate<EntityRef>) args[1];
      return nearby.stream().filter(filter).toList();
    }));
    running = bridge();
    Engine.start(TestHost.key(), running);
  }

  @AfterEach
  void stop() {
    watch.on(new AdaptStoppingEvent());
    Engine.stop(TestHost.key(), running);
  }

  @Test
  void aHiddenPlayerIsConcealedFromOthersUntilTheWindowEnds() {
    PlayerRef sneak = player("Sneak");
    PlayerRef watcher = player("Watcher");
    Adaptation<?> owner = owner("excavation-stealth:1");

    Concealment.hide(sneak, 40, owner);

    assertThat(Concealment.concealed(sneak)).isTrue();
    assertThat(hidden).containsExactly("Watcher>Sneak");
    assertThat(Concealment.hiddenFrom(watcher, sneak, TestStubs.stub(ViewerHost.class,
        Map.of("canSee", (Object[] args) -> true)))).isTrue();

    advance(39);
    assertThat(Concealment.concealed(sneak)).isTrue();
    advance(1);

    assertThat(Concealment.concealed(sneak)).isFalse();
    assertThat(hidden).isEmpty();
  }

  @Test
  void revealEndsOnlyThatOwnersWindow() {
    PlayerRef sneak = player("Sneak");
    player("Watcher");
    Adaptation<?> first = owner("excavation-stealth:1");
    Adaptation<?> second = owner("excavation-stealth:2");
    Concealment.hide(sneak, 100, first);
    Concealment.hide(sneak, 100, second);

    Concealment.reveal(sneak, first);
    assertThat(Concealment.concealed(sneak)).isTrue();

    Concealment.reveal(sneak, second);
    assertThat(Concealment.concealed(sneak)).isFalse();
    assertThat(hidden).isEmpty();
  }

  @Test
  void quittingRevealsAtOnce() {
    PlayerRef sneak = player("Sneak");
    player("Watcher");
    Concealment.hide(sneak, 100, owner("excavation-stealth:1"));

    watch.on(new PlayerQuitEvent(sneak));

    assertThat(Concealment.concealed(sneak)).isFalse();
    assertThat(hidden).isEmpty();
  }

  @Test
  void aViewerWhoCouldNotSeeThePlayerStaysThatWay() {
    PlayerRef sneak = player("Sneak");
    player("Watcher");
    vanished.add("Watcher>Sneak");
    Concealment.hide(sneak, 20, owner("excavation-stealth:1"));
    advance(20);

    assertThat(vanished).containsExactly("Watcher>Sneak");
    assertThat(hidden).isEmpty();
  }

  @Test
  void aPlayerJoiningMidHideDoesNotSeeIt() {
    PlayerRef sneak = player("Sneak");
    Concealment.hide(sneak, 100, owner("excavation-stealth:1"));
    PlayerRef late = player("Late");

    watch.on(new PlayerJoinEvent(late));

    assertThat(hidden).containsExactly("Late>Sneak");
  }

  @Test
  void mobsLoseTheHiddenPlayerAndCannotTakeItAgain() {
    PlayerRef sneak = player("Sneak");
    MobRef zombie = mob();
    targets.put(zombie.uuid(), sneak);
    nearby.add(zombie);

    Concealment.hide(sneak, 100, owner("excavation-hunter:3"));
    advance(1);

    assertThat(zombie.target()).isNull();
    EntityTargetEvent retarget = new EntityTargetEvent(zombie, sneak, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    watch.on(retarget);
    assertThat(retarget.isCancelled()).isTrue();

    advance(100);
    EntityTargetEvent after = new EntityTargetEvent(zombie, sneak, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    watch.on(after);
    assertThat(after.isCancelled()).isFalse();
  }

  private void advance(int ticks) {
    for (int step = 0; step < ticks; step++) {
      tick++;
      for (Pending task : List.copyOf(pending)) {
        if (task.due <= tick) {
          pending.remove(task);
          task.task.run();
        }
      }
    }
  }

  private PlayerRef player(String name) {
    UUID id = UUID.nameUUIDFromBytes(name.getBytes());
    Map<String, Function<Object[], Object>> answers = new HashMap<>();
    answers.put("uuid", (Object[] args) -> id);
    answers.put("name", (Object[] args) -> name);
    answers.put("isOnline", (Object[] args) -> true);
    answers.put("isInvisible", (Object[] args) -> false);
    answers.put("hasEffect", (Object[] args) -> false);
    answers.put("gameMode", (Object[] args) -> GameMode.SURVIVAL);
    answers.put("world", (Object[] args) -> world);
    answers.put("location", (Object[] args) -> new Loc(world, 0D, 64D, 0D));
    PlayerRef player = TestStubs.stub(PlayerRef.class, answers);
    online.add(player);
    return player;
  }

  private MobRef mob() {
    UUID id = UUID.randomUUID();
    return TestStubs.stub(MobRef.class, Map.of("uuid", (Object[] args) -> id,
        "target", (Object[] args) -> targets.get(id),
        "setTarget", (Object[] args) -> {
          if (args[0] == null) {
            targets.remove(id);
          } else {
            targets.put(id, (LivingRef) args[0]);
          }
          return null;
        }));
  }

  private static Adaptation<?> owner(String path) {
    Id id = Id.adapt(path.replace(':', '_'));
    return TestStubs.stub(Adaptation.class, Map.of("getId", (Object[] args) -> id));
  }

  private static String name(Object player) {
    return ((PlayerRef) player).name();
  }

  private EngineBridge bridge() {
    ViewerHost viewers = TestStubs.stub(ViewerHost.class, Map.of(
        "canSee", (Object[] args) -> !vanished.contains(name(args[0]) + ">" + name(args[1]))
            && !hidden.contains(name(args[0]) + ">" + name(args[1])),
        "hideEntity", (Object[] args) -> hidden.add(name(args[0]) + ">" + name(args[1])),
        "showEntity", (Object[] args) -> hidden.remove(name(args[0]) + ">" + name(args[1]))));
    PlatformHost host = TestStubs.stub(PlatformHost.class, Map.of(
        "onlinePlayers", (Object[] args) -> List.copyOf(online),
        "player", (Object[] args) -> online.stream().filter((PlayerRef p) -> p.uuid().equals(args[0])).findFirst()
            .orElse(null)));
    AdaptScheduler scheduler = TestStubs.stub(AdaptScheduler.class, Map.of(
        "runEntity", (Object[] args) -> pending.add(new Pending(tick + Math.max(1L, (Long) args[2]),
            (Runnable) args[1]))));
    AdaptClock clock = new AdaptClock() {
      @Override
      public long millis() {
        return tick * 50L;
      }

      @Override
      public long tick() {
        return tick;
      }
    };
    AdaptPlatform platform = new AdaptPlatform(host, scheduler, stub(FxHost.class), viewers, stub(MenuHost.class),
        stub(PermissionHost.class), stub(ProtectionHost.class), stub(RecipeHost.class));
    return TestStubs.stub(EngineBridge.class, Map.of(
        "platform", (Object[] args) -> platform,
        "clock", (Object[] args) -> clock));
  }

  private static <T> T stub(Class<T> type) {
    return TestStubs.stub(type, Map.of());
  }

  private record Pending(long due, Runnable task) {
  }
}
