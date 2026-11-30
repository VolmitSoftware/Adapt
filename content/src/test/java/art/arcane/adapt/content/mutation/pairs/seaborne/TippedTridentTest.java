package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, second ability: Tipped Trident doses targets with the off hand potion. */
class TippedTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private static final Id POISON = Id.minecraft("poison");

  @Test
  void theDippedTridentPoisonsTwoHitsAtTheFirstLevel() {
    sea.ability(AbilitySlot.SECOND, 1, TippedTrident.class);
    sea.bench.player.inventory().setOffHand(potion(sea.bench.player.uuid()));
    FakeProjectile trident = sea.throwTrident();
    FakeLiving first = sea.zombie(3D);
    FakeLiving second = sea.zombie(4D);
    FakeLiving third = sea.zombie(5D);

    sea.tridentHit(trident, first, 4D);
    sea.tridentHit(trident, second, 4D);
    sea.tridentHit(trident, third, 4D);
    sea.bench.advance(1);

    assertThat(first.hasEffect(POISON)).isTrue();
    assertThat(second.hasEffect(POISON)).isTrue();
    assertThat(third.hasEffect(POISON)).isFalse();
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isTrue();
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
    sea.bench.player.inventory().setOffHand(potion(UUID.randomUUID()));
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(1);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isFalse();
  }

  private FakeItem potion(UUID brewer) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(POISON, 200, 0))));
    Brews.stamp(potion, brewer);
    return potion;
  }
}
