package art.arcane.adapt.content.adaptation.architect.blocks;

import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect Fuel pays from blocks carried anywhere, so a sword-hand Witherblade can spend it. */
class ArchitectFuelTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SHULKER = Id.minecraft("shulker_box");
  private static final int BASE_TICKS = 60;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Mason", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillArchitect.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    kit.mutate("swords", "architect");
    Witherblade witherblade = (Witherblade) kit.registry().getAdaptation(Id.adapt("swords/upgrade/witherblade"));
    profile.getData().getSkillLine("swords").setAdaptation(witherblade, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSwordHitPaysFourBlocksFromTheInventory() {
    player.inventory().setItem(9, new FakeItem(STONE, 10));

    FakeLiving target = strike();

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(BASE_TICKS * 3 / 2);
    assertThat(count(STONE)).isEqualTo(6);
  }

  @Test
  void shulkerBoxesAndShortStacksAreNeverSpent() {
    player.inventory().setItem(9, new FakeItem(SHULKER, 10));
    player.inventory().setItem(10, new FakeItem(STONE, 3));

    FakeLiving target = strike();

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(BASE_TICKS);
    assertThat(count(SHULKER)).isEqualTo(10);
    assertThat(count(STONE)).isEqualTo(3);
  }

  private FakeLiving strike() {
    FakeLiving target = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    kit.hit(player, target, 4D, false);
    platform.scheduler().advance(2);
    return target;
  }

  private int count(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }
}
