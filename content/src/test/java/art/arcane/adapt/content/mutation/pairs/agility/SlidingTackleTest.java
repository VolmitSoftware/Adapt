package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Hunter, second ability: Sliding Tackle roots what a slide hits and opens the ramp on it. */
class SlidingTackleTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideIntoAMobRootsItAndOpensTheRampAtTwoStacks() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    zombie.setVelocity(new Vec3(0.4D, 0D, 0.4D));

    AgilityParents.slide(bench);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(30);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(6);
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(stacks(zombie)).isEqualTo(2);
  }

  @Test
  void theTopLevelRootsLongerAndOpensTheRampFurther() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(50);
    assertThat(stacks(zombie)).isEqualTo(4);
  }

  @Test
  void aPlayerIsOnlySlowedAndTakesOneStack() {
    learn(3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    bench.platform.host().track(rival);
    rival.setVelocity(new Vec3(0.4D, 0D, 0.4D));

    AgilityParents.slide(bench);

    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.velocity()).isNotEqualTo(Vec3.ZERO);
    assertThat(stacks(rival)).isEqualTo(1);
  }

  @Test
  void onlyTheFirstCreatureInThePathIsPinned() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 0.5D, 2.2D);

    AgilityParents.slide(bench);

    assertThat(first.hasEffect(SLOWNESS) ^ second.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aMobOutOfReachIsLeftAlone() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 6.5D, 6.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(stacks(zombie)).isZero();
  }

  @Test
  void aVillagerInThePathIsLeftAlone() {
    learn(3);
    AgilityMob villager = AgilityMob.at(bench, "villager", 0.5D, 1.5D);
    villager.trait(EntityTrait.VILLAGER);

    AgilityParents.slide(bench);

    assertThat(villager.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aBossIsGivenStacksButNotRooted() {
    learn(3);
    AgilityMob boss = AgilityMob.at(bench, "wither", 0.5D, 1.5D);
    boss.trait(EntityTrait.BOSS);

    AgilityParents.slide(bench);

    assertThat(boss.hasEffect(SLOWNESS)).isFalse();
    assertThat(stacks(boss)).isEqualTo(4);
  }

  private int stacks(EntityRef target) {
    return apex.ramps.stacks(bench.player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private void learn(int level) {
    bench.ability("agility", "hunter", AbilitySlot.SECOND, level);
    apex = bench.upgrade("hunter", ApexPredator.class, 3);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
