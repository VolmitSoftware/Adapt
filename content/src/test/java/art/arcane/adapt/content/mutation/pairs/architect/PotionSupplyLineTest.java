package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import java.util.List;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Brewing, second ability: Potion Supply Line refills your last potion from a bundle. */
class PotionSupplyLineTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void drinkingTheLastPotionRefillsItFromABundle() {
    rig.learn(AbilitySlot.SECOND, 1, PotionSupplyLine.class);
    FakeItem potion = FakeItem.of("potion");
    FakeItem bundle = FakeItem.of("bundle");
    bundle.setBundleContents(List.of(FakeItem.of("potion")));
    rig.bench.player.inventory().setItem(5, bundle);
    rig.bench.player.holding(FakeItem.empty());

    rig.bench.adapt.post(new PlayerItemConsumeEvent(rig.bench.player, potion, Hand.MAIN_HAND, null));
    rig.bench.advance(2);

    assertThat(rig.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void anotherPotionLeftInHandIsNotRefilled() {
    rig.learn(AbilitySlot.SECOND, 1, PotionSupplyLine.class);
    FakeItem bundle = FakeItem.of("bundle");
    bundle.setBundleContents(List.of(FakeItem.of("potion")));
    rig.bench.player.inventory().setItem(5, bundle);
    FakeItem held = FakeItem.of("potion");
    held.setAmount(2);
    rig.bench.player.holding(held);

    rig.bench.adapt.post(new PlayerItemConsumeEvent(rig.bench.player, FakeItem.of("potion"), Hand.MAIN_HAND, null));
    rig.bench.advance(2);

    assertThat(bundle.bundleContents().orElseThrow()).hasSize(1);
  }
}
