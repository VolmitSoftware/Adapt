package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Agility, second ability: Rising Lunge lifts you and your target from an airborne lunge. */
class RisingLungeTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillAgility.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    swords.bench.player.setSprinting(true);
    swords.bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void anAirborneLungeLiftsTheTargetTwoBlocksAtTheFirstLevel() {
    learn(1);
    assertThat(swords.bench.handler("swords", "agility", AbilitySlot.SECOND, RisingLunge.class)).isNotNull();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(zombie.velocity().y()).isCloseTo(LungeHelpers.liftSpeed(2D), within(1.0E-9D));
    assertThat(swords.bench.player.velocity().y()).isGreaterThanOrEqualTo(LungeHelpers.liftSpeed(2D));
  }

  @Test
  void theTopLevelLiftsFourBlocks() {
    learn(3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(zombie.velocity().y()).isCloseTo(LungeHelpers.liftSpeed(4D), within(1.0E-9D));
  }

  @Test
  void aLungeFromTheGroundDoesNotLift() {
    learn(3);
    swords.bench.player.setOnGround(true);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(zombie.velocity().y()).isZero();
  }

  @Test
  void withoutSuperJumpNothingRises() {
    swords.bench.ability("swords", "agility", AbilitySlot.SECOND, 3);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(zombie.velocity().y()).isZero();
  }

  private void learn(int level) {
    swords.bench.ability("swords", "agility", AbilitySlot.SECOND, level);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
    swords.bench.upgrade("agility", Skyrunner.class, 1);
  }
}
