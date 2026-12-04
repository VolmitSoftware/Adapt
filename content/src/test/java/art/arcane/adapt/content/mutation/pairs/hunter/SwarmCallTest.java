package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Herbalism, first ability: Swarm Call sends bees at whoever hits you. */
class SwarmCallTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitWithAFlowerInHandSendsTwoBeesAtTheFirstLevel() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("herbalism", Wildgrowth.class, 1);
    hunter.bench.player.holding(FakeItem.of("poppy"));
    HunterMob[] bees = {hunter.mob("bee", 3.5D, 0.5D), hunter.mob("bee", 4.5D, 0.5D), hunter.mob("bee", 5.5D, 0.5D)};
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(1);

    int angry = 0;
    for (HunterMob bee : bees) {
      angry += bee.target() == zombie ? 1 : 0;
    }
    assertThat(angry).isEqualTo(2);
  }

  @Test
  void aFlowerInTheOffHandCallsTheBeesToo() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("herbalism", Wildgrowth.class, 1);
    hunter.bench.player.holding(FakeItem.of("iron_sword"));
    hunter.bench.player.inventory().setOffHand(FakeItem.of("poppy"));
    HunterMob bee = hunter.mob("bee", 3.5D, 0.5D);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(1);

    assertThat(bee.target()).isEqualTo(zombie);
  }

  @Test
  void withoutAFlowerTheBeesStayCalm() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("herbalism", Wildgrowth.class, 1);
    hunter.bench.player.holding(FakeItem.of("stick"));
    HunterMob bee = hunter.mob("bee", 3.5D, 0.5D);

    hunter.struckBy(hunter.zombie(0.5D, 2.5D), 2D);
    hunter.bench.advance(1);

    assertThat(bee.target()).isNull();
  }

  @Test
  void withoutWildgrowthTheBeesStayCalm() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.player.holding(FakeItem.of("poppy"));
    HunterMob bee = hunter.mob("bee", 3.5D, 0.5D);

    hunter.struckBy(hunter.zombie(0.5D, 2.5D), 2D);
    hunter.bench.advance(1);

    assertThat(bee.target()).isNull();
  }
}
