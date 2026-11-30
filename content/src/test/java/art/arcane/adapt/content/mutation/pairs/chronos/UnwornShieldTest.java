package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Blocking, second ability: an Instant Recall undoes the shield's wear and axe cooldown. */
class UnwornShieldTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecallGivesBackHalfTheShieldWearAtTheFirstLevel() {
    bench.ability("chronos", "blocking", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("chronos", "blocking", AbilitySlot.SECOND, UnwornShield.class)).isNotNull();
    wornShield();

    recall.recall();

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(20);
    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void theTopLevelUndoesAllWearAndTheAxeCooldown() {
    bench.ability("chronos", "blocking", AbilitySlot.SECOND, 3);
    wornShield();
    bench.player.setCooldown(SHIELD, 100);

    recall.recall();

    assertThat(bench.player.inventory().offHand().damage()).isZero();
    assertThat(bench.player.hasCooldown(SHIELD)).isFalse();
  }

  @Test
  void withoutTheAbilityTheShieldStaysWorn() {
    bench.kit.mutate("chronos", "blocking");
    wornShield();

    recall.recall();

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(40);
  }

  private void wornShield() {
    recall.mark();
    FakeItem shield = FakeItem.tool(SHIELD, 336);
    shield.setDamage(40);
    bench.player.inventory().setOffHand(shield);
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().offHand(), 40, 40));
    recall.walkTo(10.5D, 0.5D);
  }
}
