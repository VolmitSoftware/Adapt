package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Nether, third ability: Lava Lunge carries a sprinting swing or a lunge across lava. */
class LavaLungeTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillNether.class));
    swords.floor(8);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 1.5D);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aPlayerPushedSidewaysCannotBeSnappedBackToTheBank() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(3);
    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);
    swords.bench.world.set(5, swords.bench.player.location().blockY() - 1, 2, "lava");
    swords.bench.player.teleport(swords.bench.player.location().add(5D, 0D, 2D), null);
    swords.bench.advance(30);
    assertThat(swords.bench.player.location().x()).isEqualTo(5.5D);
  }

  @Test
  void aClosedBankStopsTheLaunchBeforeItGrantsFireResistance() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(3);
    zombie.remove();
    ClosedLanding.past(3D, () -> {
      swing();
      return null;
    });
    swords.bench.advance(2);
    assertThat(swords.bench.player.velocity().z()).isZero();
    assertThat(swords.bench.player.hasEffect(Id.minecraft("fire_resistance"))).isFalse();
  }

  @Test
  void aLungeOverThreeBlocksOfLavaStridesAcross() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    assertThat(swords.bench.handler("swords", "nether", AbilitySlot.THIRD, LavaLunge.class)).isNotNull();
    lava(3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().z()).isPositive();
    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isTrue();
  }

  @Test
  void aStrideThatFallsShortIsSetDownOnTheFarBank() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.player.teleport(swords.bench.player.location().add(0D, 0D, 2D), null);
    swords.bench.advance(30);

    assertThat(swords.bench.player.location().z()).isEqualTo(4.5D);
  }

  @Test
  void theTopLevelCrossesFiveBlocks() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    lava(5);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().z()).isPositive();
  }

  @Test
  void lavaWiderThanTheLevelIsNotCrossed() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(4);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aSprintingSwingAtOpenLavaStridesAcrossWithoutHittingAnything() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    zombie.remove();
    lava(3);

    swing();
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().z()).isPositive();
    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isTrue();
  }

  @Test
  void aWalkingSwingDoesNothing() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    zombie.remove();
    lava(3);
    swords.bench.player.setSprinting(false);

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aSprintingSwingWithNoLavaAheadDoesNothing() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    zombie.remove();

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aSwingAtLavaWiderThanTheLevelDoesNothing() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    zombie.remove();
    lava(4);

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aGlassWallStandingOnTheLavaLeavesNoBank() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    zombie.remove();
    lava(3);
    swords.bench.world.set(0, 61, 2, "glass");
    swords.bench.world.set(0, 62, 2, "glass");

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aStoneBlockOverTheLastLavaColumnLeavesNoBank() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    zombie.remove();
    lava(3);
    swords.bench.world.set(0, 61, 3, "stone");

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aStrideWhosePathIsBlockedIsNotSetDown() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    zombie.remove();
    lava(3);

    swing();
    swords.bench.player.teleport(swords.bench.player.location().add(0D, 0D, 2D), null);
    swords.bench.world.set(0, 61, 3, "glass");
    swords.bench.advance(30);

    assertThat(swords.bench.player.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aStrideWhoseBankIsBuiltOverIsNotSetDown() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    zombie.remove();
    lava(3);

    swing();
    swords.bench.player.teleport(swords.bench.player.location().add(0D, 0D, 2.75D), null);
    swords.bench.world.set(0, 61, 4, "stone");
    swords.bench.advance(30);

    assertThat(swords.bench.player.location().z()).isEqualTo(3.25D);
  }

  @Test
  void aStrideThatAdvancedLessThanHalfwayIsNotSetDown() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    zombie.remove();
    lava(3);

    swing();
    swords.bench.player.teleport(swords.bench.player.location().add(0D, 0D, 1D), null);
    swords.bench.advance(30);

    assertThat(swords.bench.player.location().z()).isEqualTo(1.5D);
  }

  @Test
  void aSwingWithACreatureInTheSwordLineIsLeftToThatCreature() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    lava(3);

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  @Test
  void aSecondSwingInsideTheCooldownDoesNothing() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    zombie.remove();
    lava(3);
    swing();
    swords.bench.player.removeEffect(FIRE_RESISTANCE);

    swing();

    assertThat(swords.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void lava(int width) {
    for (int z = 1; z <= width; z++) {
      swords.bench.world.set(0, 60, z, "lava");
    }
  }
}
