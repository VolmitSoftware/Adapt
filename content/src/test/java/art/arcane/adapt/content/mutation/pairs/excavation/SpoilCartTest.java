package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SpoilCartTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillGolemancy.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SpoilCart learn(int level) {
    Ground.setUp(bench, "golemancy", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "golemancy", AbilitySlot.FIRST, SpoilCart.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  private final List<art.arcane.adapt.content.golem.GolemHandle> golems = new ArrayList<>();
  private org.mockito.MockedStatic<art.arcane.adapt.content.golem.GolemancyRuntime> runtime;

  private void golemRuntime() {
    art.arcane.adapt.content.golem.GolemRegistry registry = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemRegistry.class);
    org.mockito.Mockito.when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = org.mockito.Mockito.mockStatic(art.arcane.adapt.content.golem.GolemancyRuntime.class, org.mockito.Mockito.CALLS_REAL_METHODS);
    runtime.when(art.arcane.adapt.content.golem.GolemancyRuntime::registry).thenReturn(java.util.Optional.of(registry));
  }

  @AfterEach
  void closeRuntime() {
    if (runtime != null) {
      runtime.close();
    }
  }

  private DigMob golem(art.arcane.adapt.content.golem.GolemCoreType core, double x, double z,
                       art.arcane.adapt.content.golem.GolemAnchor chest) {
    if (runtime == null) {
      golemRuntime();
    }
    DigMob body = bench.world.add(new DigMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, 61D, z)));
    body.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.ATTACK_DAMAGE, 10D);
    art.arcane.adapt.content.golem.GolemHandle handle = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemHandle.class);
    art.arcane.adapt.content.golem.GolemState state = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemState.class);
    org.mockito.Mockito.when(handle.owner()).thenReturn(bench.player.uuid());
    org.mockito.Mockito.when(handle.entity()).thenReturn(body);
    org.mockito.Mockito.when(handle.state()).thenReturn(state);
    org.mockito.Mockito.when(state.cores()).thenReturn(List.of(core));
    org.mockito.Mockito.when(state.homeChest()).thenReturn(chest);
    golems.add(handle);
    return body;
  }

  @Test
  void nearYourGathererTheSpoilGoesIntoItsHomeChest() {
    learn(1);
    bench.world.set(9, 60, 9, "chest");
    golem(art.arcane.adapt.content.golem.GolemCoreType.GATHERER, 3.5D, 0.5D,
        art.arcane.adapt.content.golem.GolemAnchor.of(bench.world.uid(), 9, 60, 9));

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(bench.world.items()).isEmpty();
    assertThat(bench.world.blockAt(9, 60, 9).container().contains(Id.minecraft("dirt"), 1)).isTrue();
  }

  @Test
  void aHomeChestTheOwnerMayNoLongerOpenTakesNoSpoil() {
    learn(1);
    bench.world.set(9, 60, 9, "chest");
    golem(art.arcane.adapt.content.golem.GolemCoreType.GATHERER, 3.5D, 0.5D,
        art.arcane.adapt.content.golem.GolemAnchor.of(bench.world.uid(), 9, 60, 9));

    try (art.arcane.adapt.content.golem.LockedContainers claim = art.arcane.adapt.content.golem.LockedContainers.register()) {
      Ground.dig(bench, 0, 60, 3, "dirt");
    }

    assertThat(bench.world.blockAt(9, 60, 9).container().contains(Id.minecraft("dirt"), 1)).isFalse();
  }

  @Test
  void farFromTheGathererTheSpoilDropsAsUsual() {
    learn(1);
    bench.world.set(9, 60, 9, "chest");
    golem(art.arcane.adapt.content.golem.GolemCoreType.GATHERER, 30.5D, 0.5D,
        art.arcane.adapt.content.golem.GolemAnchor.of(bench.world.uid(), 9, 60, 9));

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(bench.world.blockAt(9, 60, 9).container().contains(Id.minecraft("dirt"), 1)).isFalse();
  }
}
