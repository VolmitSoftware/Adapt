package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Discovery, second ability: Revealing Splash makes splashed creatures glow. */
class RevealingSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSplashedMobGlowsForFiveSecondsAndYouSeeItsHealth() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "discovery", AbilitySlot.SECOND, RevealingSplash.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(100);
    assertThat(bench.player.actionBars()).isNotEmpty();
  }

  @Test
  void theTopLevelGlowsTwelveSeconds() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(240);
  }

  @Test
  void aSplashSomeoneElseBrewedRevealsNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")), zombie.location(), zombie);

    assertThat(zombie.effect(Id.minecraft("glowing"))).isNull();
  }
}
