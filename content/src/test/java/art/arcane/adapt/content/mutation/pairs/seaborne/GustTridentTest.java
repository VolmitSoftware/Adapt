package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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
  void theFirstLevelPushesAtMostThreeMobs() {
    sea.ability(AbilitySlot.THIRD, 1, GustTrident.class);
    FakeLiving target = sea.zombie(3D);
    List<FakeLiving> crowd = List.of(sea.zombie(3.5D), sea.zombie(3.8D), sea.zombie(4D), sea.zombie(4.2D));

    sea.tridentHit(sea.throwTrident(), target, 4D);
    sea.bench.advance(1);

    assertThat(crowd.stream().filter((FakeLiving mob) -> mob.velocity().lengthSquared() > 0D).count()).isEqualTo(3L);
  }

  @Test
  void withoutTheAbilityNobodyMoves() {
    sea.mutateOnly();
    FakeLiving neighbour = sea.zombie(4.5D);

    sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 4D);
    sea.bench.advance(1);

    assertThat(neighbour.velocity().lengthSquared()).isZero();
  }
}
