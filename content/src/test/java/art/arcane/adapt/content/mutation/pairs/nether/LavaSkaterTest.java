package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LavaSkaterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void sprintingAcrossLavaSkates() {
    nether.learn(AbilitySlot.FIRST, 1, LavaSkater.class);
    nether.lavaUnderfoot();
    nether.bench.player.setSprinting(true);

    nether.step(nether.bench.player);

    assertThat(nether.bench.player.velocity().z()).isCloseTo(0.28D * 0.7D, within(1.0E-9D));
  }

  @Test
  void jumpingOffLavaBounces() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.lavaUnderfoot();

    nether.bench.adapt.post(new PlayerJumpEvent(nether.bench.player, nether.bench.player.location()));

    assertThat(nether.bench.player.velocity().y()).isCloseTo(LavaSkater.bounce(4D), within(1.0E-9D));
  }

  @Test
  void walkingOnStoneDoesNothing() {
    nether.learn(AbilitySlot.FIRST, 3, LavaSkater.class);
    nether.bench.player.setSprinting(true);

    nether.step(nether.bench.player);

    assertThat(nether.bench.player.velocity().z()).isZero();
  }
}
