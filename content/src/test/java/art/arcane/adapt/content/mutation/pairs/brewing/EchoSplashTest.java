package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Chronos, second ability: Echo Splash breaks your splash a second time two seconds later. */
class EchoSplashTest {
  private static final Id ECHO_CUE = BrewingDeclarations.Cues.ECHO_SPLASH;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillChronos.class));
    BrewTestKit.registries(bench.platform);
    bench.platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void echo(int level) {
    bench.ability("brewing", "chronos", AbilitySlot.SECOND, level);
    bench.handler("brewing", "chronos", AbilitySlot.SECOND, EchoSplash.class);
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
  }

  private ItemRef harming() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0));
  }

  private ItemRef healing() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(Brews.INSTANT_HEALTH, 1, 0));
  }

  @Test
  void theSplashEchoesTwoSecondsLaterAtTwoThirdsOfTheLength() {
    echo(1);
    FakeLiving zombie = zombie();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(39);
    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
    bench.advance(2);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 594, 0));
  }

  @Test
  void theTopLevelEchoesTheFullLength() {
    echo(3);
    FakeLiving zombie = zombie();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 900, 0));
  }

  @Test
  void aHealingEchoHealsTheThrowerStandingInIt() {
    echo(1);
    bench.player.setHealth(10D);

    BrewTestKit.splash(bench, healing(), bench.player.location(), bench.player);
    bench.advance(41);

    assertThat(bench.player.health()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHealingEchoHealsInFull() {
    echo(3);
    bench.player.setHealth(10D);

    BrewTestKit.splash(bench, healing(), bench.player.location(), bench.player);
    bench.advance(41);

    assertThat(bench.player.health()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void aHarmingEchoHurtsMobsButNeverTheThrower() {
    echo(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, harming(), bench.player.location(), zombie);
    bench.advance(41);

    assertThat(bench.player.health()).isCloseTo(bench.player.maxHealth(), within(1.0E-9D));
    assertThat(zombie.health()).isCloseTo(zombie.maxHealth() - 3D, within(1.0E-9D));
  }

  @Test
  void anEchoNeverBreaksAgainOrPostsASplash() {
    echo(3);
    FakeLiving zombie = zombie();
    AtomicInteger splashes = new AtomicInteger();
    bench.adapt.bus().register(new Object(), PotionSplashEvent.class, (PotionSplashEvent event) -> splashes.incrementAndGet());

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(41);
    zombie.removeEffect(BrewTestKit.POISON);
    bench.advance(200);

    assertThat(splashes.get()).isEqualTo(1);
    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void aSplashSomeoneElseBrewedDoesNotEcho() {
    echo(3);
    FakeLiving zombie = zombie();

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")), zombie.location(), zombie);
    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theEchoLeavesAPlayerWhereFightingIsOffUnharmed() {
    echo(1);
    FakeLiving zombie = zombie();
    FakePlayer bystander = bench.platform.player("Bystander", 4.5D, SignatureBench.Y, 1.5D);

    BrewTestKit.withoutPvp(() -> {
      BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
      bench.advance(41);
    });

    assertThat(bystander.effect(BrewTestKit.POISON)).isNull();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void theRingShowsOneSecondBeforeTheEcho() {
    echo(1);
    FakeLiving zombie = zombie();
    List<?> rings = BrewTestKit.cues(bench, ECHO_CUE);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(19);
    assertThat(rings).isEmpty();
    bench.advance(2);

    assertThat(rings).hasSize(1);
  }
}
