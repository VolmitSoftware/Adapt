package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Kinetics, second ability: Heavy Lessons charges the book from smash kills. */
class HeavyLessonsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void threeSmashKillsRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.SECOND, HeavyLessons.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    smashKill(true, 2);
    assertThat(level()).isEqualTo(1);
    smashKill(true, 1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsTwo() {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    smashKill(true, 2);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void aSmashPostedAfterTheKillStillCharges() {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    for (int i = 0; i < 2; i++) {
      TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
      Moves.death(bench, zombie, bench.player, 10);
      bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, zombie, FakeItem.tool("mace", 500), true, UseResult.DEFAULT));
    }

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void killsWithoutASmashGiveNothing() {
    bench.ability("enchanting", "kinetics", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    smashKill(false, 5);

    assertThat(level()).isEqualTo(1);
  }

  private void smashKill(boolean smash, int times) {
    for (int i = 0; i < times; i++) {
      TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
      if (smash) {
        bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, zombie, FakeItem.tool("mace", 500), true, UseResult.DEFAULT));
      }
      Moves.death(bench, zombie, bench.player, 10);
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }
}
