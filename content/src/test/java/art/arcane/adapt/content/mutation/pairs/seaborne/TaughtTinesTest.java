package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Discovery, third ability: Taught Tines adds the Field Notes bonus several times over to thrown hits. */
class TaughtTinesTest {
  private static final double BASE = 4D;
  private static final double CRIT = 1.5D;

  @TempDir
  Path data;

  private SeaBench sea;
  private DiscoveryFieldNotes notes;
  private TaughtTines ability;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private TaughtTines learn(int level) {
    ability = sea.ability(AbilitySlot.THIRD, level, TaughtTines.class);
    sea.bench.upgrade("discovery", ExplorersLuck.class, 1);
    notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    return ability;
  }

  private void study(Id species) {
    SpeciesNotes.record(ability.getPlayer(sea.bench.player), species, 0.4D, 10D);
  }

  private double throwAt(FakeLiving target) {
    return sea.tridentHit(sea.throwTrident(), target, BASE).damage();
  }

  private double bonus(FakeLiving target) {
    return notes.bonus(sea.bench.player, target.type());
  }

  @Test
  void aStudiedLandSpeciesTakesTheBankedBonusTwiceOverAtLevelOne() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);
    study(zombie.type());
    double banked = bonus(zombie);
    assertThat(banked).isPositive();

    assertThat(throwAt(zombie)).isCloseTo((BASE + banked * 2D) * CRIT, within(1.0E-9D));
  }

  @Test
  void theMultiplierGrowsWithTheLevel() {
    learn(3);
    FakeLiving zombie = sea.zombie(3D);
    study(zombie.type());
    double banked = bonus(zombie);

    assertThat(throwAt(zombie)).isCloseTo((BASE + banked * 3D) * CRIT, within(1.0E-9D));
  }

  @Test
  void onlyTheFirstThrownHitOfAFightIsCritical() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);
    study(zombie.type());
    double banked = bonus(zombie);

    throwAt(zombie);

    assertThat(throwAt(zombie)).isCloseTo(BASE + banked * 2D, within(1.0E-9D));
  }

  @Test
  void aSecondCreatureOfTheSpeciesStartsItsOwnFight() {
    learn(1);
    FakeLiving first = sea.zombie(3D);
    FakeLiving second = sea.zombie(4D);
    study(first.type());
    double banked = bonus(first);

    throwAt(first);

    assertThat(throwAt(second)).isCloseTo((BASE + banked * 2D) * CRIT, within(1.0E-9D));
  }

  @Test
  void anUnstudiedSpeciesTakesNoBonusAndNoCritical() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);

    assertThat(throwAt(zombie)).isEqualTo(BASE);
    assertThat(throwAt(zombie)).isEqualTo(BASE);
  }

  @Test
  void playersGetNoBonus() {
    learn(3);
    FakeLiving zombie = sea.zombie(3D);
    study(zombie.type());
    FakePlayer rival = sea.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    study(rival.type());

    assertThat(sea.tridentHit(sea.throwTrident(), rival, BASE).damage()).isEqualTo(BASE);
  }

  @Test
  void aMeleeHitIsLeftAlone() {
    learn(3);
    FakeLiving zombie = sea.zombie(3D);
    study(zombie.type());

    EntityDamageByEntityEvent hit = sea.punch(zombie, BASE);

    assertThat(hit.damage()).isCloseTo(BASE + bonus(zombie), within(1.0E-9D));
  }
}
