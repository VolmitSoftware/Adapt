package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Excavation, first ability: Earth Clap stores dug Earth and hurls it at the cone. */
class EarthClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    cues.close();
    moves.close();
    bench.close();
  }

  private EarthClap learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "excavation", AbilitySlot.FIRST, EarthClap.class);
  }

  private BlockRef natural(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    return bench.world.blockAt(x, y, z);
  }

  private int earth() {
    return EarthStore.get(bench.player);
  }

  private List<FakeLiving> crowd(int size) {
    List<FakeLiving> found = new ArrayList<>();
    for (int i = 0; i < size; i++) {
      found.add(MutationKit.zombie(bench.world, 0.1D * i, SignatureBench.Y, 3D + 0.2D * i));
    }
    return found;
  }

  @Test
  void aNaturalSoftBlockDugStoresOneEarth() {
    learn(1);

    bench.breakBlock(natural(5, SignatureBench.Y - 1, 5, "dirt"));
    bench.breakBlock(natural(6, SignatureBench.Y - 1, 5, "sand"));

    assertThat(earth()).isEqualTo(2);
  }

  @Test
  void placedBlocksStoneAndFarmedGroundStoreNothing() {
    learn(1);

    bench.breakBlock(moves.place(5, SignatureBench.Y - 1, 5, "dirt"));
    bench.breakBlock(natural(6, SignatureBench.Y - 1, 5, "stone"));

    assertThat(earth()).isZero();
  }

  @Test
  void aToolThatIsNotAShovelStoresNothing() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));

    bench.breakBlock(natural(5, SignatureBench.Y - 1, 5, "dirt"));

    assertThat(earth()).isZero();
  }

  @Test
  void theStoreStopsAtTheLevelCap() {
    learn(1);
    EarthStore.add(bench.player, 63, 64);

    bench.breakBlock(natural(5, SignatureBench.Y - 1, 5, "dirt"));
    bench.breakBlock(natural(6, SignatureBench.Y - 1, 5, "dirt"));

    assertThat(earth()).isEqualTo(64);
  }

  @Test
  void aClapSpendsSixEarthAndHitsForSixAtTheFirstLevel() {
    learn(1);
    EarthStore.add(bench.player, 40, 64);

    moves.clap();

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(earth()).isEqualTo(34);
    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(40);
    assertThat(cues.sent("earth_clap")).isTrue();
  }

  @Test
  void theTopLevelHitsForTenAndReachesTenCreatures() {
    learn(3);
    EarthStore.add(bench.player, 100, 128);
    List<FakeLiving> others = crowd(12);

    moves.clap();

    int hit = 0;
    for (FakeLiving other : others) {
      if (other.damageTaken() > 0D) {
        assertThat(other.damageTaken()).isCloseTo(10D, within(1.0E-9D));
        hit++;
      }
    }
    assertThat(hit + (zombie.damageTaken() > 0D ? 1 : 0)).isEqualTo(10);
  }

  @Test
  void theFirstLevelHitsSixCreaturesAtMost() {
    learn(1);
    EarthStore.add(bench.player, 40, 64);
    List<FakeLiving> others = crowd(9);

    moves.clap();

    long hit = others.stream().filter((FakeLiving other) -> other.damageTaken() > 0D).count()
        + (zombie.damageTaken() > 0D ? 1 : 0);
    assertThat(hit).isEqualTo(6);
  }

  @Test
  void eachCreatureTakesOneFullHit() {
    learn(2);
    EarthStore.add(bench.player, 40, 96);

    moves.clap();

    assertThat(zombie.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aClapWorksOnStoneAndBreaksNoBlocks() {
    learn(3);
    EarthStore.add(bench.player, 40, 128);
    BlockRef stone = natural(0, SignatureBench.Y - 1, 0, "stone");

    moves.clap();

    assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    assertThat(stone.type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.count(Id.minecraft("dirt"))).isZero();
  }

  @Test
  void withUnderSixEarthTheClapDoesNothing() {
    learn(3);
    EarthStore.add(bench.player, 5, 128);

    moves.clap();

    assertThat(zombie.damageTaken()).isZero();
    assertThat(earth()).isEqualTo(5);
  }

  @Test
  void aSecondClapWaitsForTheCooldown() {
    EarthClap clap = learn(1);
    EarthStore.add(bench.player, 40, 64);

    moves.clap();
    moves.clap();

    assertThat(bench.ready(clap)).isFalse();
    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void yourOwnPetIsNotHit() {
    learn(1);
    EarthStore.add(bench.player, 40, 64);
    zombie.setTameOwner(bench.player.uuid());

    moves.clap();

    assertThat(zombie.damageTaken()).isZero();
    assertThat(earth()).isEqualTo(40);
  }
}
