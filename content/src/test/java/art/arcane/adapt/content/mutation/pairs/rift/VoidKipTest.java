package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Agility, third ability: Void Kip turns the jump after a save into a Kip-Up launch. */
class VoidKipTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theJumpAfterASaveLaunchesYou() {
    bench.ability("rift", "agility", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "agility", AbilitySlot.THIRD, VoidKip.class)).isNotNull();
    VoidSaveBench.save(bench);

    jump();

    assertThat(horizontalSpeed()).isCloseTo(0.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelLaunchesTwiceAsHard() {
    bench.ability("rift", "agility", AbilitySlot.THIRD, 3);
    VoidSaveBench.save(bench);

    jump();

    assertThat(horizontalSpeed()).isCloseTo(1.0D, within(1.0E-9D));
  }

  @Test
  void onlyTheFirstJumpLaunches() {
    bench.ability("rift", "agility", AbilitySlot.THIRD, 3);
    VoidSaveBench.save(bench);
    jump();
    bench.player.setVelocity(Vec3.ZERO);

    jump();

    assertThat(horizontalSpeed()).isZero();
  }

  @Test
  void aJumpWithoutASaveIsPlain() {
    bench.ability("rift", "agility", AbilitySlot.THIRD, 3);

    jump();

    assertThat(horizontalSpeed()).isZero();
  }

  private void jump() {
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
  }

  private double horizontalSpeed() {
    return bench.player.velocity().withY(0D).length();
  }
}
