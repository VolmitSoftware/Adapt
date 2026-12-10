package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
