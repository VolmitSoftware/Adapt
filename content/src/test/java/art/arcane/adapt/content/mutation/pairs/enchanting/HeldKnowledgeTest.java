package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Blocking, second ability: Held Knowledge charges the held book from blocked hits. */
class HeldKnowledgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void thirtyBlockedHitsRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "blocking", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "blocking", AbilitySlot.SECOND, HeldKnowledge.class)).isNotNull();
    bench.player.holding(Moves.book("sharpness", 1));
    bench.player.setBlocking(true);

    block(29);
    assertThat(level()).isEqualTo(1);
    block(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsFifteen() {
    bench.ability("enchanting", "blocking", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));
    bench.player.setBlocking(true);

    block(15);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void hitsTakenWithoutBlockingDoNotCharge() {
    bench.ability("enchanting", "blocking", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    block(30);

    assertThat(level()).isEqualTo(1);
  }

  private void block(int hits) {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    for (int i = 0; i < hits; i++) {
      Moves.hit(bench, zombie, bench.player, 2D);
    }
  }

  private int level() {
    return bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS);
  }
}
