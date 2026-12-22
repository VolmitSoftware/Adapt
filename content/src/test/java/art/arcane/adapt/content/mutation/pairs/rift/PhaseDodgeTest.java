package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Rift leading Unarmed, second ability: Phase Dodge lets an empty-handed player phase aside from a melee hit. */
class PhaseDodgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillUnarmed.class));
    zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void atTopRankAnOpenEscapeWorksWithTheDefaultSettings() {
    bench.ability("rift", "unarmed", AbilitySlot.SECOND, 3);
    assertThat(struck().isCancelled()).isTrue();
    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aDodgedHitMissesAndStepsYouAsideFromTheAttacker() {
    certain(1);

    EntityDamageByEntityEvent e = struck();

    assertThat(e.isCancelled()).isTrue();
    assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(Math.abs(bench.player.location().z() - 0.5D)).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void aSecondHitWaitsOutTheCooldown() {
    certain(3);
    struck();

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aHeldItemOrNoChanceTakesTheHit() {
    certain(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    assertThat(struck().isCancelled()).as("item in hand").isFalse();

    bench.player.holding(FakeItem.empty());
    bench.handler("rift", "unarmed", AbilitySlot.SECOND, PhaseDodge.class).getConfig().chanceByLevel =
        new double[]{0D, 0D, 0D};
    assertThat(struck().isCancelled()).as("no chance").isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItTakesTheHit() {
    bench.kit.mutate("rift", "unarmed");

    assertThat(struck().isCancelled()).isFalse();
  }

  private void certain(int level) {
    bench.ability("rift", "unarmed", AbilitySlot.SECOND, level);
    bench.handler("rift", "unarmed", AbilitySlot.SECOND, PhaseDodge.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
  }

  private EntityDamageByEntityEvent struck() {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
