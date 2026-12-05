package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.invocation.Invocation;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ceremonies on a fake world: parts are hidden by default and never saved, every one is removed when the timeline
 * ends or the player quits, changes world or starts another, and nothing but the ceremony's own displays is touched.
 */
class MasterworkCeremoniesTest {
  private static final Set<String> READS = Set.of("spawnBlockDisplay", "spawnItemDisplay", "players", "isLoaded", "uid",
      "name", "equals", "hashCode", "toString");

  private final List<DisplayRef> displays = new ArrayList<>();
  private final PriorityQueue<Timed> queue = new PriorityQueue<>();
  private WorldRef world;
  private PlayerRef player;
  private AdaptCore core;
  private int now;
  private int order;

  @BeforeEach
  void install() {
    core = TestCores.install();
    ItemOps ops = mock(ItemOps.class);
    when(ops.create(any(Id.class), anyInt())).thenAnswer(call -> {
      ItemRef item = mock(ItemRef.class);
      when(item.copyWithAmount(anyInt())).thenReturn(item);
      return item;
    });
    when(ops.blockState(any(Id.class))).thenReturn(mock(BlockStateRef.class));
    when(core.getPlatform().host().items()).thenReturn(ops);
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.isLoaded()).thenReturn(true);
    player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0D, 64D, 0D, 90F, 0F));
    when(player.world()).thenReturn(world);
    when(player.isOnline()).thenReturn(true);
    when(world.players()).thenReturn(List.of(player));
    when(world.spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any())).thenAnswer(call ->
        spawned(mock(BlockDisplayRef.class), call.<Consumer<BlockDisplayRef>>getArgument(2)));
    when(world.spawnItemDisplay(any(Loc.class), any(ItemRef.class), any())).thenAnswer(call ->
        spawned(mock(ItemDisplayRef.class), call.<Consumer<ItemDisplayRef>>getArgument(2)));
  }

  @AfterEach
  void clear() {
    MasterworkCeremonies.INSTANCE.endAll();
    DisplayRig.closeAll();
    TestCores.clear();
  }

  @Test
  void aCeremonyShowsHiddenUnsavedPartsAndRemovesEveryOneWhenItEnds() throws Exception {
    run(() -> {
      MasterworkCeremonies.INSTANCE.play(skill("tragoul"), player);
      assertThat(MasterworkCeremonies.INSTANCE.running()).isEqualTo(1);
      runUntil(EmblemOrbit.LENGTH + 30);
    });

    assertThat(displays).hasSizeGreaterThanOrEqualTo(EmblemOrbit.PARTS);
    for (DisplayRef display : displays) {
      verify(display).setVisibleByDefault(false);
      verify(display).setPersistent(false);
      verify(display, atLeastOnce()).remove();
    }
    verify(core.getPlatform().viewers(), atLeastOnce()).showEntity(player, displays.get(0));
    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
  }

  @Test
  void everyBuiltInCeremonyPlaysToTheEndAndLeavesNothing() throws Exception {
    for (BuiltinAddon.Entry entry : BuiltinAddon.skills()) {
      displays.clear();
      run(() -> {
        MasterworkCeremonies.INSTANCE.play(skill(entry.id().path()), player);
        runUntil(now + EmblemOrbit.LENGTH + 30);
      });
      assertThat(displays).as(entry.id().toString()).isNotEmpty();
      for (DisplayRef display : displays) {
        verify(display, atLeastOnce()).remove();
      }
    }
    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
  }

  @Test
  void aGroupRingShowsOneIconPerMemberAndRemovesThemWhenItEnds() throws Exception {
    run(() -> {
      MasterworkCeremonies.INSTANCE.group(skill("golemancy"),
          List.of(Id.minecraft("iron_ingot"), Id.minecraft("carved_pumpkin"), Id.minecraft("poppy")), player);
      assertThat(MasterworkCeremonies.INSTANCE.running()).isEqualTo(1);
      runUntil(GroupRing.LENGTH + 30);
    });

    assertThat(displays).hasSize(3);
    for (DisplayRef display : displays) {
      verify(display, atLeastOnce()).remove();
    }
    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
  }

  @Test
  void theGroupRingStartsAndEndsTooSmallToSeeAndRisesPastTheHead() {
    for (int part = 0; part < GroupRing.MOST; part++) {
      assertThat(GroupRing.pose(part, GroupRing.MOST, 0).scale().x()).isLessThan(0.05D);
      assertThat(GroupRing.pose(part, GroupRing.MOST, GroupRing.LENGTH).scale().x()).isLessThan(0.05D);
      assertThat(GroupRing.pose(part, GroupRing.MOST, GroupRing.LENGTH).translation().y()).isGreaterThan(1.8D);
    }
  }

  @Test
  void quittingEndsTheCeremonyAtOnce() throws Exception {
    run(() -> {
      MasterworkCeremonies.INSTANCE.play(skill("chronos"), player);
      runUntil(EmblemOrbit.STRIKE);
      MasterworkCeremonies.INSTANCE.on(new PlayerQuitEvent(player));
    });

    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
    for (DisplayRef display : displays) {
      verify(display).remove();
    }
  }

  @Test
  void changingWorldEndsTheCeremonyAtOnce() throws Exception {
    run(() -> {
      MasterworkCeremonies.INSTANCE.play(skill("nether"), player);
      runUntil(5);
      MasterworkCeremonies.INSTANCE.on(new PlayerChangedWorldEvent(player, world));
    });

    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
    for (DisplayRef display : displays) {
      verify(display).remove();
    }
  }

  @Test
  void aNewCeremonyEndsThePlayersLast() throws Exception {
    List<DisplayRef> first = new ArrayList<>();
    run(() -> {
      MasterworkCeremonies.INSTANCE.play(skill("architect"), player);
      first.addAll(displays);
      runUntil(4);
      MasterworkCeremonies.INSTANCE.play(skill("axes"), player);
    });

    assertThat(MasterworkCeremonies.INSTANCE.running()).isEqualTo(1);
    for (DisplayRef display : first) {
      verify(display).remove();
    }
  }

  @Test
  void theWorldIsOnlyReadAndGivenTheCeremonysOwnDisplays() throws Exception {
    run(() -> {
      for (BuiltinAddon.Entry entry : BuiltinAddon.skills()) {
        MasterworkCeremonies.INSTANCE.play(skill(entry.id().path()), player);
        runUntil(now + EmblemOrbit.LENGTH + 30);
      }
    });

    Set<String> touched = new TreeSet<>();
    for (Invocation invocation : mockingDetails(world).getInvocations()) {
      touched.add(invocation.getMethod().getName());
    }
    assertThat(READS).containsAll(touched);
  }

  @Test
  void withEffectsOffForThePlayerNothingIsSpawned() throws Exception {
    run("[effects]\naestheticParticles = false\n", () -> MasterworkCeremonies.INSTANCE.play(skill("swords"), player));

    assertThat(displays).isEmpty();
    assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
  }

  @Test
  void everySkillHasItsOwnEmblemsAndEachShrinksAwayByTheEnd() {
    Set<List<Id>> seen = new java.util.HashSet<>();
    for (BuiltinAddon.Entry entry : BuiltinAddon.skills()) {
      List<Id> emblems = EmblemOrbit.emblems(entry.id());
      assertThat(emblems).as(entry.id().toString()).hasSizeGreaterThanOrEqualTo(3);
      assertThat(seen.add(emblems)).as(entry.id().toString()).isTrue();
    }
    for (int part = 0; part < EmblemOrbit.PARTS; part++) {
      assertThat(EmblemOrbit.pose(part, 0).scale().x()).isLessThan(0.01D);
      assertThat(EmblemOrbit.pose(part, EmblemOrbit.CROWN).translation().y()).isGreaterThan(2D);
      assertThat(EmblemOrbit.pose(part, EmblemOrbit.LENGTH).scale().x()).isLessThan(0.01D);
    }
  }

  private <T extends DisplayRef> T spawned(T display, Consumer<T> prepare) {
    when(display.isValid()).thenReturn(true);
    when(display.data()).thenReturn(mock(DataHolder.class));
    prepare.accept(display);
    displays.add(display);
    return display;
  }

  private Skill<?> skill(String name) {
    Skill<?> skill = mock(Skill.class);
    when(skill.getId()).thenReturn(Id.adapt(name));
    when(skill.getColor()).thenReturn(Rgb.of(0xAA2222));
    when(skill.areParticlesEnabled()).thenReturn(true);
    when(skill.areSoundsEnabled()).thenReturn(true);
    return skill;
  }

  private void runUntil(int tick) {
    while (!queue.isEmpty() && queue.peek().at() <= tick) {
      Timed next = queue.poll();
      now = next.at();
      next.task().run();
    }
    now = Math.max(now, tick);
  }

  private void run(Runnable body) throws Exception {
    run("", body);
  }

  private void run(String toml, Runnable body) throws Exception {
    AdaptConfig config = TomlCodec.fromToml(toml, AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class), anyInt())).thenAnswer(call -> {
        queue.add(new Timed(now + Math.max(1, call.<Integer>getArgument(2)), order++, call.getArgument(1)));
        return true;
      });
      body.run();
    }
  }

  private record Timed(int at, int order, Runnable task) implements Comparable<Timed> {
    @Override
    public int compareTo(Timed other) {
      return at != other.at ? Integer.compare(at, other.at) : Integer.compare(order, other.order);
    }
  }
}
