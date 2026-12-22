package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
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

/**
 * Stealth Vision grants vanilla night vision on every platform, never a custom sight effect, and changes the view at
 * most once each way per deliberate sneak.
 */
class StealthSightNightVisionTest {
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id DARK_SIGHT = Id.adapt("dark_sight");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Sneak", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    AdaptPlayer profile = adapt.join(player);
    StealthSight sight = (StealthSight) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(StealthSight.ID);
    profile.getData().getSkillLine("stealth").setAdaptation(sight, 1);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakingWithRegisteredContentGrantsVanillaNightVisionWithoutSwirlOrIcon() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));

    adapt.awaitTicks(() -> player.hasEffect(NIGHT_VISION), 5000L);
    EffectInstance vision = player.effect(NIGHT_VISION);
    assertThat(vision.particles()).isFalse();
    assertThat(vision.icon()).isFalse();
    assertThat(player.hasEffect(DARK_SIGHT)).isFalse();
  }

  @Test
  void tappingSneakNeverChangesTheView() {
    for (int i = 0; i < 8; i++) {
      sneak(true);
      ticks(2);
      sneak(false);
      ticks(2);
    }
    ticks(60);

    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();
  }

  @Test
  void visionComesInOnlyAfterSneakIsHeld() {
    sneak(true);
    ticks(6);
    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();

    ticks(8);
    assertThat(player.hasEffect(NIGHT_VISION)).isTrue();
  }

  @Test
  void aShortReleaseKeepsTheVisionAndALongOneClearsIt() {
    sneak(true);
    ticks(14);
    sneak(false);
    ticks(10);
    sneak(true);
    ticks(4);
    assertThat(player.hasEffect(NIGHT_VISION)).isTrue();

    sneak(false);
    ticks(24);
    assertThat(player.hasEffect(NIGHT_VISION)).isTrue();

    ticks(12);
    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();
  }

  @Test
  void visionTakesOverWhenAnotherNightVisionEndsMidSneak() {
    player.addEffect(EffectInstance.of(NIGHT_VISION, 100, 0).withIcon(false));
    sneak(true);
    ticks(14);
    player.removeEffect(NIGHT_VISION);

    adapt.awaitTicks(() -> player.hasEffect(NIGHT_VISION), 5000L);
    sneak(false);
    ticks(40);
    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();
  }

  private void sneak(boolean down) {
    player.setSneaking(down);
    adapt.post(new PlayerToggleSneakEvent(player, down));
  }

  private void ticks(int count) {
    adapt.platform().scheduler().advance(count);
  }
}
