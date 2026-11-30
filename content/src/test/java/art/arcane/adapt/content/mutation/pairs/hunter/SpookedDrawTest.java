package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Ranged, second ability: Spooked Draw speeds and pins the arrow shot after a hit. */
class SpookedDrawTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void theArrowAfterAHitFliesFasterAndPins() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    FakeProjectile arrow = launch();
    HunterMob zombie = hunter.zombie(0.5D, 8.5D);

    hunter.shoot(arrow, zombie, 4D);
    hunter.bench.advance(1);

    assertThat(arrow.velocity().z()).isEqualTo(3D);
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void onlyTheFirstArrowIsOnEdge() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    launch();

    assertThat(launch().velocity().z()).isEqualTo(2D);
  }

  @Test
  void anArrowWithoutAHitFliesAsDrawn() {
    hunter.learn(AbilitySlot.SECOND, 3);

    assertThat(launch().velocity().z()).isEqualTo(2D);
  }

  private FakeProjectile launch() {
    FakeProjectile arrow = hunter.arrow(new Vec3(0D, 0D, 2D));
    hunter.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    return arrow;
  }
}
