package art.arcane.adapt.content.adaptation.pickaxe.blocks;

import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptPlayer;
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

/** Pickaxe Fuel pays from a pickaxe on the hotbar, so a sword-hand Witherblade can spend it. */
class PickaxesFuelTest {
  private static final Id WITHER = Id.minecraft("wither");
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
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillPickaxes.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    kit.mutate("swords", "pickaxe");
    Witherblade witherblade = (Witherblade) kit.registry().getAdaptation(Id.adapt("swords/upgrade/witherblade"));
    profile.getData().getSkillLine("swords").setAdaptation(witherblade, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSwordHitPaysDurabilityFromAHotbarPickaxe() {
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250);
    player.inventory().setItem(4, pickaxe);

    FakeLiving target = strike();

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(BASE_TICKS * 3 / 2);
    assertThat(player.inventory().item(4).damage()).isEqualTo(5);
  }

  @Test
  void aPickaxeOnlyInTheBackpackIsNeverSpent() {
    player.inventory().setItem(20, FakeItem.tool("iron_pickaxe", 250));

    FakeLiving target = strike();

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(BASE_TICKS);
    assertThat(player.inventory().item(20).damage()).isZero();
  }

  private FakeLiving strike() {
    FakeLiving target = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    kit.hit(player, target, 4D, false);
    platform.scheduler().advance(2);
    return target;
  }
}
