package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The wetness reads pair abilities share: sources, creatures, real contact and pinned squalls. */
class SeaborneWetHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRegisteredSourceWetsThePlayerUntilCancelled() {
    assertThat(SeaborneWet.isWet(player)).isFalse();

    Subscription source = SeaborneWet.register((PlayerRef wet) -> wet.uuid().equals(player.uuid()));

    assertThat(SeaborneWet.isWet(player)).isTrue();
    assertThat(SeaborneWet.inWaterOrRain(player)).isFalse();
    source.cancel();
    assertThat(SeaborneWet.isWet(player)).isFalse();
  }

  @Test
  void aCreatureIsWetInWaterOrSoakedAndDryOtherwise() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 3.5D, 61D, 0.5D)));
    assertThat(SeaborneWet.isWet(zombie)).isFalse();

    zombie.setInWater(true);
    assertThat(SeaborneWet.isWet(zombie)).isTrue();

    zombie.setInWater(false);
    SeaborneWet.soak(zombie.uuid(), System.currentTimeMillis() + 10_000L);
    assertThat(SeaborneWet.isWet(zombie)).isTrue();
  }

  @Test
  void realContactIgnoresTheLingerAndRecordsTheLastWaterTime() {
    SeaborneWet.stayWet(player.uuid(), System.currentTimeMillis() + 10_000L);
    assertThat(SeaborneWet.isWet(player)).isTrue();
    assertThat(SeaborneWet.inWaterOrRain(player)).isFalse();
    assertThat(SeaborneWet.leftWaterAt(player.uuid())).isZero();

    long before = System.currentTimeMillis();
    player.setInWater(true);
    assertThat(SeaborneWet.inWaterOrRain(player)).isTrue();
    assertThat(SeaborneWet.leftWaterAt(player.uuid())).isGreaterThanOrEqualTo(before);
  }

  @Test
  void aPinnedSquallRainsOnlyOnPlayersInsideThatCount() {
    FakePlayer stranger = platform.player("Stranger", 2.5D, 61D, 0.5D);
    FakePlayer far = platform.player("Far", 30.5D, 61D, 0.5D);
    SeaborneWet.squallAt(player.uuid(), new Loc(platform.world(), 0.5D, 61D, 0.5D), 6D,
        System.currentTimeMillis() + 10_000L, (PlayerRef counted) -> !counted.uuid().equals(stranger.uuid()));

    assertThat(SeaborneWet.isRainingOn(player)).isTrue();
    assertThat(SeaborneWet.isWet(stranger)).isFalse();
    assertThat(SeaborneWet.isWet(far)).isFalse();

    SeaborneWet.forget(player.uuid());
    assertThat(SeaborneWet.isWet(player)).isFalse();
  }

  @Test
  void rainFedGraceIsZeroBelowItsGraceLevelAndGrowsWithLevel() {
    SeaborneRainFed fed = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne").getAdaptations().stream()
        .filter(SeaborneRainFed.class::isInstance).map(SeaborneRainFed.class::cast).findFirst().orElseThrow();
    assertThat(SeaborneWet.rainFedGraceMillis(fed, player)).isZero();

    profile.getData().getSkillLine("seaborne").setAdaptation(fed, 1);
    assertThat(SeaborneWet.rainFedGraceMillis(fed, player)).isZero();

    profile.getData().getSkillLine("seaborne").setAdaptation(fed, 3);
    long first = SeaborneWet.rainFedGraceMillis(fed, player);
    profile.getData().getSkillLine("seaborne").setAdaptation(fed, fed.getMaxLevel());
    assertThat(first).isPositive();
    assertThat(SeaborneWet.rainFedGraceMillis(fed, player)).isGreaterThanOrEqualTo(first);
  }
}
