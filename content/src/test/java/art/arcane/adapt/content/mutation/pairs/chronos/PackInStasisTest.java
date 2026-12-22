package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Taming, second ability: Pack in Stasis makes pet bites on pinned mobs hit harder. */
class PackInStasisTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void yourPetBitesAPinnedMobHarder() {
    learn(1);
    StasisBench.cast(bench, 2.6D, SignatureBench.Y, 0.6D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.6D, SignatureBench.Y, 0.6D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(6D);
  }

  @Test
  void theTopLevelAddsSevenDamage() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(10D);
  }

  @Test
  void someoneElsesPetBitesPlain() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(UUID.randomUUID())).damage()).isEqualTo(3D);
  }

  @Test
  void aMobOutsideTheFieldIsBittenPlain() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(3D);
  }

  @Test
  void theBiteMarksTheFlankFacingThePetInsteadOfTheStopFleck() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving wolf = pet(bench.player.uuid());
    List<AdaptEffectEvent> cues = events(AdaptEffectEvent.Type.CUE);

    bite(zombie, wolf);

    assertThat(cues).noneMatch((AdaptEffectEvent event) -> ChronosCues.FREEZE.equals(event.cue()));
    assertThat(cues).filteredOn((AdaptEffectEvent event) -> PackInStasis.BITE.equals(event.cue())).singleElement()
        .satisfies((AdaptEffectEvent event) -> {
          assertThat(event.args().number("radius", 0D)).isEqualTo(0.3D);
          assertThat(event.args().id("pet", null)).isEqualTo(Id.minecraft("wolf"));
          assertThat(event.args().vector("direction", Vec3.ZERO).x()).isCloseTo(1D, within(1.0E-6D));
          assertThat(event.location().x()).isLessThan(zombie.location().x());
        });
  }

  @Test
  void theBiteSoundFollowsThePetsSpecies() {
    assertThat(PackInStasis.speciesBite(Id.minecraft("wolf"))).isEqualTo(Id.minecraft("entity.wolf.growl"));
    assertThat(PackInStasis.speciesBite(Id.minecraft("cat"))).isEqualTo(Id.minecraft("entity.cat.hiss"));
    assertThat(PackInStasis.speciesBite(Id.minecraft("parrot"))).isEqualTo(Id.minecraft("entity.fox.bite"));
  }

  @Test
  void onlyYourOwnPetsInTheFieldLeavePrintsAndTheyEndWithIt() {
    learn(1);
    FakeLiving mine = pet(bench.player.uuid());
    FakeLiving theirs = pet(UUID.randomUUID());
    List<AdaptEffectEvent> attached = events(AdaptEffectEvent.Type.ATTACH);

    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(attached).filteredOn((AdaptEffectEvent event) -> PackInStasis.FREE.equals(event.cue()))
        .extracting(AdaptEffectEvent::entity).containsExactly(mine);
    assertThat(theirs).isNotNull();
  }

  private List<AdaptEffectEvent> events(AdaptEffectEvent.Type type) {
    List<AdaptEffectEvent> events = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == type) {
        events.add(event);
      }
    });
    return events;
  }

  private void learn(int level) {
    bench.ability("chronos", "taming", AbilitySlot.SECOND, level);
    bench.handler("chronos", "taming", AbilitySlot.SECOND, PackInStasis.class);
  }

  private FakeLiving pet(UUID owner) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D));
    wolf.setTameOwner(owner);
    return bench.world.add(wolf);
  }

  private EntityDamageByEntityEvent bite(FakeLiving target, FakeLiving pet) {
    return StasisBench.hit(bench, target, pet, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D);
  }
}
