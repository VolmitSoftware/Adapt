package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Ranged, third ability: pet kills charge piercing arrows. */
class PackVolleyTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRanged.class, "ranged", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsKillMakesTheNextArrowPierceOneMore() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), wolf);

    FakeProjectile first = shoot();
    FakeProjectile second = shoot();

    assertThat(first.pierceLevel()).isEqualTo(1);
    assertThat(second.pierceLevel()).isZero();
  }

  @Test
  void theTopLevelChargesThreeArrows() {
    pets.learn(3);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(pets.handler(PackVolley.class).charges(pets.player)).isEqualTo(3);
  }

  @Test
  void withoutTheAbilityArrowsStayPlain() {
    pets.mutateOnly();
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(shoot().pierceLevel()).isZero();
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 0.5D, 62D, 0.5D)));
    arrow.setShooter(pets.player);
    pets.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    return arrow;
  }
}
