package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Hunter, second ability: Snare Bash roots a bashed mob and seeds Apex Predator stacks on it. */
class SnareBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashRootsTheMobAndSeedsApexStacks() {
    shield.ability(AbilitySlot.SECOND, 1, SnareBash.class);
    ApexPredator apex = shield.bench.upgrade("hunter", ApexPredator.class, 1);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0D, within(0.001D));
    assertThat(stacks(apex, target)).isEqualTo(4);
  }

  @Test
  void theRootLastsLongerAtTheTopLevelAndThenEnds() {
    shield.ability(AbilitySlot.SECOND, 3, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    shield.bench.advance(45);
    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0D, within(0.001D));
    shield.bench.advance(10);
    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  @Test
  void theTopLevelSeedsEightStacks() {
    shield.ability(AbilitySlot.SECOND, 3, SnareBash.class);
    ApexPredator apex = shield.bench.upgrade("hunter", ApexPredator.class, 3);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(stacks(apex, target)).isEqualTo(8);
  }

  @Test
  void aPlayerIsSlowedNotRootedAndGetsFewerStacks() {
    shield.ability(AbilitySlot.SECOND, 1, SnareBash.class);
    ApexPredator apex = shield.bench.upgrade("hunter", ApexPredator.class, 1);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);

    shield.bash(rival, 4D);

    assertThat(rival.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
    assertThat(rival.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(stacks(apex, rival)).isEqualTo(2);
  }

  @Test
  void aBossTakesStacksButIsNotRooted() {
    shield.ability(AbilitySlot.SECOND, 1, SnareBash.class);
    ApexPredator apex = shield.bench.upgrade("hunter", ApexPredator.class, 1);
    FakeLiving boss = shield.zombie(0.5D, 2D);
    boss.trait(EntityTrait.BOSS);

    shield.bash(boss, 4D);

    assertThat(boss.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
    assertThat(stacks(apex, boss)).isEqualTo(4);
  }

  @Test
  void withoutApexTheNextThreeHitsHitHarderAndNoMore() {
    shield.ability(AbilitySlot.SECOND, 1, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    for (int hit = 0; hit < 3; hit++) {
      EntityDamageByEntityEvent landed = shield.bench.kit.hit(shield.bench.player, target, 10D, false);
      assertThat(landed.damage()).isCloseTo(13D, within(0.001D));
    }
    assertThat(shield.bench.kit.hit(shield.bench.player, target, 10D, false).damage()).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aPlainHitRootsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bench.kit.hit(shield.bench.player, target, 4D, false);

    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  private int stacks(ApexPredator apex, FakeLiving target) {
    return apex.ramps.stacks(shield.bench.player.uuid(), target.uuid(), 600_000L, System.currentTimeMillis());
  }
}
