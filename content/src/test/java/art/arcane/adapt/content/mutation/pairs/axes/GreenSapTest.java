package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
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

/** Axes leading Herbalism, second ability: Green Sap heals on full-strength axe hits, paid for in food. */
class GreenSapTest {
  private static final double HIT = 6D;

  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHerbalism.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setHealth(10D);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFullChargeHitHealsOneAndSpendsSaturationFirstAtLevelOne() {
    learn(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_GREEN_SAP);

    swing(1F);

    assertThat(bench.player.health()).isCloseTo(11D, within(1.0E-9D));
    assertThat(bench.player.saturation()).isCloseTo(4F, within(1.0E-6F));
    assertThat(bench.player.foodLevel()).isEqualTo(20);
    assertThat(cues).hasSize(1);
  }

  @Test
  void theTopLevelHealsTwo() {
    learn(3);

    swing(1F);

    assertThat(bench.player.health()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aSwingBelowNinetyPercentChargeHealsNothing() {
    learn(3);

    swing(0.85F);

    assertThat(bench.player.health()).isCloseTo(10D, within(1.0E-9D));
    assertThat(bench.player.saturation()).isCloseTo(5F, within(1.0E-6F));
  }

  @Test
  void withoutSaturationTheHungerBarPays() {
    learn(1);
    bench.player.setSaturation(0F);
    bench.player.setFoodLevel(10);

    swing(1F);

    assertThat(bench.player.foodLevel()).isEqualTo(9);
    assertThat(bench.player.health()).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void atSixFoodOrBelowNothingHeals() {
    learn(3);
    bench.player.setSaturation(0F);
    bench.player.setFoodLevel(6);

    swing(1F);

    assertThat(bench.player.health()).isCloseTo(10D, within(1.0E-9D));
    assertThat(bench.player.foodLevel()).isEqualTo(6);
  }

  @Test
  void aFarmedMobGivesNothing() {
    learn(3);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    swing(1F);

    assertThat(bench.player.health()).isCloseTo(10D, within(1.0E-9D));
    assertThat(bench.player.saturation()).isCloseTo(5F, within(1.0E-6F));
  }

  @Test
  void yourOwnPetGivesNothing() {
    learn(3);
    zombie.setTameOwner(bench.player.uuid());

    swing(1F);

    assertThat(bench.player.health()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void atFullHealthNoFoodIsSpent() {
    learn(1);
    bench.player.setHealth(bench.player.maxHealth());

    swing(1F);

    assertThat(bench.player.saturation()).isCloseTo(5F, within(1.0E-6F));
  }

  @Test
  void healsComeAtMostEveryHalfSecond() throws ReflectiveOperationException {
    GreenSap sap = learn(1);

    swing(1F);
    swing(1F);
    assertThat(bench.player.health()).isCloseTo(11D, within(1.0E-9D));
    assertThat(sap.cooldownMillis(1)).isEqualTo(500L);

    ThrownWallTest.clearCooldowns(bench.player);
    swing(1F);
    assertThat(bench.player.health()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void withoutAPreAttackReadTheChargeComesFromTheDamage() {
    learn(1);
    double full = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    bench.kit.hit(bench.player, zombie, full * 0.3D, false);
    assertThat(bench.player.health()).isCloseTo(10D, within(1.0E-9D));

    bench.kit.hit(bench.player, zombie, full, false);
    assertThat(bench.player.health()).isCloseTo(11D, within(1.0E-9D));
  }

  private GreenSap learn(int level) {
    bench.ability("axes", "herbalism", AbilitySlot.SECOND, level);
    return bench.handler("axes", "herbalism", AbilitySlot.SECOND, GreenSap.class);
  }

  /** A swing at {@code charge}, read before the attack, then its hit on the zombie. */
  private void swing(float charge) {
    bench.player.attackStrength(charge, true);
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, zombie, true));
    bench.kit.hit(bench.player, zombie, HIT, false);
  }
}
