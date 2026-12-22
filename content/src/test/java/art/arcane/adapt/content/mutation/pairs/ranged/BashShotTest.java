package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Blocking, second ability: Bash Shot bashes a rusher off your shield and crits it with the next arrow. */
class BashShotTest {
  private static final double Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving rusher;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBlocking.class));
    archery = new Archery(bench);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    rusher = MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);
    bench.player.setVelocity(Vec3.ZERO);
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    bench.kit.learn("ranged", "blocking", AbilitySlot.SECOND, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMeleeHitOnTheShieldWhileDrawingBashesTheAttackerBackAndSlowsIt() {
    draw();

    strike(rusher);

    assertThat(rusher.velocity().z()).isGreaterThan(0.5D);
    assertThat(rusher.hasEffect(SLOWNESS)).isTrue();
    assertThat(bench.profile.getData().getStat("ranged.bash-shot.attackers-bashed")).isEqualTo(1D);
  }

  @Test
  void aHigherLevelBashesFarther() {
    draw();
    strike(rusher);
    double first = rusher.velocity().withY(0D).length();
    FakeLiving other = MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);

    bench.kit.learn("ranged", "blocking", AbilitySlot.SECOND, 3);
    strike(other);

    assertThat(other.velocity().withY(0D).length()).isCloseTo(first * 5D / 3D, within(1.0E-6D));
  }

  @Test
  void theSameAttackerIsNotBashedAgainWithinFourSeconds() {
    draw();
    strike(rusher);
    rusher.setVelocity(Vec3.ZERO);

    bench.advance(60);
    strike(rusher);
    assertThat(rusher.velocity().lengthSquared()).isZero();

    bench.advance(30);
    strike(rusher);
    assertThat(rusher.velocity().z()).isGreaterThan(0.5D);
  }

  @Test
  void theNextShotAtTheAttackerFliesAtFullForceAsACritFromATap() {
    draw();
    strike(rusher);

    FakeProjectile arrow = archery.loose(0.3F, new Vec3(0D, 0D, 1D));
    FakeProjectile after = archery.loose(0.3F, new Vec3(0D, 0D, 1D));

    assertThat(arrow.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED, within(1.0E-6D));
    assertThat(arrow.isCritical()).isTrue();
    assertThat(after.isCritical()).isFalse();
  }

  @Test
  void aShotAfterTheWindowFliesAsDrawn() {
    draw();
    strike(rusher);
    bench.advance(65);

    FakeProjectile late = archery.loose(0.3F, new Vec3(0D, 0D, 1D));

    assertThat(late.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED * 0.3D, within(1.0E-6D));
    assertThat(late.isCritical()).isFalse();
  }

  @Test
  void aShotAwayFromTheAttackerIsNotBoostedAndKeepsTheWindow() {
    draw();
    strike(rusher);
    bench.player.moveTo(bench.player.location().withRotation(180F, 0F));

    FakeProjectile away = archery.loose(0.3F, new Vec3(0D, 0D, -1D));
    bench.player.moveTo(bench.player.location().withRotation(0F, 0F));
    FakeProjectile at = archery.loose(0.3F, new Vec3(0D, 0D, 1D));

    assertThat(away.isCritical()).isFalse();
    assertThat(at.isCritical()).isTrue();
  }

  @Test
  void anAxeBlowOnTheShieldBashesTheRaiderToo() {
    draw();
    rusher.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_axe").withToolActions(ToolKind.AXE));

    strike(rusher);

    assertThat(rusher.velocity().z()).isGreaterThan(0.5D);
    assertThat(archery.loose(0.3F, new Vec3(0D, 0D, 1D)).isCritical()).isTrue();
  }

  @Test
  void aHitWhileNotDrawingDoesNothing() {
    strike(rusher);

    assertThat(rusher.velocity().lengthSquared()).isZero();
    assertThat(archery.loose(0.3F, new Vec3(0D, 0D, 1D)).isCritical()).isFalse();
  }

  @Test
  void aHitFromBehindTheShieldDoesNothing() {
    draw();
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, Y, -1.5D);

    strike(behind);

    assertThat(behind.velocity().lengthSquared()).isZero();
    assertThat(archery.loose(0.3F, new Vec3(0D, 0D, 1D)).isCritical()).isFalse();
  }

  private void draw() {
    bench.player.setActiveItem(bench.player.inventory().mainHand());
  }

  private EntityDamageByEntityEvent strike(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
