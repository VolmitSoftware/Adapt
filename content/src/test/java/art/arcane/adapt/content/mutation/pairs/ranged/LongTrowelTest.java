package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Architect, second ability: Long Trowel carries a Builder's Wand layer to the face an arrow strikes. */
class LongTrowelTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int GROUND = SignatureBench.Y - 1;
  private static final int MID = GROUND + 4;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    archery = new Archery(bench);
    wall(10);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShotOnAFacePlacesTheWandLayerThere() {
    learn(1);
    FakeProjectile arrow = shoot(10, false);
    bench.advance(20);

    for (int x = -1; x <= 1; x++) {
      for (int y = MID - 1; y <= MID + 1; y++) {
        assertThat(bench.world.blockAt(x, y, 9).type()).isEqualTo(STONE);
      }
    }
    assertThat(layer(9)).isEqualTo(9);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(55);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void theSecondLevelCoversSixteenBlocks() {
    learn(2);
    shoot(10, false);
    bench.advance(20);

    assertThat(layer(9)).isEqualTo(16);
  }

  @Test
  void theTopLevelCoversTwentyFiveBlocks() {
    learn(3);
    shoot(10, false);
    bench.advance(20);

    assertThat(layer(9)).isEqualTo(25);
  }

  @Test
  void aHitOutOfRangePlacesNothing() {
    learn(1);
    wall(40);
    shoot(40, false);
    bench.advance(20);

    assertThat(layer(39)).isZero();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(64);
  }

  @Test
  void aDeniedFacePlacesNothingAndSpendsNothing() {
    learn(1);
    Protector claim = Claims.refusingPlace((Loc at) -> at.blockZ() == 9);
    AdaptApi.protection().register(claim);
    try {
      shoot(10, false);
      bench.advance(20);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(layer(9)).isZero();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(64);
    assertThat(bench.ready(bench.handler("ranged", "architect", AbilitySlot.SECOND, LongTrowel.class))).isTrue();
  }

  @Test
  void aSneakingShotDoesNotTriggerIt() {
    learn(3);
    shoot(10, true);
    bench.advance(20);

    assertThat(layer(9)).isZero();
  }

  @Test
  void theCooldownHoldsTheNextShot() {
    learn(1);
    shoot(10, false);
    bench.advance(2);
    wall(20);
    shoot(20, false);
    bench.advance(10);

    assertThat(layer(19)).isZero();
    assertThat(bench.ready(bench.handler("ranged", "architect", AbilitySlot.SECOND, LongTrowel.class))).isFalse();
  }

  private void learn(int level) {
    bench.ability("ranged", "architect", AbilitySlot.SECOND, level);
  }

  private void wall(int z) {
    for (int x = -4; x <= 4; x++) {
      for (int y = GROUND; y <= GROUND + 8; y++) {
        bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
      }
    }
  }

  private int layer(int z) {
    int count = 0;
    for (int x = -4; x <= 4; x++) {
      for (int y = GROUND; y <= GROUND + 8; y++) {
        count += bench.world.blockAt(x, y, z).type().equals(STONE) ? 1 : 0;
      }
    }
    return count;
  }

  private FakeProjectile shoot(int z, boolean sneaking) {
    bench.player.setSneaking(sneaking);
    FakeProjectile arrow = archery.loose();
    archery.hitBlock(arrow, new BlockPos(0, MID, z), BlockFace.NORTH);
    return arrow;
  }
}
