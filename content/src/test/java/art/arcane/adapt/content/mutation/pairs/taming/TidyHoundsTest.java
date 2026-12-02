package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Architect, third ability: wolves fetch your building refunds. */
class TidyHoundsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillArchitect.class, "architect", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aRefundFallingBesideYouIsFetchedBack() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("architect", Skyhook.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 4.5D, 61D, 0.5D);
    FakeItemEntity refund = pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("scaffolding")));
    pets.bench.adapt.post(new ItemSpawnEvent(refund, spot));

    pets.handler(TidyHounds.class).onTick();
    pets.bench.advance(1);
    trip(wolf, spot);

    assertThat(pets.player.inventory().contains(Id.minecraft("scaffolding"), 1)).isTrue();
  }

  @Test
  void aDropThatWasNotARefundStays() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("architect", Skyhook.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 4.5D, 61D, 0.5D), FakeItem.of("scaffolding")));

    pets.handler(TidyHounds.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aStackAnotherPlayerThrowsIsNotClaimed() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("architect", Skyhook.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 4.5D, 61D, 0.5D);
    FakeItemEntity thrown = pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond_block")));
    thrown.setThrower(UUID.randomUUID());
    pets.bench.adapt.post(new ItemSpawnEvent(thrown, spot));

    pets.handler(TidyHounds.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aStackOwnedBySomeoneElseIsNotClaimed() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("architect", Skyhook.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 4.5D, 61D, 0.5D);
    FakeItemEntity dropped = pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond_block")));
    pets.bench.adapt.post(new ItemSpawnEvent(dropped, spot));
    dropped.setOwner(UUID.randomUUID());

    pets.handler(TidyHounds.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  private void trip(PetMob wolf, Loc spot) {
    wolf.moveTo(spot);
    pets.bench.advance(5);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
  }
}
