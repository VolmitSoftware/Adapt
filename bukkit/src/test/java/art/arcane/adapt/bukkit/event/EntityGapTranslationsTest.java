package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EntityGapTranslationsTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private GapRefs refs;

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void piglinOutcomeListIsReplaced() {
    Piglin piglin = mock(Piglin.class);
    ItemStack input = mock(ItemStack.class);
    when(input.clone()).thenReturn(input);
    ItemStack original = mock(ItemStack.class);
    ItemStack bonus = mock(ItemStack.class);
    List<ItemStack> outcome = new ArrayList<>(List.of(original));
    org.bukkit.event.entity.PiglinBarterEvent event = new org.bukkit.event.entity.PiglinBarterEvent(piglin, input, outcome);
    bus.register(this, PiglinBarterEvent.class, EventPriority.HIGHEST, core -> core.outcome().add(refs.wrap(bonus, ItemRef.class)));

    EntityGapTranslations.PIGLIN_BARTER.bridge(event, core -> bus.post(core, EventPriority.HIGHEST));

    assertThat(event.getOutcome()).containsExactly(original, bonus);
  }

  @Test
  void spawnTranslationSkipsProjectilesAndMapsReasons() {
    Zombie zombie = mock(Zombie.class);
    World world = mock(World.class);
    when(zombie.getLocation()).thenReturn(new Location(world, 1, 2, 3));
    org.bukkit.event.entity.CreatureSpawnEvent spawn = new org.bukkit.event.entity.CreatureSpawnEvent(zombie,
        org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.SPAWNER);
    org.bukkit.event.entity.ProjectileLaunchEvent launch = new org.bukkit.event.entity.ProjectileLaunchEvent(mock(Arrow.class));
    AtomicReference<CreatureSpawnEvent> seen = new AtomicReference<>();
    bus.register(this, CreatureSpawnEvent.class, EventPriority.MONITOR, seen::set);

    assertThat(EntityGapTranslations.SPAWN.target(launch)).isNull();
    assertThat(EntityGapTranslations.SPAWN.target(spawn)).isEqualTo(CreatureSpawnEvent.class);
    EntityGapTranslations.SPAWN.bridge(spawn, core -> bus.post(core, EventPriority.MONITOR));
    assertThat(seen.get().reason()).isEqualTo(CreatureSpawnEvent.Reason.SPAWNER);
    assertThat(seen.get().location().y()).isEqualTo(2.0D);
  }
  @Test
  void aConvertedMobsSpawnNamesTheMobItCameFrom() {
    World world = mock(World.class);
    Zombie zombie = mock(Zombie.class);
    when(zombie.getUniqueId()).thenReturn(UUID.randomUUID());
    Drowned drowned = mock(Drowned.class);
    when(drowned.getUniqueId()).thenReturn(UUID.randomUUID());
    when(drowned.getLocation()).thenReturn(new Location(world, 1, 2, 3));
    Zombie unrelated = mock(Zombie.class);
    when(unrelated.getUniqueId()).thenReturn(UUID.randomUUID());
    when(unrelated.getLocation()).thenReturn(new Location(world, 1, 2, 3));
    AtomicReference<CreatureSpawnEvent> seen = new AtomicReference<>();
    bus.register(this, CreatureSpawnEvent.class, EventPriority.MONITOR, seen::set);

    new MobConversions().on(new org.bukkit.event.entity.EntityTransformEvent(zombie, List.of(drowned),
        org.bukkit.event.entity.EntityTransformEvent.TransformReason.DROWNED));
    EntityGapTranslations.SPAWN.bridge(new org.bukkit.event.entity.CreatureSpawnEvent(drowned,
        org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.DROWNED), core -> bus.post(core, EventPriority.MONITOR));
    assertThat(seen.get().source()).isSameAs(refs.wrap(zombie, EntityRef.class));

    EntityGapTranslations.SPAWN.bridge(new org.bukkit.event.entity.CreatureSpawnEvent(unrelated,
        org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.NATURAL), core -> bus.post(core, EventPriority.MONITOR));
    assertThat(seen.get().source()).isNull();
  }
}
