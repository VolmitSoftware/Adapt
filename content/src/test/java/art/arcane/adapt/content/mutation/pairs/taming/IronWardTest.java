package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Taming leading Golemancy, third ability: golems stand over your pets and hurt pets heal beside them. */
class IronWardTest {
  @TempDir
  Path data;

  private PetBench pets;
  private GolemYard yard;
  private Clock clock;

  /** A wall clock that only moves when told to. */
  private static final class Clock implements AdaptClock {
    private long millis = System.currentTimeMillis();

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillGolemancy.class, "golemancy", AbilitySlot.THIRD);
    yard = new GolemYard(pets);
    clock = new Clock();
    TestCores.setField(pets.bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    yard.close();
    pets.close();
  }

  private void hit(PetMob pet, PetMob attacker) {
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pet, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);
  }

  private void hurt(PetMob pet, double health) {
    pet.setHealth(health);
  }

  @Test
  void aHitOnAPetNearAGolemTauntsTheAttackerOntoIt() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);

    assertThat(vindicator.target()).isSameAs(golem.body());
    ArgumentCaptor<Long> until = ArgumentCaptor.forClass(Long.class);
    verify(golem.brain()).command(org.mockito.ArgumentMatchers.eq(vindicator), until.capture());
    assertThat(until.getValue() - clock.millis).isEqualTo(5_000L);
  }

  @Test
  void aHigherLevelHoldsTheAttackerLonger() {
    pets.learn(3);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);

    ArgumentCaptor<Long> until = ArgumentCaptor.forClass(Long.class);
    verify(golem.brain()).command(org.mockito.ArgumentMatchers.eq(vindicator), until.capture());
    assertThat(until.getValue() - clock.millis).isEqualTo(9_000L);
  }

  @Test
  void withNoGolemInRangeNothingHappens() {
    pets.learn(1);
    GolemYard.Placed far = yard.golem(30.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);

    assertThat(vindicator.target()).isNull();
    verify(far.brain(), never()).command(any(), anyLong());
  }

  @Test
  void theGolemIsNeverTeleportedOffItsPost() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    Loc post = golem.body().location();
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);
    pets.bench.advance(200);

    assertThat(golem.body().location().position()).isEqualTo(post.position());
  }

  @Test
  void theTauntIsTimedSoTheGolemResumesItsPost() {
    pets.learn(2);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);

    ArgumentCaptor<Long> until = ArgumentCaptor.forClass(Long.class);
    verify(golem.brain()).command(org.mockito.ArgumentMatchers.eq(vindicator), until.capture());
    assertThat(until.getValue()).isEqualTo(clock.millis + 7_000L);
  }

  @Test
  void theSameAttackerIsTauntedOncePerGate() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob vindicator = pets.enemy("vindicator", 2.5D, 0.5D);

    hit(wolf, vindicator);
    hit(wolf, vindicator);
    verify(golem.brain(), org.mockito.Mockito.times(1)).command(any(), anyLong());

    clock.millis += 5_001L;
    hit(wolf, vindicator);
    verify(golem.brain(), org.mockito.Mockito.times(2)).command(any(), anyLong());
  }

  @Test
  void playersAreNotTaunted() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);

    pets.bench.adapt.post(new EntityDamageByEntityEvent(wolf, pets.player, pets.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
    pets.bench.advance(2);

    verify(golem.brain(), never()).command(any(), anyLong());
  }

  @Test
  void yourOwnPetsAndGolemsAreNeverTheTarget() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    PetMob other = pets.wolf(2.5D, 0.5D);

    hit(wolf, other);

    assertThat(other.target()).isNull();
    verify(golem.brain(), never()).command(any(), anyLong());
  }

  @Test
  void aHurtPetBesideAGolemRegeneratesByLevel() {
    pets.learn(1);
    GolemYard.Placed golem = yard.golem(2.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    hurt(wolf, 6D);

    pets.handler(IronWard.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.health()).isEqualTo(8D);
    assertThat(golem.body().health()).isEqualTo(20D);
  }

  @Test
  void aHigherLevelRegeneratesMore() {
    pets.learn(3);
    yard.golem(2.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    hurt(wolf, 6D);

    pets.handler(IronWard.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void aPetAtHalfHealthOrMoreIsLeftAlone() {
    pets.learn(1);
    yard.golem(2.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    hurt(wolf, 10D);

    pets.handler(IronWard.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void aHurtPetBeyondFourBlocksOfAGolemDoesNotHeal() {
    pets.learn(1);
    yard.golem(6.5D, 0.5D);
    PetMob wolf = pets.wolf(0.5D, 0.5D);
    hurt(wolf, 6D);

    pets.handler(IronWard.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.health()).isEqualTo(6D);
  }

  @Test
  void aWildCreatureBesideAGolemIsNotHealed() {
    pets.learn(1);
    yard.golem(2.5D, 0.5D);
    PetMob wolf = pets.animal("wolf", 0.5D, 0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    hurt(wolf, 6D);

    pets.handler(IronWard.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.health()).isEqualTo(6D);
    assertThat(wolf.attributeValue(Attributes.MAX_HEALTH)).isEqualTo(20D);
  }
}
