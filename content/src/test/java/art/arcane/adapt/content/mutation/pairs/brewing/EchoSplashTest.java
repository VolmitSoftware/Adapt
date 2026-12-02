package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Brewing leading Chronos, second ability: Echo Splash replays your splash a moment later, weaker. */
class EchoSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillChronos.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void theSplashEchoesTwoSecondsLaterAtAThirdOfTheLength() {
    bench.ability("brewing", "chronos", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "chronos", AbilitySlot.SECOND, EchoSplash.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(39);
    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
    bench.advance(2);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 297, 0));
  }

  @Test
  void theTopLevelEchoesTwoThirds() {
    bench.ability("brewing", "chronos", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 594, 0));
  }

  @Test
  void aSplashSomeoneElseBrewedDoesNotEcho() {
    bench.ability("brewing", "chronos", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")), zombie.location(), zombie);
    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theEchoLeavesAPlayerWhereFightingIsOffUnharmed() {
    bench.ability("brewing", "chronos", AbilitySlot.SECOND, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    FakePlayer bystander = bench.platform.player("Bystander", 4.5D, SignatureBench.Y, 1.5D);

    BrewTestKit.withoutPvp(() -> {
      BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
      bench.advance(41);
    });

    assertThat(bystander.effect(BrewTestKit.POISON)).isNull();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

}
