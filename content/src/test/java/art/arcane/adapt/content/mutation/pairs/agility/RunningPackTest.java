package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Taming, second ability: Running Pack paces your pets on a long run. */
class RunningPackTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTopSpeedRunPacesYourWolf() {
    learn(1);
    AgilityMob wolf = wolf();
    AgilityParents.topSpeed(bench);

    AgilityParents.move(bench);

    assertThat(wolf.hasEffect(SPEED)).isTrue();
  }

  @Test
  void aWalkLeavesThePackBehind() {
    learn(3);
    AgilityMob wolf = wolf();

    AgilityParents.move(bench);

    assertThat(wolf.hasEffect(SPEED)).isFalse();
  }

  @Test
  void eachPetFallsInOncePerRunAndNoLayerIsSent() {
    learn(1);
    AgilityMob wolf = wolf();
    AgilityEffects effects = AgilityEffects.watch(bench);
    AgilityParents.topSpeed(bench);
    AgilityParents.move(bench);
    bench.advance(25);

    AgilityParents.move(bench);

    assertThat(effects.cues("running_pack")).singleElement().satisfies((AdaptEffectEvent cue) -> {
      assertThat(cue.entity()).isSameAs(wolf);
      assertThat(cue.args().id("pet", null)).isEqualTo(Id.minecraft("wolf"));
      assertThat(cue.args().flag("voice")).isTrue();
    });
  }

  @Test
  void aRunShowsAtMostThreePets() {
    learn(1);
    for (int i = 0; i < 5; i++) {
      wolf();
    }
    AgilityEffects effects = AgilityEffects.watch(bench);
    AgilityParents.topSpeed(bench);

    AgilityParents.move(bench);

    assertThat(effects.cues("running_pack")).hasSize(3);
  }

  @Test
  void aMovingVictimGetsOneBonusBitePerPetAgainstTheRightMob() {
    learn(3);
    AgilityMob wolf = wolf();
    AgilityMob second = wolf();
    AgilityMob other = AgilityMob.at(bench, "zombie", 2.5D, 5.5D);
    AgilityMob hitter = AgilityMob.at(bench, "husk", 0.5D, 2.5D);
    bench.player.setSprinting(true);
    AgilityParents.struck(bench, hitter);
    assertThat(wolf.target()).isSameAs(hitter);
    assertThat(second.target()).isSameAs(hitter);
    assertThat(wolf.velocity().y()).isPositive();
    double normal = bite(wolf, other);
    assertThat(bite(wolf, hitter)).isEqualTo(normal * 2D);
    assertThat(bite(wolf, hitter)).isEqualTo(normal);
    assertThat(bite(second, hitter)).isEqualTo(normal * 2D);
  }

  @Test
  void coverAndOwnershipAreRespected() {
    learn(3);
    AgilityMob blocked = wolf();
    AgilityMob other = wolf();
    other.setTameOwner(UUID.randomUUID());
    other.moveTo(bench.player.location());
    AgilityMob hitter = AgilityMob.at(bench, "husk", 0.5D, 0.5D);
    bench.world.set(2, SignatureBench.Y, 0, "stone");
    bench.world.set(2, SignatureBench.Y + 1, 0, "stone");
    bench.player.setSprinting(true);
    AgilityParents.struck(bench, hitter);
    assertThat(blocked.target()).isNull();
    assertThat(other.target()).isNull();
  }

  @Test
  void aLostOwnerOrExpiredOrderCannotGrantAHit() {
    learn(3);
    AgilityMob first = wolf();
    AgilityMob second = wolf();
    AgilityMob hitter = AgilityMob.at(bench, "husk", 0.5D, 2.5D);
    bench.player.setSprinting(true);
    AgilityParents.struck(bench, hitter);
    first.setTameOwner(UUID.randomUUID());
    assertThat(bite(first, hitter)).isEqualTo(3D);
    bench.advance(61);
    assertThat(bite(second, hitter)).isEqualTo(3D);
  }

  private double bite(AgilityMob wolf, AgilityMob target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY)).damage();
  }

  private AgilityMob wolf() {
    AgilityMob wolf = AgilityMob.at(bench, "wolf", 4.5D, 0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  private void learn(int level) {
    bench.ability("agility", "taming", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
