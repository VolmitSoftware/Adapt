package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Nether, second ability: wolves wade into lava for your drops. */
class LavaFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillNether.class, "nether", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aWolfWadesInForAnItemInLava() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(item.isInvulnerable()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void aWolfStoppedAtTheShoreWadesOutAndBringsTheItemBack() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    for (int x = 2; x <= 6; x++) {
      pets.bench.world.set(new BlockPos(x, 61, 0), FakeBlockState.of("lava"));
    }
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 4.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(80);

    assertThat(item.isValid()).isFalse();
    assertThat(pets.bench.world.items()).anySatisfy((FakeItemEntity brought) -> {
      assertThat(brought.item().type()).isEqualTo(Id.minecraft("diamond"));
      assertThat(brought.location().distance(pets.player.location())).isLessThan(2.5D);
    });
  }

  @Test
  void anItemOnDryGroundIsLeftToFetch() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }
}
