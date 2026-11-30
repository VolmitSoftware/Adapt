package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Herbalism, first ability: Hive Guard sends nearby bees at blocked attackers. */
class HiveGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aBlockedHitSendsABeeThatStings() {
    shield.ability(AbilitySlot.FIRST, 1, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    ShieldMob bee = bee(6.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(1);
    assertThat(bee.velocity().x()).as("pushed toward the attacker at x 0.5").isNegative();
    bee.moveTo(new Loc(shield.bench.world, 1.5D, 62D, 3.5D));
    shield.bench.advance(20);

    assertThat(attacker.damageTaken()).isCloseTo(2D, within(0.001D));
    assertThat(attacker.hasEffect(POISON)).isTrue();
    assertThat(bee.isDead()).isFalse();
  }

  @Test
  void theTopLevelSendsThreeBees() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int index = 0; index < 4; index++) {
      bee(1.5D, 3D + (index * 0.2D));
    }

    shield.blocked(attacker, 3D);
    shield.bench.advance(21);

    assertThat(attacker.damageTaken()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void withoutBeesNothingStings() {
    shield.ability(AbilitySlot.FIRST, 3, HiveGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(21);

    assertThat(attacker.damageTaken()).isZero();
  }

  private ShieldMob bee(double x, double z) {
    ShieldMob bee = shield.bench.world.add(new ShieldMob(Id.minecraft("bee"), new Loc(shield.bench.world, x, 62D, z)));
    bee.trait(EntityTrait.ANIMAL);
    shield.bench.platform.host().track(bee);
    return bee;
  }
}
