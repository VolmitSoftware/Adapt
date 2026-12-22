package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Discovery, second ability: Tide of Knowledge turns collected experience into Tidal Ward. */
class TideOfKnowledgeTest {
  @TempDir
  Path data;

  private SeaBench sea;
  private SeaborneTidalWard ward;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private TideOfKnowledge learn(int level) {
    TideOfKnowledge ability = sea.ability(AbilitySlot.SECOND, level, TideOfKnowledge.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    ward = SeaborneKit.ward();
    return ability;
  }

  private void orb(int amount) {
    sea.bench.adapt.post(new PlayerExpChangeEvent(sea.bench.player, amount));
  }

  private double held() {
    return ward.held(sea.bench.player);
  }

  private double cap() {
    return ward.getCap(sea.bench.player.uuid(), SeaborneKit.wardLevel(sea.bench.player));
  }

  @Test
  void collectedExperienceAddsWardPointsWhileDry() {
    learn(1);
    assertThat(SeaborneKit.wet(sea.bench.player)).isFalse();

    orb(2);

    assertThat(held()).isCloseTo(1D, within(1.0E-9D));
    assertThat(sea.bench.player.absorption()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void theShareGrowsWithTheLevel() {
    learn(3);

    orb(2);

    assertThat(held()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void experienceFillsTheWardThroughTheDamagePause() {
    learn(1);
    orb(2);
    sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 1D,
        FinalDamage.IDENTITY));
    assertThat(ward.paused(sea.bench.player)).isTrue();
    double before = held();

    orb(2);

    assertThat(held()).isGreaterThan(before);
  }

  @Test
  void theWardCapRisesOnlyWhileHoldingThirtyLevels() {
    TideOfKnowledge ability = learn(1);
    sea.bench.player.setLevel(29);
    orb(1);
    double base = cap();

    sea.bench.player.setLevel(30);
    orb(1);

    assertThat(cap()).isCloseTo(base + 4D, within(1.0E-9D));

    sea.bench.player.setLevel(10);
    ability.onTick();
    sea.bench.advance(2);
    assertThat(cap()).isCloseTo(base, within(1.0E-9D));
  }

  @Test
  void theCapBonusGrowsWithTheLevel() {
    learn(3);
    sea.bench.player.setLevel(30);

    orb(1);

    assertThat(cap() - ward.getCap(SeaborneKit.wardLevel(sea.bench.player))).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void pointsAreCappedAtFourPerSecond() {
    learn(3);
    sea.bench.player.setLevel(30);

    orb(100);
    orb(100);

    assertThat(held()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theWardDoesNotDrainForTenSecondsAfterTheLastOrbThenDoes() {
    learn(1);
    orb(4);
    double full = held();
    long now = System.currentTimeMillis();

    ward.refresh(sea.bench.player, now + 9_000L, 1D);
    assertThat(held()).isEqualTo(full);

    ward.refresh(sea.bench.player, now + 11_000L, 1D);
    assertThat(held()).isLessThan(full);
  }

  @Test
  void aZeroOrbGivesNothing() {
    learn(1);

    orb(0);

    assertThat(held()).isZero();
  }

  @Test
  void withoutTheAbilityExperienceFillsNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Leviathan.class, 1);

    orb(10);

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isZero();
  }
}
