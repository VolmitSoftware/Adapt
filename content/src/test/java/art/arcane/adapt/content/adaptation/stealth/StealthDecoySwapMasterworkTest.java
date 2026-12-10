package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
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

/** The test platform has no DecoyPort, so these decoys are the Bukkit kind: a packet player or an armor stand. */
class StealthDecoySwapMasterworkTest {
  private static final int DECOY_TICKS = 60;
  private static final long TICK_MILLIS = 50L;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillStealth stealth;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    stealth = (SkillStealth) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("stealth");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSwapKeepsTheDecoyEightyTicksFromTheSwap() {
    masterwork();
    StealthShadowDecoy decoys = StealthShadowDecoy.of(stealth);
    StealthDecoySwap swap = decoySwap();
    PlayerSkillLine line = profile.getData().getSkillLine("stealth");
    line.setAdaptation(decoys, 1);
    line.setAdaptation(swap, 1);
    int lifeTicks = swap.getConfig().masterworkDecoyLifeTicks;

    long cast = System.currentTimeMillis();
    EntityRef anchor = decoys.spawnDecoy(decoys, player, player.location().add(3D, 0D, 0D), DECOY_TICKS, 8D,
        (PlayerRef owner) -> {
        });
    assertThat(anchor).isNotNull();
    awaitMillis(cast + (30L * TICK_MILLIS));

    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.awaitTicks(() -> player.location().x() > 3D, 5000L);
    long swapped = System.currentTimeMillis();

    awaitMillis(cast + ((DECOY_TICKS + 1L) * TICK_MILLIS) + 250L);
    assertThat(decoys.hasActiveDecoy(player.uuid())).isTrue();
    awaitMillis(swapped + ((lifeTicks - 5L) * TICK_MILLIS));
    assertThat(decoys.hasActiveDecoy(player.uuid())).isTrue();
    awaitMillis(swapped + ((lifeTicks + 5L) * TICK_MILLIS));
    assertThat(decoys.hasActiveDecoy(player.uuid())).isFalse();
    assertThat(anchor.isValid()).isFalse();
  }

  private void awaitMillis(long at) {
    adapt.awaitTicks(() -> System.currentTimeMillis() >= at, 10_000L);
  }

  private StealthDecoySwap decoySwap() {
    for (Adaptation<?> adaptation : stealth.getAdaptations()) {
      if (adaptation instanceof StealthDecoySwap found) {
        return found;
      }
    }
    throw new AssertionError("Stealth has no Decoy Swap");
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("stealth");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), stealth)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
