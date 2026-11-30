package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Seaborne, second ability: Catch Echo charges the held book from fishing experience. */
class CatchEchoTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void sevenCatchesRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "seaborne", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "seaborne", AbilitySlot.SECOND, CatchEcho.class)).isNotNull();
    bench.player.holding(Moves.book("sharpness", 1));

    fish(PlayerFishEvent.State.CAUGHT_FISH, 6);
    assertThat(level()).isEqualTo(1);
    fish(PlayerFishEvent.State.CAUGHT_FISH, 1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsFourCatches() {
    bench.ability("enchanting", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    fish(PlayerFishEvent.State.CAUGHT_FISH, 4);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void reelingInNothingGivesNoCharge() {
    bench.ability("enchanting", "seaborne", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    fish(PlayerFishEvent.State.REEL_IN, 10);

    assertThat(level()).isEqualTo(1);
  }

  private void fish(PlayerFishEvent.State state, int times) {
    for (int i = 0; i < times; i++) {
      FakeEntity hook = bench.world.add(new FakeEntity(Id.minecraft("fishing_bobber"), new Loc(bench.world, 4D, 61D, 0D, 0F, 0F)));
      bench.adapt.post(new PlayerFishEvent(bench.player, hook, hook, state, 6));
    }
  }

  private int level() {
    return bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS);
  }
}
