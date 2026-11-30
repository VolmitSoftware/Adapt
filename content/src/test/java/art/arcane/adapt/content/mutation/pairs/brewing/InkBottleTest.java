package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Seaborne, third ability: Ink Bottle spreads a dark splash in water into a blinding cloud. */
class InkBottleTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSeaborne.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aBlindnessSplashInWaterBlindsAMonsterBeyondTheSplash() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "seaborne", AbilitySlot.THIRD, InkBottle.class);
    Loc at = water();
    FakeLiving zombie = MutationKit.zombie(bench.world, at.x() + 5D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.BLINDNESS, 600, 0)), at);

    assertThat(zombie.effect(BrewTestKit.BLINDNESS)).isEqualTo(EffectInstance.of(BrewTestKit.BLINDNESS, 80, 0));
  }

  @Test
  void theTopLevelBlindsForEightSecondsFarther() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    Loc at = water();
    FakeLiving zombie = MutationKit.zombie(bench.world, at.x() + 6.4D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.DARKNESS, 600, 0)), at);

    assertThat(zombie.effect(BrewTestKit.BLINDNESS)).isEqualTo(EffectInstance.of(BrewTestKit.BLINDNESS, 160, 0));
  }

  @Test
  void aDarkSplashOnLandSpreadsNoInk() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    Loc at = new Loc(bench.world, 10.5D, SignatureBench.Y, 10.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, at.x() + 5D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.BLINDNESS, 600, 0)), at);

    assertThat(zombie.effect(BrewTestKit.BLINDNESS)).isNull();
  }

  private Loc water() {
    bench.world.set(10, SignatureBench.Y, 10, "water");
    return new Loc(bench.world, 10.5D, SignatureBench.Y, 10.5D);
  }
}
