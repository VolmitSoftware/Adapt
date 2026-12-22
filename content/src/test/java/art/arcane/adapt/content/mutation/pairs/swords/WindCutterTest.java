package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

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
  void aGroundedSprintCutsAForwardLaneAndLeavesTheRearClear() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 3);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.bench.player.setOnGround(true);
    swords.bench.player.setSprinting(true);
    FakeLiving behind = MutationKit.zombie(swords.bench.world, 0.5D, 61D, -1.5D);
    FakeLiving distant = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 8.5D);
    swing();
    assertThat(behind.velocity().lengthSquared()).isZero();
    assertThat(distant.velocity().z()).isGreaterThan(1D);
    assertThat(zombie.velocity().z()).isGreaterThan(1D);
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

  @Test
  void theGustCarriesThePushedMobsAndItsReachWithoutAShockOrARig() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 1);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    try (SwordsCueSpy spy = new SwordsCueSpy();
         MockedStatic<FidelityKit> fidelity = mockStatic(FidelityKit.class, CALLS_REAL_METHODS)) {
      swing();

      List<SwordsCueSpy.Sent> sent = spy.named("wind_cutter");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).at().position()).isEqualTo(swords.bench.player.location().position());
      assertThat(sent.get(0).args().entity("m0", null)).isEqualTo(zombie.uuid());
      assertThat(sent.get(0).args().has("m1")).isFalse();
      assertThat(sent.get(0).args().number("reach", 0D)).isCloseTo(2D, within(1.0E-6D));
      assertThat(sent.get(0).args().number("radius", 0D)).isEqualTo(4D);
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("cloud"), Id.minecraft("sweep_attack"), Id.minecraft("crit"));
      fidelity.verify(() -> FidelityKit.shock(any(), anyDouble(), anyDouble(), anyInt(), any()), never());
    }
  }

  @Test
  void theGustNamesAtMostFourMobs() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.THIRD, 1);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    for (int i = 0; i < 5; i++) {
      MutationKit.zombie(swords.bench.world, -1.5D + i * 0.6D, 61D, -2D);
    }
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      swing();

      SwordsCueSpy.Sent sent = spy.named("wind_cutter").get(0);
      assertThat(sent.args().has("m3")).isTrue();
      assertThat(sent.args().has("m4")).isFalse();
    }
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
