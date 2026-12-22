package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Box;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, second ability: Tipped Trident coats the trident and splashes the potion on every hit. */
class TippedTridentTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final double SPACING = 10D;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
    sea.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    sea.bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theCoatSplashesTheFirstHitAndSpendsThePotion() {
    sea.ability(AbilitySlot.SECOND, 1, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(POISON, 200, 0)));
    FakeProjectile trident = sea.throwTrident();
    FakeLiving struck = sea.zombie(3D);
    FakeLiving beside = sea.zombie(4D);
    FakeLiving apart = sea.zombie(6D);

    sea.tridentHit(trident, struck, 4D);
    sea.bench.advance(1);

    assertThat(struck.hasEffect(POISON)).isTrue();
    assertThat(beside.hasEffect(POISON)).isTrue();
    assertThat(beside.effect(POISON).durationTicks()).isLessThan(struck.effect(POISON).durationTicks());
    assertThat(apart.hasEffect(POISON)).isFalse();
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theCoatSpendsOneHitPerTridentHitAndLastsAcrossThrows() {
    sea.ability(AbilitySlot.SECOND, 1, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(POISON, 200, 0)));
    FakeProjectile first = sea.throwTrident();
    List<FakeLiving> zombies = lineOfZombies(8);

    for (int hit = 0; hit < 3; hit++) {
      sea.tridentHit(first, zombies.get(hit), 4D);
    }
    FakeProjectile second = sea.throwTrident();
    for (int hit = 3; hit < 8; hit++) {
      sea.tridentHit(second, zombies.get(hit), 4D);
    }
    sea.bench.advance(1);

    for (int hit = 0; hit < 6; hit++) {
      assertThat(zombies.get(hit).hasEffect(POISON)).as("hit " + hit).isTrue();
    }
    assertThat(zombies.get(6).hasEffect(POISON)).isFalse();
    assertThat(zombies.get(7).hasEffect(POISON)).isFalse();
  }

  @Test
  void theLevelSetsHowManyHitsOneCoatLasts() {
    sea.ability(AbilitySlot.SECOND, 3, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(POISON, 200, 0)));
    FakeProjectile trident = sea.throwTrident();
    List<FakeLiving> zombies = lineOfZombies(13);

    for (FakeLiving zombie : zombies) {
      sea.tridentHit(trident, zombie, 4D);
    }
    sea.bench.advance(1);

    assertThat(zombies.stream().filter((FakeLiving zombie) -> zombie.hasEffect(POISON)).count()).isEqualTo(12L);
    assertThat(zombies.get(12).hasEffect(POISON)).isFalse();
  }

  @Test
  void aHitNeverLeavesAnAreaEffectCloud() {
    sea.ability(AbilitySlot.SECOND, 1, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(POISON, 200, 0)));
    FakeProjectile trident = sea.throwTrident();

    sea.tridentHit(trident, sea.zombie(3D), 4D);
    sea.bench.advance(1);

    assertThat(sea.bench.world.entitiesIn(new Box(-100D, 0D, -100D, 100D, 300D, 100D),
        (EntityRef entity) -> Id.minecraft("area_effect_cloud").equals(entity.type()))).isEmpty();
  }

  @Test
  void instantDamageHitsAPlayerAtMostOnceEveryFourSecondsAtTheFirstLevel() {
    sea.ability(AbilitySlot.SECOND, 3, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(INSTANT_DAMAGE, 1, 1)));
    FakeProjectile trident = sea.throwTrident();
    FakePlayer rival = sea.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    double before = rival.health();

    sea.tridentHit(trident, rival, 4D);
    sea.bench.advance(1);
    double afterFirst = rival.health();
    sea.tridentHit(trident, rival, 4D);
    sea.bench.advance(1);

    assertThat(before - afterFirst).isEqualTo(6D);
    assertThat(rival.health()).isEqualTo(afterFirst);
  }

  @Test
  void instantDamageKeepsItsFullLevelOnAMob() {
    sea.ability(AbilitySlot.SECOND, 3, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid(), EffectInstance.of(INSTANT_DAMAGE, 1, 1)));
    FakeProjectile trident = sea.throwTrident();
    FakeLiving zombie = sea.zombie(3D);
    double before = zombie.health();

    sea.tridentHit(trident, zombie, 4D);
    sea.bench.advance(1);

    assertThat(before - zombie.health()).isEqualTo(12D);
  }

  @Test
  void aThrowWithoutAPotionCoatsNothing() {
    sea.ability(AbilitySlot.SECOND, 3, TippedTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(1);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aPotionSomeoneElseBrewedCoatsNothing() {
    sea.ability(AbilitySlot.SECOND, 3, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(UUID.randomUUID(), EffectInstance.of(POISON, 200, 0)));
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(1);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isFalse();
  }

  private List<FakeLiving> lineOfZombies(int count) {
    List<FakeLiving> zombies = new java.util.ArrayList<>();
    for (int index = 0; index < count; index++) {
      zombies.add(sea.zombie(3D + index * SPACING));
    }
    return zombies;
  }

  private static FakeItem potion(UUID brewer, EffectInstance effect) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effect)));
    Brews.stamp(potion, brewer);
    return potion;
  }
}
