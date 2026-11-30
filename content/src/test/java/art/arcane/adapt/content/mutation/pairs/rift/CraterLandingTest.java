package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Excavation, first ability: Crater Landing blows out soft ground and hurls clods at mobs. */
class CraterLandingTest {
  private static final int GROUND_Y = SignatureBench.Y - 1;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillExcavation.class));
    for (int x = 38; x <= 42; x++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(x, GROUND_Y, z, "dirt");
      }
    }
    zombie = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 4D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlOnDirtBlowsOutTheBlockUnderYouAndHurlsTwoClods() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "excavation", AbilitySlot.FIRST, CraterLanding.class)).isNotNull();

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.world.blockAt(40, GROUND_Y, 0).type().isAir()).isTrue();
    assertThat(bench.world.blockAt(41, GROUND_Y, 0).type()).isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBlowsOutAThreeWideHollowAndThrowsSixClods() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    for (int x = 39; x <= 41; x++) {
      for (int z = -1; z <= 1; z++) {
        assertThat(bench.world.blockAt(x, GROUND_Y, z).type().isAir()).isTrue();
      }
    }
    assertThat(bench.world.blockAt(42, GROUND_Y, 0).type()).isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isCloseTo(18D, within(1.0E-9D));
  }

  @Test
  void stoneOrABlinkLeavesTheGroundWhole() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(40, GROUND_Y, 0, "stone");
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.world.blockAt(41, GROUND_Y, 0).type()).as("stone").isEqualTo(DIRT);

    bench.world.set(40, GROUND_Y, 0, "dirt");
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.world.blockAt(40, GROUND_Y, 0).type()).as("blink").isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isZero();
  }
}
