package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Trag'Oul, second ability: Frozen Tithe drains mobs pinned in your field. */
class FrozenTitheTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void pinnedMobsAreDrainedEverySecondUpToTheCap() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    List<FakeLiving> zombies = zombies(4, 2.5D);

    bench.advance(20);

    assertThat(zombies.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isEqualTo(3L);
    assertThat(zombies.stream().mapToDouble(FakeLiving::damageTaken).sum()).isEqualTo(3D);
  }

  @Test
  void theTopLevelDrainsHarderAndWider() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    List<FakeLiving> zombies = zombies(6, 2.5D);

    bench.advance(20);

    assertThat(zombies.stream().mapToDouble(FakeLiving::damageTaken).sum()).isEqualTo(10D);
  }

  @Test
  void mobsOutsideTheFieldAreLeftAlone() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    List<FakeLiving> zombies = zombies(2, 20.5D);

    bench.advance(20);

    assertThat(zombies.stream().mapToDouble(FakeLiving::damageTaken).sum()).isZero();
  }

  private void learn(int level) {
    bench.ability("chronos", "tragoul", AbilitySlot.SECOND, level);
    bench.handler("chronos", "tragoul", AbilitySlot.SECOND, FrozenTithe.class);
  }

  private List<FakeLiving> zombies(int count, double x) {
    List<FakeLiving> zombies = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      zombies.add(MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D + (i * 0.4D)));
    }
    return zombies;
  }
}
