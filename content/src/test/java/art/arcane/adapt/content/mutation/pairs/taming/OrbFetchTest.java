package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Enchanting, second ability: wolves bring far experience orbs. */
class OrbFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillEnchanting.class, "enchanting", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theCarriedOrbShowsInTheMouthAndIsHandedOver() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    pets.bench.world.add(new PetOrb(spot, 7));
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.handler(OrbFetch.class).onTick();
      pets.bench.advance(1);
      trip(wolf, spot);

      List<TamingCueSpy.Sent> carried = cues.named("orb_carry");
      assertThat(carried).hasSize(1);
      assertThat(carried.getFirst().args().integer("points", 0)).isEqualTo(7);
      assertThat(carried.getFirst().attach().ends()).isEqualTo(1);
      List<TamingCueSpy.Sent> delivered = cues.named("orb_deliver");
      assertThat(delivered).hasSize(1);
      assertThat(delivered.getFirst().args().entity("to", null)).isEqualTo(pets.player.uuid());
    }
  }

  @Test
  void anIdleWolfCarriesAFarOrbBack() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    PetOrb orb = pets.bench.world.add(new PetOrb(spot, 7));
    int before = pets.player.totalExperience();

    pets.handler(OrbFetch.class).onTick();
    pets.bench.advance(1);
    assertThat(wolf.pathedTo()).isEqualTo(spot);
    trip(wolf, spot);

    assertThat(orb.isValid()).isFalse();
    assertThat(pets.player.totalExperience()).isEqualTo(before + 7);
  }

  @Test
  void anOrbBesideYouIsLeftAlone() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.add(new PetOrb(new Loc(pets.bench.world, 1.5D, 61D, 0.5D), 7));

    pets.handler(OrbFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  private void trip(PetMob wolf, Loc spot) {
    wolf.moveTo(spot);
    pets.bench.advance(5);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
  }
}
