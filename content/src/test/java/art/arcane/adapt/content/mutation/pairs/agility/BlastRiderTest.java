package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, third ability: Blast Rider rides an explosion with a jump. */
class BlastRiderTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void bonusUsesTheFinalBlastImpulseWithoutMultiplyingSidewaysMovement() {
    learn(3);
    bench.player.setOnGround(true);
    blast();
    bench.adapt.post(new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.EXPLOSION,
        new Vec3(0, -.05, .7)));
    bench.advance(4);
    bench.player.setVelocity(new Vec3(.12, -.15, .11));
    bench.player.setOnGround(false);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0, .42, .4)));
    assertThat(bench.player.velocity().x()).isCloseTo(.12, within(1E-6));
    assertThat(bench.player.velocity().y()).isCloseTo(.84, within(1E-6));
    assertThat(bench.player.velocity().z()).isCloseTo(.81, within(1E-6));
  }

  @Test
  void theFirstAirborneMoveCanReportTheJumpWithoutAJumpEvent() {
    learn(3);
    bench.player.setOnGround(true);
    blast();
    bench.player.setVelocity(new Vec3(0, -.155232D, .11499D));
    bench.player.setOnGround(false);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0, .419999987D, .4D)));
    assertThat(bench.player.velocity().y()).isCloseTo(.84, within(1E-6));
    assertThat(bench.player.velocity().z()).isCloseTo(.22998, within(1E-6));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isTrue();
  }

  @Test
  void steppingOffTheLedgeAfterTheBlastIsNotAJump() {
    learn(3);
    bench.player.setOnGround(true);
    blast();
    bench.player.setVelocity(new Vec3(0, -.08D, .3D));
    bench.player.setOnGround(false);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0, -.08D, .3D)));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void aReportedJumpCanPrecedeTheVelocityUpdateAndOnlyLaunchOnce() {
    learn(3);
    bench.player.setOnGround(true);
    blast();
    bench.player.setVelocity(new Vec3(.08D, -.155D, .115D));
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerJumpEvent(bench.player, from, from.add(0, .42D, .4D)));
    bench.player.setOnGround(false);
    AgilityParents.move(bench);

    assertThat(bench.player.velocity().y()).isCloseTo(.84D, within(1E-8D));
    assertThat(bench.player.velocity().z()).isCloseTo(.23D, within(1E-8D));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isTrue();
  }

  @Test
  void aLateJumpDoesNotActivateOrCancelTheNextFall() {
    learn(3);
    blast();
    bench.advance(16);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerJumpEvent(bench.player, from, from.add(0, .42D, 0)));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void aJumpAfterABlastRidesItAndLandsSafely() {
    learn(1);
    blast();

    AgilityParents.jump(bench);

    assertThat(bench.player.velocity().y()).isCloseTo(0.42D * 1.4D, within(1.0E-9D));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isTrue();
  }

  @Test
  void aGroundedMoveBeforeTheFallEventStillProtectsTheLandingOnce() {
    learn(3);
    blast();
    AgilityParents.jump(bench);
    land();

    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isTrue();
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void aLandingWithoutAFallEventDoesNotProtectLaterFalls() {
    learn(3);
    blast();
    AgilityParents.jump(bench);
    land();
    bench.advance(1);

    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void aNewTakeoffDoesNotCarryThePreviousLandingProtection() {
    learn(3);
    blast();
    AgilityParents.jump(bench);
    land();
    AgilityParents.jump(bench);

    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void teleportingEndsTheRide() {
    learn(3);
    blast();
    AgilityParents.jump(bench);

    Loc from = bench.player.location();
    bench.adapt.post(new PlayerTeleportEvent(bench.player, from, from.add(4D, 5D, 0D), TeleportCause.COMMAND));

    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  @Test
  void aBlastCanLaunchAGroundedPlayerWithNoMoveEventSinceTeleport() {
    learn(3);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerTeleportEvent(bench.player, from, from.add(4D, 5D, 0D), TeleportCause.COMMAND));
    bench.player.setOnGround(true);
    blast();

    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, 0.42D, 0.3D));
    AgilityParents.move(bench);
    land();

    assertThat(bench.player.velocity().y()).isCloseTo(0.84D, within(1.0E-9D));
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelDoublesTheThrow() {
    learn(3);
    blast();

    AgilityParents.jump(bench);

    assertThat(bench.player.velocity().y()).isCloseTo(0.84D, within(1.0E-9D));
  }

  @Test
  void aJumpWithoutABlastIsPlain() {
    learn(3);

    AgilityParents.jump(bench);

    assertThat(bench.player.velocity().y()).isEqualTo(0.42D);
    assertThat(AgilityParents.fall(bench, 20F).isCancelled()).isFalse();
  }

  private void blast() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_EXPLOSION, Id.minecraft("fireball"), 4D,
        FinalDamage.IDENTITY));
  }

  private void land() {
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.THIRD, level);
  }
}
