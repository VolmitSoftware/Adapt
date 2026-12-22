package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Seaborne, second ability: Held Breath gives back air for crouched kills underwater. */
class HeldBreathTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwimmingKillRestoresAirAndACrouchedOneConcealsEvenAtFullAir() {
    bench.ability("stealth", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.setInWater(true);
    bench.player.setRemainingAir(0);
    PairTests.kill(bench);
    assertThat(bench.player.remainingAir()).isEqualTo(240);
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
    bench.player.setSneaking(true);
    bench.player.setRemainingAir(bench.player.maximumAir());
    PairTests.kill(bench);
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
  }

  @Test
  void aCrouchedKillUnderwaterGivesBackThreeBubblesAtTheFirstLevel() {
    bench.ability("stealth", "seaborne", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "seaborne", AbilitySlot.SECOND, HeldBreath.class)).isNotNull();
    bench.player.setSneaking(true);
    bench.player.setInWater(true);
    bench.player.setRemainingAir(0);

    PairTests.kill(bench);

    assertThat(bench.player.remainingAir()).isEqualTo(90);
  }

  @Test
  void theTopLevelGivesBackEightBubbles() {
    bench.ability("stealth", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(true);
    bench.player.setInWater(true);
    bench.player.setRemainingAir(0);

    PairTests.kill(bench);

    assertThat(bench.player.remainingAir()).isEqualTo(240);
  }

  @Test
  void aKillOnDryLandGivesNoAir() {
    bench.ability("stealth", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(true);
    bench.player.setRemainingAir(0);

    PairTests.kill(bench);

    assertThat(bench.player.remainingAir()).isZero();
  }
}
