package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Swords, third ability: Last Second Parry arms a riposte on a save. */
class LastSecondParryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRealShieldBlockArmsOnlyOneCounterDuringRecovery() {
    bench.ability("chronos", "swords", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    for (int block = 0; block < 2; block++) {
      bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
          Id.minecraft("mob_attack"), 5D, false, FinalDamage.IDENTITY, (double damage) -> damage));
      double expected = block == 0 ? 7D : 4D;
      assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(expected);
    }
  }

  @Test
  void aSaveArmsOneStrongerSwordHit() {
    bench.ability("chronos", "swords", AbilitySlot.THIRD, 1);
    GuardBench.learnGuard(bench);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(GuardBench.lethalHit(bench, zombie).isCancelled()).isTrue();

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(4D * 1.75D, within(1.0E-6D));
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void withoutASaveSwordHitsStayPlain() {
    bench.ability("chronos", "swords", AbilitySlot.THIRD, 3);
    GuardBench.learnGuard(bench);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }
}
