package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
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

/** Swords leading Kinetics, third ability: Wind Cutter throws a gust from the top of a Moon Jump. */
class WindCutterTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillKinetics.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    swords.bench.player.setOnGround(false);
    swords.bench.player.setVelocity(new Vec3(0D, 0.05D, 0D));
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingAtTheTopOfAMoonJumpPushesCreaturesTwoBlocksAway() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(swords.bench.handler("swords", "kinetics", AbilitySlot.THIRD, WindCutter.class)).isNotNull();
    swords.bench.upgrade("kinetics", Featherweight.class, 1);

    swing();

    assertThat(zombie.velocity().z()).isCloseTo(0.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelPushesFourBlocks() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 3);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);

    swing();

    assertThat(zombie.velocity().z()).isCloseTo(1.2D, within(1.0E-9D));
  }

  @Test
  void aSwingWhileStillRisingThrowsNoGust() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 3);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.bench.player.setVelocity(new Vec3(0D, 0.4D, 0D));

    swing();

    assertThat(zombie.velocity().z()).isZero();
  }

  @Test
  void withoutMoonJumpThereIsNoGust() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 3);

    swing();

    assertThat(zombie.velocity().z()).isZero();
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
