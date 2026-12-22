package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Stealth, first ability: pet bites open the target to an Assassinate hit. */
class FlankingPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillStealth.class, "stealth", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBiteOpensTheTargetForYou() {
    pets.learn(1);
    pets.upgrade("stealth", DeathMark.class, 1);

    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.bench.platform.fx().clear();
    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(retarget(zombie).isCancelled()).isTrue();
    assertThat(pets.player.heardSounds()).isEmpty();
    assertThat(pets.bench.platform.fx().particles()).allSatisfy(particle -> assertThat(particle.viewer()).isEqualTo(pets.player));
    assertThat(pets.bench.platform.fx().particles())
        .filteredOn(particle -> particle.spec().type().equals(Id.minecraft("smoke")))
        .singleElement().satisfies(particle -> assertThat(particle.count()).isOne());
  }

  @Test
  void theSameMobIsOnlyFlankedOncePerGap() {
    pets.learn(3);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.bite(wolf, zombie, 2D);
    pets.bench.advance(10);
    pets.bench.platform.fx().clear();

    pets.bite(wolf, zombie, 2D);
    pets.bench.advance(10);

    assertThat(pets.bench.platform.fx().particles()).isEmpty();
  }

  @Test
  void aBittenMobLosesYouForTheOpening() {
    pets.learn(1);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.bench.platform.host().animals().brainTarget(zombie, pets.player);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);
    pets.bench.advance(1);
    pets.bench.platform.host().animals().tickTargeting(zombie);

    assertThat(zombie.target()).isNull();
    assertThat(retarget(zombie).isCancelled()).isTrue();
  }

  @Test
  void theMobFindsYouAgainOnceTheOpeningEnds() {
    pets.learn(1);
    pets.upgrade("stealth", DeathMark.class, 1);
    pets.handler(FlankingPack.class).getConfig().openMillisByLevel = new long[]{0L, 0L, 0L};
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setTarget(pets.player);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);
    pets.bench.advance(1);

    assertThat(zombie.target()).isNull();
    assertThat(retarget(zombie).isCancelled()).isFalse();
  }

  @Test
  void aWardenKeepsItsTarget() {
    pets.learn(1);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob warden = pets.enemy("warden", 3.5D, 0.5D);
    pets.bench.platform.host().animals().brainTarget(warden, pets.player);

    pets.bite(pets.wolf(1.5D, 0.5D), warden, 2D);
    pets.bench.advance(1);
    pets.bench.platform.host().animals().tickTargeting(warden);

    assertThat(warden.target()).isSameAs(pets.player);
    assertThat(retarget(warden).isCancelled()).isFalse();
  }

  @Test
  void withoutDeathMarkNothingOpens() {
    pets.learn(3);

    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(retarget(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent retarget(PetMob mob) {
    return pets.bench.adapt.post(new EntityTargetEvent(mob, pets.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
