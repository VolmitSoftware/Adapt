package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, third ability: Cloudburst turns a splash potion you brewed into a raincloud. */
class CloudburstTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final int ROUND_TICKS = 61;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
    sea.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    sea.bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
    sea.bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSplashWaterBottleOpensNoCloud() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakeLiving zombie = sea.zombie(2D);

    splash(sea.bench.player.location().add(0D, 0D, 0D), new EffectInstance[0]);
    sea.bench.advance(ROUND_TICKS);

    assertThat(SeaborneWet.isRainingOn(sea.bench.player)).isFalse();
    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aPotionSomeoneElseBrewedOpensNoCloud() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakeItem bought = potion(new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});
    Brews.stamp(bought, UUID.randomUUID());

    post(bought, sea.bench.player.location());

    assertThat(SeaborneWet.isRainingOn(sea.bench.player)).isFalse();
  }

  @Test
  void theCloudCountsAsRainForTheOwnerAndAlliesInsideOnly() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakePlayer ally = sea.bench.platform.player("Ally", 3.5D, SignatureBench.Y, 0.5D);
    FakePlayer stranger = sea.bench.platform.player("Stranger", 2.5D, SignatureBench.Y, 0.5D);
    FakePlayer far = sea.bench.platform.player("Far", 30.5D, SignatureBench.Y, 0.5D);
    sea.bench.player.addTeammate(ally);
    sea.bench.player.addTeammate(far);

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});

    assertThat(SeaborneWet.isRainingOn(sea.bench.player)).isTrue();
    assertThat(SeaborneWet.isRainingOn(ally)).isTrue();
    assertThat(SeaborneWet.isRainingOn(stranger)).isFalse();
    assertThat(SeaborneWet.isRainingOn(far)).isFalse();
  }

  @Test
  void theFirstLevelCloudStopsShortOfSixAndAHalfBlocks() {
    assertThat(rainedAt(1)).isFalse();
  }

  @Test
  void theThirdLevelCloudReachesSixAndAHalfBlocks() {
    assertThat(rainedAt(3)).isTrue();
  }

  @Test
  void harmfulEffectsFallOnHostilesAgainAtHalfLengthAndInstantOnesNeverRepeat() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakeLiving zombie = sea.zombie(2D);
    double before = zombie.health();

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(POISON, 400, 0),
        EffectInstance.of(INSTANT_DAMAGE, 1, 1)});
    sea.bench.advance(ROUND_TICKS);
    sea.bench.advance(ROUND_TICKS);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(200);
    assertThat(zombie.health()).isEqualTo(before);
    assertThat(sea.bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void harmfulReapplicationSkipsTheOwnerAndTeammates() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakePlayer ally = sea.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    sea.bench.player.addTeammate(ally);
    FakeLiving zombie = sea.zombie(2D);

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(POISON, 400, 0)});
    sea.bench.advance(ROUND_TICKS);

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(sea.bench.player.hasEffect(POISON)).isFalse();
    assertThat(ally.hasEffect(POISON)).isFalse();
  }

  @Test
  void helpfulReapplicationReachesTheOwnerAndAlliesButNotMobs() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakePlayer ally = sea.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    sea.bench.player.addTeammate(ally);
    FakeLiving zombie = sea.zombie(3D);

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});
    sea.bench.advance(ROUND_TICKS);

    assertThat(sea.bench.player.effect(REGENERATION).durationTicks()).isEqualTo(200);
    assertThat(ally.hasEffect(REGENERATION)).isTrue();
    assertThat(zombie.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void aSecondSplashInsideTheCooldownOpensNothing() {
    sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    FakePlayer far = sea.bench.platform.player("Far", 40.5D, SignatureBench.Y, 0.5D);
    far.addTeammate(sea.bench.player);
    sea.bench.player.addTeammate(far);

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});
    splash(far.location(), new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});

    assertThat(SeaborneWet.isRainingOn(far)).isFalse();
  }

  @Test
  void theCloudEndsWhenItsTimeIsUp() throws InterruptedException {
    Cloudburst ability = sea.ability(AbilitySlot.THIRD, 1, Cloudburst.class);
    ability.getConfig().durationMillisByLevel = new long[]{1L, 1L, 1L};
    FakeLiving zombie = sea.zombie(2D);

    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(POISON, 400, 0)});
    Thread.sleep(10L);
    sea.bench.advance(ROUND_TICKS);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(SeaborneWet.isRainingOn(sea.bench.player)).isFalse();
  }

  private boolean rainedAt(int level) {
    FakePlayer ally = sea.bench.platform.player("Ally", 6.5D, SignatureBench.Y, 0.5D);
    sea.bench.player.addTeammate(ally);
    sea.ability(AbilitySlot.THIRD, level, Cloudburst.class);
    splash(sea.bench.player.location(), new EffectInstance[]{EffectInstance.of(REGENERATION, 400, 0)});
    return SeaborneWet.isRainingOn(ally);
  }

  private void splash(Loc at, EffectInstance[] effects) {
    post(potion(effects), at);
  }

  private void post(FakeItem potion, Loc at) {
    FakeProjectile thrown = new FakeProjectile(Id.minecraft("splash_potion"), at);
    thrown.setShooter(sea.bench.player);
    thrown.setItem(potion);
    sea.bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), Map.of()));
  }

  private FakeItem potion(EffectInstance[] effects) {
    FakeItem potion = FakeItem.of("splash_potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effects)));
    Brews.stamp(potion, sea.bench.player.uuid());
    return potion;
  }
}
