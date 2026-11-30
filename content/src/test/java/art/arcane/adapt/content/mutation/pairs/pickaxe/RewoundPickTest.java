package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Chronos, first ability: Rewound Pick winds recent wear back when the pact catches. */
class RewoundPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillChronos.class));
    bench.kit.mutate("pickaxe", "chronos");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 100));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void thePactCatchWindsTheRecentWearBack() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.FIRST, 1);
    wear(3);

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(69);
  }

  @Test
  void theLongCooldownStopsASecondRewind() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.FIRST, 3);
    wear(2);
    PickaxeKit.pactCatch(bench);
    wear(2);

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(99);
  }

  @Test
  void withoutTheAbilityThePickaxeStaysAtItsLastPoint() {
    wear(3);

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(99);
  }

  private void wear(int hits) {
    for (int hit = 0; hit < hits; hit++) {
      bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().mainHand(), 10, 10));
    }
  }
}
