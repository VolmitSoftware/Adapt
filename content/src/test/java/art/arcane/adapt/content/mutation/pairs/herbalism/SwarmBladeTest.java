package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Swords, first ability: Swarm Blade sends nearby bees to sting your sword's target. */
class SwarmBladeTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSwords.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("poppy"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void beesBesideTheTargetStingItWithPoisonedBladePoison() {
    learn(1);
    bench.upgrade("swords", Witherblade.class, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, 61D, 0.5D);
    zombie.setHealth(20D);
    HerbalismMob.animal(bench.platform, BEE, 3.5D, 1.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(1);

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void farBeesAreCalledToTheTarget() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, 61D, 0.5D);
    HerbalismMob bee = HerbalismMob.animal(bench.platform, BEE, -5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bee.velocity().x()).as("pushed toward the target at x 3.5").isPositive();
  }

  @Test
  void withoutAFlowerNoBeesCome() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, 61D, 0.5D);
    HerbalismMob bee = HerbalismMob.animal(bench.platform, BEE, -5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(20);

    assertThat(bee.velocity().lengthSquared()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "swords", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "swords", AbilitySlot.FIRST, SwarmBlade.class)).isNotNull();
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }
}
