package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Excavation, third ability: Kicked Clod kicks soft ground at a parried attacker. */
class KickedClodTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryOnDirtKicksAClod() {
    shield.ability(AbilitySlot.THIRD, 1, KickedClod.class);
    ground("dirt");
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(2D, within(0.001D));
  }

  @Test
  void theTopLevelKicksHarder() {
    shield.ability(AbilitySlot.THIRD, 3, KickedClod.class);
    ground("sand");
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(0.001D));
  }

  @Test
  void stoneUnderfootKicksNothing() {
    shield.ability(AbilitySlot.THIRD, 3, KickedClod.class);
    ground("stone");
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isZero();
  }

  private void ground(String block) {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(block));
  }
}
