package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/** Seaborne leading Kinetics, third ability: Gust Trident pushes mobs away from a thrown hit. */
class GustTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void mobsAroundTheTargetArePushedAway() {
    sea.ability(AbilitySlot.THIRD, 1, GustTrident.class);
    FakeLiving target = sea.zombie(3D);
    FakeLiving neighbour = sea.zombie(4.5D);

    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.bench.advance(1);

    assertThat(neighbour.velocity().x()).isPositive();
  }

  @Test
  void theFirstLevelPushesAtMostFourMobs() {
    sea.ability(AbilitySlot.THIRD, 1, GustTrident.class);
    FakeLiving target = sea.zombie(3D);
    List<FakeLiving> crowd = List.of(sea.zombie(3.5D), sea.zombie(3.8D), sea.zombie(4D), sea.zombie(4.2D), sea.zombie(4.6D));

    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.bench.advance(1);

    assertThat(crowd.stream().filter((FakeLiving mob) -> mob.velocity().lengthSquared() > 0D).count()).isEqualTo(4L);
  }

  @Test
  void withoutTheAbilityNobodyMoves() {
    sea.mutateOnly();
    FakeLiving neighbour = sea.zombie(4.5D);

    sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 4D);
    sea.bench.advance(1);

    assertThat(neighbour.velocity().lengthSquared()).isZero();
  }
  @Test
  void theGustRingsAStandingTargetAtTheGroundAndMakesNoShock() {
    sea.ability(AbilitySlot.THIRD, 1, GustTrident.class);
    FakeLiving target = sea.zombie(3D);
    target.setOnGround(true);
    sea.zombie(4.5D);

    try (SeaborneCueSpy spy = new SeaborneCueSpy(); MockedStatic<ShockPort> shock = mockStatic(ShockPort.class)) {
      sea.tridentHit(sea.throwTrident(), target, 4D);
      sea.bench.advance(1);

      SeaborneCueSpy.Sent gust = spy.named("gust_trident").getFirst();
      assertThat(gust.entity()).isSameAs(target);
      assertThat(gust.args().number("radius", 0D)).isEqualTo(3D);
      assertThat(gust.args().flag("grounded")).isTrue();
      assertThat(gust.args().has("plane")).isFalse();
      shock.verifyNoInteractions();
    }
  }

  @Test
  void aSwimmerJustUnderTheSurfaceIsRingedAtTheSurface() {
    FakeLiving swimmer = swimmer(4.5D);

    assertThat(GustTrident.plane(swimmer)).isEqualTo(SignatureBench.Y + 6D);
  }

  @Test
  void aSwimmerFourBlocksAboveTheSeabedIsRingedAtItsOwnHeightNotTheSeabed() {
    FakeLiving swimmer = swimmer(2D);

    assertThat(GustTrident.plane(swimmer)).isEqualTo(SignatureBench.Y + 2D + swimmer.height() * 0.5D);
  }

  /** A zombie swimming {@code rise} blocks above the seabed in water six blocks deep. */
  private FakeLiving swimmer(double rise) {
    for (int y = 0; y < 6; y++) {
      sea.bench.world.set(new BlockPos(3, SignatureBench.Y + y, 0), FakeBlockState.of("water"));
    }
    FakeLiving swimmer = MutationKit.zombie(sea.bench.world, 3.5D, SignatureBench.Y + rise, 0.5D);
    swimmer.setInWater(true);
    return swimmer;
  }

}
