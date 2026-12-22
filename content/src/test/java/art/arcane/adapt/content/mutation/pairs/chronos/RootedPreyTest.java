package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Hunter, second ability: Rooted Prey roots wounded mobs with fewer stacks. */
class RootedPreyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Test
  void fourHitsOnAWoundedMobRootItAtTheFirstLevel() {
    bench.ability("chronos", "hunter", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = wounded();

    for (int hit = 0; hit < 3; hit++) {
      bench.kit.hit(bench.player, zombie, 0.1D, false);
    }
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    bench.kit.hit(bench.player, zombie, 0.1D, false);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aHealthyMobIsNotRooted() {
    bench.ability("chronos", "hunter", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    for (int hit = 0; hit < 6; hit++) {
      bench.kit.hit(bench.player, zombie, 0.1D, false);
    }

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theRootDrawsABrassThreadWithBoneAndBloodForViewersWithoutCues() {
    bench.ability("chronos", "hunter", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = wounded();
    for (int hit = 0; hit < 3; hit++) {
      bench.kit.hit(bench.player, zombie, 0.1D, false);
    }
    bench.platform.fx().clear();

    bench.kit.hit(bench.player, zombie, 0.1D, false);

    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("wax_off")));
    assertThat(bench.platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("block")));
    assertThat(bench.platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("dust")));
  }

  private FakeLiving wounded() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    zombie.setHealth(zombie.maxHealth() * 0.3D);
    return zombie;
  }
}
