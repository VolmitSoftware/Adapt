package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Blocking, second ability: Riposte Bash cuts and throws back the ring around the riposte hit. */
class RiposteBashTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillBlocking.class, "blocking", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aRiposteCutsAndShovesTheMobBesideYou() {
    swords.ability(1);
    assertThat(swords.handler(RiposteBash.class)).isNotNull();
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);
    swords.armByBlock();

    EntityDamageByEntityEvent hit = swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(side.velocity().x()).isGreaterThan(0D);
    assertThat(side.damageTaken()).isCloseTo(0.4D * hit.finalDamage(), within(1.0E-6D));
  }

  @Test
  void theSplashShareGrowsWithTheLevel() {
    swords.ability(3);
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);
    swords.armByBlock();

    EntityDamageByEntityEvent hit = swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(side.damageTaken()).isCloseTo(0.8D * hit.finalDamage(), within(1.0E-6D));
  }

  @Test
  void theRadiusGrowsWithTheLevel() {
    FakeLiving far = MutationKit.zombie(swords.bench.world, 3.8D, 61D, 0.5D);
    swords.ability(1);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);
    assertThat(far.damageTaken()).isZero();
    assertThat(far.velocity().x()).isEqualTo(0D);

    swords.ability(3);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(far.velocity().x()).isGreaterThan(0D);
    assertThat(far.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void theStruckCreatureTakesNoSplash() {
    swords.ability(3);
    swords.armByBlock();

    EntityDamageByEntityEvent hit = swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(swords.zombie.velocity().length()).isLessThan(0.01D);
    assertThat(hit.entity()).isSameAs(swords.zombie);
  }

  @Test
  void aRiposteStrikesAtMostEightOthers() {
    swords.ability(3);
    FakeLiving[] ring = new FakeLiving[10];
    for (int i = 0; i < ring.length; i++) {
      ring[i] = MutationKit.zombie(swords.bench.world, 1D + 0.2D * i, 61D, 0.5D);
    }
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    int struck = 0;
    for (FakeLiving mob : ring) {
      struck += mob.damageTaken() > 0D ? 1 : 0;
    }
    assertThat(struck).isEqualTo(8);
  }

  @Test
  void yourPetsAreLeftAlone() {
    swords.ability(3);
    FakeLiving pet = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);
    TamePets.registerPet((entity, owner) -> entity == pet && owner.equals(swords.bench.player.uuid()));
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(pet.damageTaken()).isZero();
    assertThat(pet.velocity().x()).isEqualTo(0D);
  }

  @Test
  void aPlayerTakesTheKnockbackAndHalfTheSplash() {
    swords.ability(3);
    FakePlayer rival = new FakePlayer("rival", new Loc(swords.bench.world, 2D, 61D, 0.5D));
    swords.bench.world.add(rival);
    FakeLiving side = MutationKit.zombie(swords.bench.world, -2D, 61D, 0.5D);
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(rival.velocity().x()).isGreaterThan(0D);
    assertThat(rival.damageTaken()).isCloseTo(side.damageTaken() * 0.5D, within(1.0E-6D));
  }

  @Test
  void aPlainHitWithoutAnArmedRiposteSplashesNothing() {
    swords.ability(3);
    swords.riposteWindow();
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(side.damageTaken()).isZero();
    assertThat(side.velocity().x()).isEqualTo(0D);
  }

  @Test
  void theSplashSpendsTheRiposteOnce() {
    swords.ability(3);
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);
    double first = side.damageTaken();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(2);

    assertThat(side.damageTaken()).isEqualTo(first);
  }
}
