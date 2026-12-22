package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Rift, first ability: Rift Lunge blinks a sprinting swing onto a far creature. */
class RiftLungeTest {
  @TempDir
  Path data;

  private LungeBench swords;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillRift.class));
    swords.floor(12);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aDeniedArrivalDoesNotGiveTheSwingRemoteReach() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    FakeLiving target = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 7.5D);
    ClosedLanding.past(3D, () -> {
      swing();
      return null;
    });
    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aSwingAtAFarCreatureBlinksYouToItAndLands() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "rift", AbilitySlot.FIRST, RiftLunge.class)).isNotNull();
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 7.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isCloseTo(6.3D, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void theFirstLevelDoesNotReachTwelveBlocks() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 10.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesTenBlocks() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    MutationKit.zombie(swords.bench.world, 0.5D, 61D, 10.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isCloseTo(9.3D, within(1.0E-9D));
  }

  @Test
  void aCreatureWithinReachIsLeftToTheSwing() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(zombie.damageTaken()).isZero();
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
