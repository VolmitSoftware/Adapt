package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnawareForceTest {
  private static final long HOLD = 10_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private TargetRulesTest.Mob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillSwords.class));
    zombie = TargetRulesTest.Mob.at(bench.platform, "zombie", 2D);
    zombie.setTarget(bench.player);
  }

  @AfterEach
  void stop() {
    Unaware.release(zombie, bench.player.uuid());
    bench.close();
  }

  @Test
  void aForcedMobIsUnawareUntilTheTime() {
    assertThat(Unaware.of(bench.player, zombie)).isFalse();

    Unaware.force(zombie, bench.player.uuid(), AdaptApi.clock().millis() + HOLD);

    assertThat(Unaware.of(bench.player, zombie)).isTrue();

    Unaware.force(zombie, bench.player.uuid(), AdaptApi.clock().millis() - 1L);
    Unaware.release(zombie, bench.player.uuid());

    assertThat(Unaware.of(bench.player, zombie)).isFalse();
  }

  @Test
  void aForceEndsWhenItsTimeHasPassed() {
    Unaware.force(zombie, bench.player.uuid(), AdaptApi.clock().millis() + 1L);
    long until = AdaptApi.clock().millis() + 1L;
    while (AdaptApi.clock().millis() <= until) {
      Thread.onSpinWait();
    }

    assertThat(Unaware.of(bench.player, zombie)).isFalse();
  }

  @Test
  void aForceIsForOnePlayerOnly() {
    Unaware.force(zombie, bench.player.uuid(), AdaptApi.clock().millis() + HOLD);
    TargetRulesTest.Mob other = TargetRulesTest.Mob.at(bench.platform, "zombie", 4D);
    other.setTarget(bench.player);

    assertThat(Unaware.of(bench.player, other)).isFalse();
  }

  @Test
  void bossesAndWardensAreNeverForced() {
    TargetRulesTest.Mob warden = TargetRulesTest.Mob.at(bench.platform, "warden", 3D);
    warden.setTarget(bench.player);

    Unaware.force(warden, bench.player.uuid(), AdaptApi.clock().millis() + HOLD);

    assertThat(Unaware.of(bench.player, warden)).isFalse();
  }

  @Test
  void deathClearsTheForce() {
    Unaware.force(zombie, bench.player.uuid(), AdaptApi.clock().millis() + HOLD);

    zombie.setHealth(0D);

    assertThat(Unaware.of(bench.player, zombie)).isFalse();
  }

  @Test
  void rearIsTheHalfBehindTheWayItFaces() {
    bench.player.moveTo(new Loc(bench.world, 2D, SignatureBench.Y, -3D));
    assertThat(Unaware.rear(bench.player, zombie)).isTrue();

    bench.player.moveTo(new Loc(bench.world, 2D, SignatureBench.Y, 3D));
    assertThat(Unaware.rear(bench.player, zombie)).isFalse();
  }
}
