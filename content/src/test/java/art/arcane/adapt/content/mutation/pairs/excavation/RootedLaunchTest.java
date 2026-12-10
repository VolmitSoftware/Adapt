package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.platform.event.player.UseResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Chronos, second ability: Rooted Launch roots mobs Earth Mover throws once they land. */
class RootedLaunchTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillChronos.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    ExcavationEarthMover mover = Ground.learn(bench, ExcavationEarthMover.class, 1);
    zombie = Ground.hostile(bench, mover, 2.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aThrownMobIsRootedWhenItLands() {
    bench.ability("excavation", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("excavation", "chronos", AbilitySlot.SECOND, RootedLaunch.class)).isNotNull();
    zombie.setOnGround(false);

    Ground.sneakUseAir(bench);
    bench.advance(10);
    boolean rootedInTheAir = rooted();
    zombie.setOnGround(true);
    bench.advance(4);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(rootedInTheAir).isFalse();
    assertThat(rooted()).isTrue();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillRoots() {
    bench.ability("excavation", "chronos", AbilitySlot.SECOND, 3);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
    bench.advance(4);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelRootsForTwoSeconds() {
    bench.ability("excavation", "chronos", AbilitySlot.SECOND, 3);

    Ground.sneakUseAir(bench);
    bench.advance(4);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void withoutTheAbilityTheMobIsOnlySlowed() {
    bench.kit.mutate("excavation", "chronos");

    Ground.sneakUseAir(bench);
    bench.advance(10);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(rooted()).isFalse();
  }

  private boolean rooted() {
    EffectInstance slow = zombie.effect(SLOWNESS);
    return slow != null && slow.amplifier() == 6;
  }
}
