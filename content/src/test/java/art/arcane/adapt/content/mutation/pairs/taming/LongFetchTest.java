package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Hunter, second ability: wolves fetch far kill drops. */
class LongFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHunter.class, "hunter", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aWolfRunsOutForAFarKillsDrop() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    PetMob deer = pets.animal("cow", 14.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 14.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("beef")));

    pets.bench.adapt.post(new EntityDeathEvent(deer, pets.player, pets.player, pets.player, DamageCause.PROJECTILE, List.of(), 0));
    pets.bench.advance(3);

    assertThat(wolf.pathedTo()).isEqualTo(spot);
  }

  @Test
  void aWolfOnAFarTripStopsFollowingYouUntilItIsBack() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    PetMob deer = pets.animal("cow", 20.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 20.5D, 61D, 0.5D);
    FakeItemEntity drop = pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond")));
    Id follow = Id.minecraft("follow_owner");

    pets.bench.adapt.post(new EntityDeathEvent(deer, pets.player, pets.player, pets.player, DamageCause.PROJECTILE, List.of(), 0));
    pets.bench.advance(3);
    assertThat(wolf.goals().has(follow)).isFalse();
    wolf.stopPathing();
    pets.bench.advance(6);
    assertThat(wolf.pathedTo()).isEqualTo(spot);

    wolf.moveTo(spot);
    pets.bench.advance(6);
    wolf.moveTo(new Loc(pets.bench.world, 1.5D, 61D, 0.5D));
    pets.bench.advance(6);

    assertThat(drop.isValid()).isFalse();
    assertThat(wolf.goals().has(follow)).isTrue();
  }

  @Test
  void aWolfThatUnloadsWhileCarryingDropsTheStackWhenItLoadsAgain() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    PetMob deer = pets.animal("cow", 20.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 20.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond")));
    pets.bench.adapt.post(new EntityDeathEvent(deer, pets.player, pets.player, pets.player, DamageCause.PROJECTILE, List.of(), 0));
    pets.bench.advance(3);
    wolf.moveTo(spot);
    pets.bench.advance(6);
    assertThat(diamonds()).isZero();

    pets.bench.adapt.post(new ChunkEntitiesEvent(pets.bench.world, new ChunkPos(1, 0), ChunkEntitiesEvent.Phase.UNLOAD, List.of(wolf)));
    wolf.remove();
    pets.bench.advance(12);
    assertThat(diamonds()).isZero();

    wolf.setValid(true);
    pets.bench.world.add(wolf);
    pets.bench.adapt.post(new ChunkEntitiesEvent(pets.bench.world, new ChunkPos(1, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(wolf)));
    pets.bench.advance(2);

    assertThat(diamonds()).isEqualTo(1);
  }

  private long diamonds() {
    return pets.bench.world.items().stream().filter((FakeItemEntity item) -> item.item().type().equals(Id.minecraft("diamond"))).count();
  }

  @Test
  void aCloseKillIsLeftToFetch() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    PetMob deer = pets.animal("cow", 5.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 5.5D, 61D, 0.5D), FakeItem.of("beef")));

    pets.bench.adapt.post(new EntityDeathEvent(deer, pets.player, pets.player, pets.player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    pets.bench.advance(3);

    assertThat(wolf.pathedTo()).isNull();
  }
}
