package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * TragOul leading Taming, third ability: Pain Shared Out splits melee hits onto mobs your pets bite. The bitten mobs
 * stand beyond Globe of Pain's own reach.
 */
class PainSharedOutTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void aMobYourWolfBitesSharesYourHitAtTheTopLevel() {
    hits.learn(AbilitySlot.THIRD, 3);
    FakeLiving bitten = hits.zombie(12.5D);
    FakeLiving untouched = hits.zombie(-12.5D);
    bite(bitten);

    hits.bench.kit.hit(hits.bench.player, hits.zombie(2.5D), 6D, false);

    assertThat(bitten.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(untouched.damageTaken()).isZero();
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theFirstLevelReachesOnlyEightBlocks() {
    hits.learn(AbilitySlot.THIRD, 1);
    FakeLiving bitten = hits.zombie(12.5D);
    bite(bitten);

    hits.bench.kit.hit(hits.bench.player, hits.zombie(2.5D), 6D, false);

    assertThat(bitten.damageTaken()).isZero();
  }

  @Test
  void withoutTheAbilityABittenMobIsLeftAlone() {
    hits.bench.kit.mutate("tragoul", "taming");
    FakeLiving bitten = hits.zombie(12.5D);
    bite(bitten);

    hits.bench.kit.hit(hits.bench.player, hits.zombie(2.5D), 6D, false);

    assertThat(bitten.damageTaken()).isZero();
  }

  private void bite(FakeLiving victim) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(hits.bench.world, 0.5D, SignatureBench.Y, 11.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(hits.bench.player.uuid());
    hits.bench.world.add(wolf);
    hits.bench.adapt.post(new EntityDamageByEntityEvent(victim, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  @Test
  void theLinkStartsAtTheStruckMobAndReachesThePetThatBit() {
    hits.learn(AbilitySlot.THIRD, 3);
    FakeLiving bitten = hits.zombie(12.5D);
    bite(bitten);
    FakeLiving struck = hits.zombie(2.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      hits.bench.kit.hit(hits.bench.player, struck, 6D, false);

      assertThat(spy.named("pet_link")).hasSize(1);
      TragoulCueSpy.Sent sent = spy.named("pet_link").get(0);
      assertThat(sent.at().z()).isCloseTo(2.5D, within(1.0E-9D));
      assertThat(sent.args().id("species", null)).isEqualTo(Id.minecraft("wolf"));
      assertThat(sent.args().number("pz", 0D)).isCloseTo(9D, within(1.0E-9D));
      assertThat(sent.args().number("dz", 0D)).isCloseTo(10D, within(1.0E-9D));
    }
  }
}
