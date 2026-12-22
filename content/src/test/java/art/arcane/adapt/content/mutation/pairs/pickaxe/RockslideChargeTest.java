package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Pickaxes leading Unarmed, third ability: Rockslide Charge spends Stone Skin stacks on a throw. */
class RockslideChargeTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillUnarmed.class));
    bench.kit.mutate("pickaxe", "unarmed");
    PickaxeKit.learn(bench, "unarmed", TitanFists.class, 1);
    PickaxeKit.stoneSkin(bench, 3);
    bench.player.setSprinting(true);
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 1.5D);
  }

  /** Lands a punch with no Resistance so Battering Charge's own shove is on cooldown and only the throw moves the target. */
  private void spendBatteringCharge() {
    bench.player.removeEffect(RESISTANCE);
    punch();
  }

  private void mineStone() {
    PickaxeKit.stoneSkin(bench, 3);
    PickaxeKit.pickaxe(bench);
    PickaxeKit.mine(bench, bench.world.set(0, SignatureBench.Y, 3, "stone").blockAt(0, SignatureBench.Y, 3));
    bench.player.holding(FakeItem.empty());
  }

  private double punch() {
    zombie.setVelocity(new Vec3(0D, 0D, 0D));
    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);
    return zombie.velocity().z();
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingPunchSpendsTheStacksAndThrowsTheTarget() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.THIRD, 1);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
    assertThat(zombie.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void aPunchAfterTheResistanceRunsOutStillThrows() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.THIRD, 1);
    spendBatteringCharge();
    mineStone();
    bench.player.removeEffect(RESISTANCE);

    assertThat(punch()).isGreaterThan(0D);
  }

  @Test
  void aPunchAfterTheBankExpiresThrowsNothing() throws InterruptedException {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.THIRD, 1);
    bench.handler("pickaxe", "unarmed", AbilitySlot.THIRD, RockslideCharge.class).getConfig().bankMillis = 10L;
    spendBatteringCharge();
    mineStone();
    bench.player.removeEffect(RESISTANCE);
    Thread.sleep(30L);

    assertThat(punch()).isZero();
  }

  @Test
  void theBankEmptiesAfterOneThrow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.THIRD, 1);
    spendBatteringCharge();
    mineStone();
    bench.player.removeEffect(RESISTANCE);
    punch();

    assertThat(punch()).isZero();
  }

  @Test
  void withoutTheAbilityTheStacksStay() {

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.hasEffect(RESISTANCE)).isTrue();
  }
}
