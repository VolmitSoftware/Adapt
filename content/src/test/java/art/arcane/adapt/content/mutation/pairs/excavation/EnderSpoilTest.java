package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EnderSpoilTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRift.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "rift", AbilitySlot.FIRST, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "rift", AbilitySlot.FIRST, EnderSpoil.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void whatDoesNotFitGoesToTheEnderChest() {
    learn(1);
    for (int slot = 1; slot < 36; slot++) {
      FakeItem stone = FakeItem.of("stone");
      stone.setAmount(64);
      bench.player.inventory().setItem(slot, stone);
    }

    Ground.dig(bench, 5, 60, 5, "dirt");

    assertThat(bench.player.enderChest().contains(Id.minecraft("dirt"), 1)).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aDigThatFitsStaysOut() {
    learn(1);

    Ground.dig(bench, 5, 60, 5, "dirt");

    assertThat(bench.player.enderChest().contains(Id.minecraft("dirt"), 1)).isFalse();
  }

  @Test
  void fromTheSecondLevelSneakingAtTheBottomOfADeepShaftBlinksYouToTheTop() {
    Ground.column(bench, 0, 0, 60, 51, "dirt");
    learn(2);

    Ground.sink(bench);
    bench.player.teleport(new Loc(bench.world, 0.5D, 52D, 0.5D), TeleportCause.PLUGIN);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.location().y()).isEqualTo(61D);
  }
}
