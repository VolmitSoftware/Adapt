package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Agility, first ability: Rebound Charge springs you off the target. */
class ReboundChargeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAgility.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private ReboundCharge learn(int level) {
    bench.ability("unarmed", "agility", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "agility", AbilitySlot.FIRST, ReboundCharge.class);
  }

  @Test
  void aChargeHitSpringsYouBackAtTheFirstLevel() {
    learn(1);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.velocity().z()).isCloseTo(-0.6D, within(1.0E-6D));
    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void theReboundLandsSoftly() {
    learn(3);
    bench.player.setSprinting(true);
    bench.kit.hit(bench.player, zombie, 1D, false);

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"),
        6D, FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
    assertThat(bench.player.velocity().z()).isCloseTo(-0.9D, within(1.0E-6D));
  }

  @Test
  void aWalkingHitDoesNotRebound() {
    learn(3);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.velocity().z()).isZero();
  }
}
