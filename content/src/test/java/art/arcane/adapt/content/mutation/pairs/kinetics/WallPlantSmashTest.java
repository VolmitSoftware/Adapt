package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Agility, second ability: Wall Plant Smash adds the latch height to the smash fall. */
class WallPlantSmashTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "agility", SkillAgility.class);
    k.holdMace();
    zombie = k.zombie(1.5D, 0.5D);
    k.bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("stone"));
    k.bench.world.set(new BlockPos(0, SignatureBench.Y - 5, 0), FakeBlockState.of("stone"));
    k.bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashAfterAWallReleaseAddsTheLatchHeightUpToTheCap() {
    k.learn(AbilitySlot.SECOND, 1, WallPlantSmash.class);
    k.bench.upgrade("agility", Skyrunner.class, 1);

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    attack(2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(5F, within(1.0E-4F));
  }

  @Test
  void theTopLevelAddsTheWholeLatchHeight() {
    k.learn(AbilitySlot.SECOND, 3, WallPlantSmash.class);
    k.bench.upgrade("agility", Skyrunner.class, 1);

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    attack(2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(6F, within(1.0E-4F));
  }

  @Test
  void theSmashPostedAfterTheHitAddsNothing() {
    k.learn(AbilitySlot.SECOND, 3, WallPlantSmash.class);
    k.bench.upgrade("agility", Skyrunner.class, 1);

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    k.smash(zombie, 2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(2F, within(1.0E-4F));
  }

  @Test
  void withoutWallJumpTheFallStaysAsItIs() {
    k.learn(AbilitySlot.SECOND, 3, WallPlantSmash.class);

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    attack(2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(2F, within(1.0E-4F));
  }

  private void attack(float fall) {
    k.bench.player.setFallDistance(fall);
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, zombie, true));
    k.bench.advance(2);
  }
}
