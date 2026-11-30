package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BlastAdrenalineTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aBlastFillsAdrenalineAtFullHealth() {
    nether.learn(AbilitySlot.THIRD, 1, BlastAdrenaline.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);
    nether.bench.player.setHealth(nether.bench.player.maxHealth());

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 10D, false).damage()).isGreaterThan(10D);
  }

  @Test
  void aDeeperFloorHitsHarder() {
    nether.learn(AbilitySlot.THIRD, 1, BlastAdrenaline.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);
    nether.bench.player.setHealth(nether.bench.player.maxHealth());
    double shallow = nether.bench.kit.hit(nether.bench.player, zombie, 10D, false).damage();

    nether.learn(AbilitySlot.THIRD, 3, BlastAdrenaline.class);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);
    nether.bench.player.setHealth(nether.bench.player.maxHealth());

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 10D, false).damage()).isGreaterThan(shallow);
  }

  @Test
  void withoutABlastHitsArePlain() {
    nether.learn(AbilitySlot.THIRD, 3, BlastAdrenaline.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }
}
