package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Chronos, first ability: Mended Hour returns allies to their recent best health. */
class MendedHourTest {
  private static final int FIVE_SECONDS = 100;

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

  private MendedHour mended(int level) {
    bench.ability("brewing", "chronos", AbilitySlot.FIRST, level);
    return bench.handler("brewing", "chronos", AbilitySlot.FIRST, MendedHour.class);
  }

  /** {@code target} takes {@code damage} the way the platform posts it: the event first, then the lost health. */
  private void hurt(LivingRef target, double damage) {
    bench.adapt.post(new EntityDamageEvent(target, DamageCause.MAGIC, Id.minecraft("magic"), damage, FinalDamage.IDENTITY));
    target.setHealth(target.health() - damage);
  }

  private ItemRef healing() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing");
  }

  private void splash(LivingRef... hit) {
    BrewTestKit.splash(bench, healing(), bench.player.location(), hit);
  }

  private void drink() {
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "healing"));
  }

  @Test
  void aPetGetsTheFullDifferenceBack() {
    mended(1);
    FakeLiving wolf = BrewTestKit.pet(bench, 1.5D);
    double full = wolf.health();
    hurt(wolf, 12D);

    splash(wolf);

    assertThat(wolf.health()).isCloseTo(full, within(1.0E-9D));
  }

  @Test
  void aPlayerGetsHalfOfTheLostHealthBack() {
    mended(1);
    hurt(bench.player, 12D);

    drink();

    assertThat(bench.player.health()).isCloseTo(20D - 6D, within(1.0E-9D));
  }

  @Test
  void aPlayerNeverGetsMoreThanEightBack() {
    mended(3);
    hurt(bench.player, 18D);

    drink();

    assertThat(bench.player.health()).isCloseTo(2D + 8D, within(1.0E-9D));
  }

  @Test
  void anEnemyInTheSplashGetsNothingFromTheRewind() {
    mended(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    hurt(zombie, 10D);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MENDED_HOUR);

    splash(zombie);

    assertThat(zombie.health()).isCloseTo(zombie.maxHealth() - 10D, within(1.0E-9D));
    assertThat(cues).isEmpty();
  }

  @Test
  void harmfulEffectsGainedInTheWindowAreCleared() {
    mended(1);
    hurt(bench.player, 4D);
    EffectInstance wither = EffectInstance.of(BrewTestKit.WITHER, 400, 0);
    bench.player.addEffect(wither);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, BrewTestKit.WITHER, null, wither,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.ATTACK));

    drink();

    assertThat(bench.player.hasEffect(BrewTestKit.WITHER)).isFalse();
  }

  @Test
  void harmfulEffectsFromBeforeTheWindowStay() {
    mended(1);
    EffectInstance wither = EffectInstance.of(BrewTestKit.WITHER, 2_000, 0);
    bench.player.addEffect(wither);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, BrewTestKit.WITHER, null, wither,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.ATTACK));
    bench.advance(FIVE_SECONDS);
    hurt(bench.player, 4D);

    drink();

    assertThat(bench.player.hasEffect(BrewTestKit.WITHER)).isTrue();
  }

  @Test
  void aTargetAtZeroHealthIsNotBroughtBack() {
    mended(1);
    FakeLiving wolf = BrewTestKit.pet(bench, 1.5D);
    hurt(wolf, 12D);
    wolf.setHealth(0D);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MENDED_HOUR);

    splash(wolf);

    assertThat(wolf.health()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aWindowLevelScalesHowFarBackItReads() {
    mended(1);
    hurt(bench.player, 12D);
    bench.advance(80);
    double before = bench.player.health();

    drink();

    assertThat(bench.player.health()).isCloseTo(before, within(1.0E-9D));
  }

  @Test
  void theTopLevelReadsFiveSecondsBack() {
    mended(3);
    hurt(bench.player, 12D);
    bench.advance(80);
    double before = bench.player.health();

    drink();

    assertThat(bench.player.health()).isGreaterThan(before + 5D);
  }

  @Test
  void aSecondPotionInsideTheCooldownRewindsNothing() {
    MendedHour hour = mended(1);
    hurt(bench.player, 12D);
    drink();
    hurt(bench.player, 6D);
    double hurt = bench.player.health();

    drink();

    assertThat(bench.player.health()).isCloseTo(hurt, within(1.0E-9D));
    assertThat(bench.ready(hour)).isFalse();
  }

  @Test
  void theCooldownShortensFromTwentySecondsToTwelve() {
    MendedHour hour = mended(1);

    assertThat(hour.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(hour.cooldownMillis(2)).isEqualTo(15_000L);
    assertThat(hour.cooldownMillis(3)).isEqualTo(12_000L);
  }

  @Test
  void aPotionSomeoneElseBrewedDoesNothing() {
    mended(1);
    hurt(bench.player, 12D);

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("healing")));

    assertThat(bench.player.health()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aMendSendsItsCue() {
    mended(1);
    hurt(bench.player, 12D);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MENDED_HOUR);

    drink();

    assertThat(cues).hasSize(1);
  }
}
