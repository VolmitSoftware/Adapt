package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Rift, second ability: fetched drops go to your ender chest. */
class VoidFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRift.class, "rift", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aFetchedDropLandsInYourEnderChest() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond")));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    trip(wolf, spot);

    assertThat(pets.player.enderChest().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void aStackOverTheMinutesAllowanceStays() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 6.5D, 61D, 0.5D), FakeItem.of("cobblestone").copyWithAmount(20)));

    pets.handler(VoidFetch.class).onTick();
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
