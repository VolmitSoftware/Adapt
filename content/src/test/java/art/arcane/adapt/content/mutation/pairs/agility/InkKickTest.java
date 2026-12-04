package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Seaborne, third ability: Ink Kick blinds chasers after a recovery jump in water. */
class InkKickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecoveryJumpInWaterInksTheChaser() {
    learn(1);
    bench.player.setInWater(true);
    AgilityMob drowned = AgilityMob.at(bench, "drowned", 0.5D, 2.5D);
    AgilityParents.struck(bench, drowned);

    AgilityParents.jump(bench);

    assertThat(drowned.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void aRecoveryJumpOnLandInksNothing() {
    learn(3);
    AgilityMob drowned = AgilityMob.at(bench, "drowned", 0.5D, 2.5D);
    AgilityParents.struck(bench, drowned);

    AgilityParents.jump(bench);

    assertThat(drowned.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  @Test
  void aJumpStrokeInWaterTooDeepToJumpFromInksTheChaser() {
    learn(1);
    bench.player.setInWater(true);
    bench.player.setOnGround(false);
    AgilityMob drowned = AgilityMob.at(bench, "drowned", 0.5D, 2.5D);
    AgilityParents.struck(bench, drowned);

    stroke();

    assertThat(drowned.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void aJumpStrokeInWaterWithNoHitBeforeItInksNothing() {
    learn(1);
    bench.player.setInWater(true);
    bench.player.setOnGround(false);
    AgilityMob drowned = AgilityMob.at(bench, "drowned", 0.5D, 2.5D);

    stroke();

    assertThat(drowned.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  private void stroke() {
    bench.adapt.post(new PlayerInputEvent(bench.player, new PlayerInput(true, false, false, false, true, false, false)));
  }

  private void learn(int level) {
    bench.ability("agility", "seaborne", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
