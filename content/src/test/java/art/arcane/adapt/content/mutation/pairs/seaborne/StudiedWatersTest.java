package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Discovery, third ability: Studied Waters adds Field Notes damage to thrown hits on water mobs. */
class StudiedWatersTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownHitOnADrownedAddsHalfAgainTheBankedBonus() {
    StudiedWaters ability = sea.ability(AbilitySlot.THIRD, 1, StudiedWaters.class);
    sea.bench.upgrade("discovery", ExplorersLuck.class, 1);
    FakeLiving drowned = drowned();
    SpeciesNotes.record(ability.getPlayer(sea.bench.player), drowned.type(), 2D, 10D);

    EntityDamageByEntityEvent hit = sea.tridentHit(sea.throwTrident(), drowned, 4D);

    assertThat(hit.damage()).isEqualTo(7D);
  }

  @Test
  void zombiesAreNotWaterMobs() {
    StudiedWaters ability = sea.ability(AbilitySlot.THIRD, 3, StudiedWaters.class);
    sea.bench.upgrade("discovery", ExplorersLuck.class, 1);
    FakeLiving zombie = sea.zombie(3D);
    SpeciesNotes.record(ability.getPlayer(sea.bench.player), zombie.type(), 2D, 10D);

    assertThat(sea.tridentHit(sea.throwTrident(), zombie, 4D).damage()).isEqualTo(6D);
  }

  @Test
  void withoutFieldNotesTheHitStaysWhole() {
    StudiedWaters ability = sea.ability(AbilitySlot.THIRD, 3, StudiedWaters.class);
    FakeLiving drowned = drowned();
    SpeciesNotes.record(ability.getPlayer(sea.bench.player), drowned.type(), 2D, 10D);

    assertThat(sea.tridentHit(sea.throwTrident(), drowned, 4D).damage()).isEqualTo(4D);
  }

  private FakeLiving drowned() {
    return sea.bench.world.add(new FakeLiving(Id.minecraft("drowned"), new Loc(sea.bench.world, 3.5D, SignatureBench.Y, 0.5D)));
  }
}
