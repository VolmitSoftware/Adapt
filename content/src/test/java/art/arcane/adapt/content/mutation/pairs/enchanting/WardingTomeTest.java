package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Blocking, third ability: Warding Tome raises an off hand book to take part of a hit. */
class WardingTomeTest {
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
  @Test
  void aProtectionTwoBookTakesSevenTenthsOfOneHit() {
    bench.ability("enchanting", "blocking", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "blocking", AbilitySlot.THIRD, WardingTome.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("protection", 2));
    bench.player.setSneaking(true);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isCloseTo(3D, within(1.0E-9D));
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theTopLevelWaitsLessBetweenBlocks() {
    bench.ability("enchanting", "blocking", AbilitySlot.THIRD, 3);
    WardingTome tome = bench.handler("enchanting", "blocking", AbilitySlot.THIRD, WardingTome.class);

    assertThat(tome.cooldownMillis(3)).isLessThan(tome.cooldownMillis(1));
  }

  @Test
  void standingUpLetsTheHitThrough() {
    bench.ability("enchanting", "blocking", AbilitySlot.THIRD, 3);
    bench.player.inventory().setOffHand(Moves.book("protection", 2));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }
}
