package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Excavation, third ability: Kicked Dirt throws a clod at each recent attacker. */
class KickedDirtTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250));
    bench.world.set(0, SignatureBench.Y - 1, 0, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aKipOffDirtThrowsOneClodPerRecentAttackerAtLevelOne() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 2.5D, 3.5D);
    AgilityParents.struck(bench, first);
    AgilityParents.struck(bench, second);

    AgilityParents.jump(bench);

    assertThat(second.health()).isLessThan(second.maxHealth());
    assertThat(second.effect(BLINDNESS).durationTicks()).isEqualTo(40);
    assertThat(first.health()).isEqualTo(first.maxHealth());
    assertThat(first.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aHigherLevelAnswersMoreAttackersWithLongerBlindness() {
    learn(3);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 2.5D, 3.5D);
    AgilityMob third = AgilityMob.at(bench, "zombie", -1.5D, 3.5D);
    AgilityParents.struck(bench, first);
    AgilityParents.struck(bench, second);
    AgilityParents.struck(bench, third);

    AgilityParents.jump(bench);

    for (AgilityMob mob : List.of(first, second, third)) {
      assertThat(mob.health()).isLessThan(mob.maxHealth());
      assertThat(mob.effect(BLINDNESS).durationTicks()).isEqualTo(60);
    }
  }

  @Test
  void theClodHitsForClodHurlerDamageOfTheBestShovel() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(zombie.maxHealth() - zombie.health()).isGreaterThan(1D);
  }

  @Test
  void aKipOffStoneThrowsNothing() {
    learn(3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(zombie.health()).isEqualTo(zombie.maxHealth());
    assertThat(zombie.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aPlayerAttackerIsDamagedButNotBlinded() {
    learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    bench.platform.host().track(rival);
    AgilityParents.struck(bench, rival);

    AgilityParents.jump(bench);

    assertThat(rival.health()).isLessThan(rival.maxHealth());
    assertThat(rival.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void anAttackerOutsideTheRangeIsLeftAlone() {
    learn(1);
    AgilityMob far = AgilityMob.at(bench, "zombie", 0.5D, 14.5D);
    AgilityParents.struck(bench, far);

    AgilityParents.jump(bench);

    assertThat(far.health()).isEqualTo(far.maxHealth());
  }

  @Test
  void theCooldownBlocksASecondVolley() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);
    AgilityParents.jump(bench);
    double afterFirst = zombie.health();
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(zombie.health()).isEqualTo(afterFirst);
  }

  private void learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    AgilityParents.learn(bench, "excavation", ExcavationClodHurler.class, 1);
  }
}
