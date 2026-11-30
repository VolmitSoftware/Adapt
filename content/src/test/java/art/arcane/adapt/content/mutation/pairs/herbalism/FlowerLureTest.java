package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Taming, third ability: Flower Lure leads wild animals toward a flower holder. */
class FlowerLureTest {
  private static final Id COW = Id.minecraft("cow");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FlowerLure lure;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWildCowWalksToAFlowerHolder() {
    learn(1);
    bench.player.holding(new FakeItem(Id.minecraft("poppy"), 1));
    HerbalismG3Mob cow = HerbalismG3Mob.animal(bench.platform, COW, 5.5D, 0.5D);

    lure.onTick();

    assertThat(cow.pathedTo()).isNotNull();
  }

  @Test
  void theTopLevelLeadsFromTenBlocks() {
    learn(1);
    bench.player.holding(new FakeItem(Id.minecraft("poppy"), 1));
    HerbalismG3Mob cow = HerbalismG3Mob.animal(bench.platform, COW, 9.5D, 0.5D);
    lure.onTick();
    assertThat(cow.pathedTo()).isNull();

    bench.kit.learn("herbalism", "taming", AbilitySlot.THIRD, 3);
    lure.onTick();

    assertThat(cow.pathedTo()).isNotNull();
  }

  @Test
  void withoutAFlowerAnimalsStay() {
    learn(3);
    HerbalismG3Mob cow = HerbalismG3Mob.animal(bench.platform, COW, 5.5D, 0.5D);

    lure.onTick();

    assertThat(cow.pathedTo()).isNull();
  }

  private void learn(int level) {
    bench.ability("herbalism", "taming", AbilitySlot.THIRD, level);
    lure = bench.handler("herbalism", "taming", AbilitySlot.THIRD, FlowerLure.class);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }
}
