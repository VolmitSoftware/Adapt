package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Swords, third ability: Low Tackle hamstrings with a charge. */
class LowTackleTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillSwords.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private LowTackle learn(int level) {
    bench.ability("unarmed", "swords", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "swords", AbilitySlot.THIRD, LowTackle.class);
  }

  @Test
  void aChargeHitSlowsTheTargetForTwoSecondsAtTheFirstLevel() {
    learn(1);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelTacklesASprintingPlayerForFourSeconds() {
    learn(3);
    FakePlayer runner = bench.platform.player("Runner", 0.5D, SignatureBench.Y, 2D);
    runner.setSprinting(true);
    bench.player.setSprinting(true);

    bench.adapt.post(new EntityDamageByEntityEvent(runner, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    assertThat(runner.isSprinting()).isFalse();
    assertThat(runner.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(80);
  }

  @Test
  void aWalkingHitDoesNotTackle() {
    learn(3);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
