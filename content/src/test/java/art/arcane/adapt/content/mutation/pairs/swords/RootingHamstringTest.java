package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Chronos, second ability: Rooting Hamstring roots a target hamstrung often enough. */
class RootingHamstringTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillChronos.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theThirdHamstringRootsTheTargetAtTheFirstLevel() {
    learn(1);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    hamstring(zombie);
    hamstring(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    hamstring(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theTopLevelRootsOnTheSecondHamstringForLonger() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    hamstring(zombie);
    hamstring(zombie);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void hitsOnATargetStandingStillBuildNothing() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private void hamstring(TargetingMob zombie) {
    zombie.setVelocity(new Vec3(0.4D, 0D, 0D));
    bench.kit.hit(bench.player, zombie, 2D, false);
  }

  private void learn(int level) {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.SECOND, RootingHamstring.class)).isNotNull();
    TargetingMob.swordsOriginal(bench, SwordsHamstring.class, 1);
  }
}
