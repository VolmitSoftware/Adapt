package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Seaborne, third ability: Ink Bottle spreads a harmful splash in or beside water into a blinding cloud. */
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

  @Test
  void aPoisonSplashBreakingUnderwaterBlindsADrownedWithoutAnyDarkBrew() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 1);
    Loc at = water();
    FakeLiving drowned = drowned(at.x() + 3D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), at, drowned);

    assertThat(drowned.effect(BrewTestKit.BLINDNESS)).isEqualTo(EffectInstance.of(BrewTestKit.BLINDNESS, 80, 0));
  }

  @Test
  void aHarmfulSplashOnTheSandBesideWaterFires() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 1);
    bench.world.set(11, SignatureBench.Y - 1, 10, "water");
    bench.world.set(10, SignatureBench.Y - 1, 10, "sand");
    Loc at = new Loc(bench.world, 10.5D, SignatureBench.Y, 10.5D);
    FakeLiving drowned = drowned(at.x() + 3D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "weakness"), at);

    assertThat(drowned.effect(BrewTestKit.BLINDNESS)).isNotNull();
  }

  @Test
  void aHarmfulSplashTwoBlocksFromWaterDoesNotFire() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    bench.world.set(12, SignatureBench.Y, 10, "water");
    Loc at = new Loc(bench.world, 10.5D, SignatureBench.Y, 10.5D);
    FakeLiving drowned = drowned(at.x() + 3D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), at);

    assertThat(drowned.effect(BrewTestKit.BLINDNESS)).isNull();
  }

  @Test
  void aHealingSplashInWaterDoesNotFire() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    Loc at = water();
    FakeLiving drowned = drowned(at.x() + 3D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"), at);

    assertThat(drowned.effect(BrewTestKit.BLINDNESS)).isNull();
  }

  @Test
  void noMonsterInReachMisses() {
    InkBottle ink = bench.handler("brewing", "seaborne", AbilitySlot.THIRD, InkBottle.class);
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    Loc at = water();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), at);

    assertThat(bench.ready(ink)).isTrue();
  }

  @Test
  void aPlayerInTheInkIsNotBlinded() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    Loc at = water();
    MutationKit.zombie(bench.world, at.x() + 3D, at.y(), at.z());
    FakePlayer other = bench.platform.player("Swimmer", at.x() + 2D, at.y(), at.z());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), at);

    assertThat(other.effect(BrewTestKit.BLINDNESS)).isNull();
  }

  private FakeLiving drowned(double x, double y, double z) {
    FakeLiving drowned = new FakeLiving(Id.minecraft("drowned"), new Loc(bench.world, x, y, z));
    drowned.trait(EntityTrait.MONSTER);
    return bench.world.add(drowned);
  }

  @Test
  void theInkSheetLiesOnTheWaterAndStopsAtItsBank() {
    bench.ability("brewing", "seaborne", AbilitySlot.THIRD, 3);
    for (int x = 8; x <= 12; x++) {
      for (int z = 8; z <= 12; z++) {
        bench.world.set(x, SignatureBench.Y, z, "water");
      }
    }
    Loc at = new Loc(bench.world, 10.5D, SignatureBench.Y + 1.2D, 10.5D);
    MutationKit.zombie(bench.world, 11.5D, SignatureBench.Y + 1D, 10.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.INK_SPREAD);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH,
        EffectInstance.of(BrewTestKit.BLINDNESS, 600, 0)), at);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().location().y()).isCloseTo(SignatureBench.Y + 0.9D, within(1.0E-9D));
    assertThat(cues.getFirst().location().x()).isCloseTo(10.5D, within(1.0E-9D));
    assertThat(cues.getFirst().args().number("radius", 0D)).isCloseTo(3D, within(1.0E-9D));
    assertThat(cues.getFirst().args().integer("ticks", 0)).isEqualTo(160);
  }

  private Loc water() {
    bench.world.set(10, SignatureBench.Y, 10, "water");
    return new Loc(bench.world, 10.5D, SignatureBench.Y, 10.5D);
  }
}
