package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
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

/** Herbalism leading Blocking, second ability: Gut Guard pays an axe's disable from food and feeds flank hits to Iron Stomach. */
class GutGuardTest {
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, int stomach) {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, level);
    bench.upgrade("herbalism", IronStomach.class, stomach);
    bench.player.setBlocking(true);
  }

  private FakeLiving zombie(double z) {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  private ShieldDisableEvent axe() {
    return bench.adapt.post(new ShieldDisableEvent(bench.player, bench.player.inventory().offHand(), zombie(1.5D), 100));
  }

  /** A hit from behind that the raised shield does not stop. */
  private EntityDamageByEntityEvent flank(double damage) {
    FakeLiving behind = zombie(-1.5D);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, behind, behind, DamageCause.ENTITY_ATTACK,
        MOB_ATTACK, damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void anAxeDisableIsPreventedForFourFood() {
    learn(1, 1);

    ShieldDisableEvent disable = axe();

    assertThat(disable.isCancelled()).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(16);
  }

  @Test
  void theTopLevelChargesTwoFood() {
    learn(3, 1);

    ShieldDisableEvent disable = axe();

    assertThat(disable.isCancelled()).isTrue();
    assertThat(bench.player.foodLevel()).isEqualTo(18);
  }

  @Test
  void saturationIsSpentFirst() {
    learn(1, 1);
    bench.player.setSaturation(3F);

    axe();

    assertThat(bench.player.foodLevel()).isEqualTo(19);
    assertThat(bench.player.saturation()).isCloseTo(0F, within(0.001F));
  }

  @Test
  void atIronStomachsFloorTheShieldIsDisabledAsUsual() {
    learn(1, 1);
    bench.player.setFoodLevel(9);

    ShieldDisableEvent disable = axe();

    assertThat(disable.isCancelled()).isFalse();
    assertThat(bench.player.foodLevel()).isEqualTo(9);
  }

  @Test
  void aLoweredShieldOrNoIronStomachIsLeftToVanilla() {
    learn(1, 0);
    assertThat(axe().isCancelled()).isFalse();

    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.player.setBlocking(false);
    assertThat(axe().isCancelled()).isFalse();
    assertThat(bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void aPreventedDisableSendsTheGutGuardCue() {
    learn(1, 1);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      axe();

      assertThat(cues.named(GutGuard.CUE)).singleElement()
          .satisfies((HerbalismCueSpy.Sent sent) -> assertThat(sent.args().number("food", 0D)).isEqualTo(4D));
    }
  }

  @Test
  void aFlankHitWhileBlockingIsPaidAtTheHigherShare() {
    learn(1, 1);
    double share = bench.upgrade("herbalism", IronStomach.class, 1).getEffectiveness(1);

    EntityDamageByEntityEvent blocking = flank(10D);
    bench.player.setFoodLevel(20);
    bench.player.setBlocking(false);
    EntityDamageByEntityEvent open = flank(10D);

    assertThat(open.damage()).isCloseTo(10D * (1D - share), within(EPS));
    assertThat(blocking.damage()).isCloseTo(10D * (1D - share - 0.15D), within(EPS));
  }

  @Test
  void theShareBonusNeverPassesIronStomachsCap() {
    learn(3, 3);

    EntityDamageByEntityEvent hit = flank(10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - 0.9D), within(EPS));
  }
}
