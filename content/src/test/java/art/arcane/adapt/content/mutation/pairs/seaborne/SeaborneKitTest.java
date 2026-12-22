package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridentMastery;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What the Seaborne abilities read on a mutated line: kept originals, lent sources, throws and jets. */
class SeaborneKitTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void keptOriginalsWorkAtLevelOneAndSourcesWaitForTheirUpgrade() {
    sea.mutateOnly();

    assertThat(SeaborneKit.level(sea.bench.player, SeaborneInkVeil.ID)).isEqualTo(1);
    assertThat(SeaborneKit.level(sea.bench.player, SeaborneHydroJet.ID)).isZero();
    assertThat(SeaborneKit.stormLevel(sea.bench.player)).isZero();
  }

  @Test
  void maelstromLendsItsSources() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    assertThat(SeaborneKit.stormLevel(sea.bench.player)).isPositive();
    assertThat(SeaborneKit.level(sea.bench.player, SeaborneTridentMastery.ID)).isPositive();
  }

  @Test
  void aSneakWhileSwimmingAtJetSpeedIsAJetWithMaelstrom() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    PlayerToggleSneakEvent jet = sea.jet();

    assertThat(SeaborneKit.jetted(jet)).isTrue();
  }

  @Test
  void aThrownTridentNamesItsThrower() {
    sea.mutateOnly();

    FakeProjectile trident = sea.throwTrident();

    assertThat(SeaborneKit.thrower(trident)).isSameAs(sea.bench.player);
  }

  @Test
  void jetChargesAreSpentAllOrNothingAndRefundedUpToTheMaximum() {
    sea.mutateOnly();
    assertThat(SeaborneKit.spendJet(sea.bench.player, 1)).isFalse();
    assertThat(SeaborneKit.refundJet(sea.bench.player, 1)).isZero();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    Maelstrom maelstrom = Maelstrom.instance();
    int full = maelstrom.charges(sea.bench.player);
    assertThat(full).isPositive();

    assertThat(SeaborneKit.spendJet(sea.bench.player, full + 1)).isFalse();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full);
    assertThat(SeaborneKit.spendJet(sea.bench.player, 2)).isTrue();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full - 2);

    assertThat(SeaborneKit.refundJet(sea.bench.player, 5)).isEqualTo(2);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(full);
    assertThat(SeaborneKit.refundJet(sea.bench.player, 1)).isZero();
  }

  @Test
  void wardPointsAreAddedUpToTheCapIncludingCapBonuses() {
    sea.mutateOnly();
    assertThat(SeaborneKit.addWard(sea.bench.player, 2D)).isZero();
    sea.bench.upgrade("seaborne", Leviathan.class, 1);

    double first = SeaborneKit.addWard(sea.bench.player, 2D);
    double rest = SeaborneKit.addWard(sea.bench.player, 1000D);
    assertThat(first).isPositive();
    assertThat(first + rest).isEqualTo(SeaborneKit.ward().getCap(sea.bench.player.uuid(), SeaborneKit.wardLevel(sea.bench.player)));
    assertThat(SeaborneKit.addWard(sea.bench.player, 1D)).isZero();

    SeaborneKit.ward().capBonus(sea.bench.player.uuid(), Id.adapt("test/bonus"), 4D);
    assertThat(SeaborneKit.addWard(sea.bench.player, 1000D)).isEqualTo(4D);
  }

  @Test
  void aBoltRefusesTheCasterAndLandsOnAHostile() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving zombie = sea.zombie(3D);

    assertThat(SeaborneKit.bolt(sea.bench.player, sea.bench.player, 3D)).isFalse();
    assertThat(SeaborneKit.bolt(sea.bench.player, zombie, 3D)).isTrue();
  }

  @Test
  void aBoltRefusesAFarmedMobAndThePlayersPet() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving farmed = sea.zombie(3D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    SeaMob wolf = sea.bench.world.add(new SeaMob(Id.minecraft("wolf"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(sea.bench.player.uuid());

    assertThat(SeaborneKit.bolt(sea.bench.player, farmed, 3D)).isFalse();
    assertThat(SeaborneKit.bolt(sea.bench.player, wolf, 3D)).isFalse();
    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void aJetFollowerRunsOncePerTickUntilItStops() {
    sea.mutateOnly();
    List<Integer> ticks = new ArrayList<>();

    SeaborneKit.followJet(sea.bench.player, 5, (int tick) -> {
      ticks.add(tick);
      return tick < 3;
    });
    sea.bench.advance(10);

    assertThat(ticks).containsExactly(1, 2, 3);
  }

  @Test
  void anInkFieldBlindsHostilesDropsTheirTargetAndVetoesRetargeting() {
    try (FakeFields fields = FakeFields.install()) {
      sea.mutateOnly();
      SeaborneInkVeil veil = PairAbility.owned(SeaborneInkVeil.ID, SeaborneInkVeil.class);
      SeaMob monster = sea.monster(2D);
      monster.setTarget(sea.bench.player);
      Loc center = sea.bench.player.location();

      assertThat(veil.inkField(sea.bench.player, center, 4D, 60, 100)).isTrue();
      for (FakeFields.Opened field : fields.active()) {
        field.spec().onEnter().accept(field, monster);
      }

      assertThat(monster.hasEffect(Id.minecraft("blindness"))).isTrue();
      assertThat(monster.target()).isNull();
      assertThat(sea.bench.adapt.post(new EntityTargetEvent(monster, sea.bench.player,
          EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
    }
  }

  @Test
  void anInkFieldDrawsNothingWhereFieldsAreNotDrawn() {
    sea.mutateOnly();
    SeaborneInkVeil veil = PairAbility.owned(SeaborneInkVeil.ID, SeaborneInkVeil.class);

    assertThat(veil.inkField(sea.bench.player, sea.bench.player.location(), 4D, 60, 100)).isFalse();
  }
}
