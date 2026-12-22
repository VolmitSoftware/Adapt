package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Ranged, first ability: Hang Shot holds you in the air while you draw. */
class HangShotTest {
  private static final double HIGH = 90D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private HangShot hang;
  private ItemRef bow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAirborneDrawStopsTheFall() {
    learn(1);
    aloft();
    draw();
    bench.player.setVelocity(new Vec3(0.2D, -0.6D, 0D));
    bench.player.setFallDistance(4F);
    bench.advance(2);

    assertThat(hang.hanging(bench.player)).isTrue();
    assertThat(bench.player.velocity().y()).isCloseTo(-0.01D, within(1.0E-9D));
    assertThat(bench.player.velocity().x()).isZero();
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void theHangEndsAtTheTimeCap() {
    learn(1);
    aloft();
    draw();
    bench.advance(25);
    assertThat(hang.hanging(bench.player)).isTrue();

    bench.advance(10);

    assertThat(hang.hanging(bench.player)).isFalse();
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aHigherLevelHangsLonger() {
    learn(3);
    aloft();
    draw();

    bench.advance(60);

    assertThat(hang.hanging(bench.player)).isTrue();
  }

  @Test
  void aHitEndsTheHang() {
    learn(3);
    aloft();
    draw();

    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D,
        FinalDamage.IDENTITY));

    assertThat(hang.hanging(bench.player)).isFalse();
  }

  @Test
  void aWallLatchRefillsTheHang() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    AgilityParents.sprintJump(bench);
    draw();
    bench.advance(10);
    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bow, 10));
    assertThat(hang.hanging(bench.player)).isFalse();
    assertThat(hang.left(bench.player)).isLessThan(1_500L);

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    AgilityParents.move(bench);

    assertThat(AgilityMoves.latched(bench.player)).isTrue();
    assertThat(hang.left(bench.player)).isEqualTo(1_500L);
  }

  @Test
  void aShotFromTheHangFliesAlongTheAim() {
    learn(1);
    aloft();
    draw();
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0.3D, 0.1D, 2D));

    bench.adapt.post(new EntityShootBowEvent(bench.player, bow, FakeItem.of("arrow"), arrow, Hand.MAIN_HAND, 1F, true));

    Vec3 aim = bench.player.eyeLocation().direction().normalize();
    Vec3 flight = arrow.velocity().normalize();
    assertThat(flight.x()).isCloseTo(aim.x(), within(1.0E-9D));
    assertThat(flight.y()).isCloseTo(aim.y(), within(1.0E-9D));
    assertThat(flight.z()).isCloseTo(aim.z(), within(1.0E-9D));
    assertThat(arrow.velocity().length()).isCloseTo(new Vec3(0.3D, 0.1D, 2D).length(), within(1.0E-9D));
    assertThat(hang.hanging(bench.player)).isFalse();
  }

  @Test
  void aGroundedDrawIsUnchanged() {
    learn(3);
    bench.player.setOnGround(true);
    bench.player.setVelocity(new Vec3(0.2D, 0D, 0D));

    draw();
    bench.advance(2);

    assertThat(hang.hanging(bench.player)).isFalse();
    assertThat(bench.player.velocity().x()).isEqualTo(0.2D);
  }

  @Test
  void withoutTheMutationAnAirborneDrawIsVanilla() {
    hang = bench.handler("agility", "ranged", AbilitySlot.FIRST, HangShot.class);
    aloft();
    draw();
    bench.player.setVelocity(new Vec3(0D, -0.6D, 0D));
    bench.advance(2);

    assertThat(hang.hanging(bench.player)).isFalse();
    assertThat(bench.player.velocity().y()).isEqualTo(-0.6D);
  }

  private void aloft() {
    bench.player.moveTo(new Loc(bench.world, 0.5D, HIGH, 0.5D, 0F, 0F));
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.2D, 0D));
  }

  private void draw() {
    bow = FakeItem.of("bow");
    bench.player.inventory().setItem(bench.player.inventory().heldSlot(), bow);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bow, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setActiveItem(bow);
    bench.player.setHandRaised(true);
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.FIRST, level);
    hang = bench.handler("agility", "ranged", AbilitySlot.FIRST, HangShot.class);
  }
}
