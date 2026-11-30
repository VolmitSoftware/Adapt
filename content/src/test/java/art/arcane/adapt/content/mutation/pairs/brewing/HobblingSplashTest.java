package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Agility, third ability: Hobbling Splash stops what it hits from jumping. */
class HobblingSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSlownessSplashStopsTheMobJumpingForTwoSeconds() {
    bench.ability("brewing", "agility", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "agility", AbilitySlot.THIRD, HobblingSplash.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "slowness"), zombie.location(), zombie);

    assertThat(zombie.effect(BrewTestKit.JUMP_BOOST).amplifier()).isEqualTo(250);
    assertThat(zombie.effect(BrewTestKit.JUMP_BOOST).durationTicks()).isEqualTo(40);
  }

  @Test
  void theSameTargetIsNotHobbledAgainSoon() {
    bench.ability("brewing", "agility", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "slowness"), zombie.location(), zombie);
    zombie.removeEffect(BrewTestKit.JUMP_BOOST);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "slowness"), zombie.location(), zombie);

    assertThat(zombie.effect(BrewTestKit.JUMP_BOOST)).isNull();
  }

  @Test
  void aPoisonSplashHobblesNothing() {
    bench.ability("brewing", "agility", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    assertThat(zombie.effect(BrewTestKit.JUMP_BOOST)).isNull();
  }
}
