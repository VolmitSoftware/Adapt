package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Ranged, first ability: Pavise Draw guards the front while a bow draws or a crossbow charges. */
class PaviseDrawTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void drawingABowBlocksAFrontalHit() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("bow");

    EntityDamageByEntityEvent hit = shield.struck(shield.zombie(0.5D, 2D), 5D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(5);
  }

  @Test
  void chargingACrossbowBlocksAFrontalHit() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("crossbow");

    assertThat(shield.struck(shield.zombie(0.5D, 2D), 5D).isCancelled()).isTrue();
  }

  @Test
  void aLoadedCrossbowCarriedInHandGivesNoGuard() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    shield.shield();
    shield.bench.player.inventory().setMainHand(FakeItem.tool("crossbow", 465));

    assertThat(shield.struck(shield.zombie(0.5D, 2D), 5D).isCancelled()).isFalse();
  }

  @Test
  void aHitFromBehindWhileDrawingLands() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("bow");

    assertThat(shield.struck(shield.zombie(0.5D, -2D), 5D).isCancelled()).isFalse();
  }

  @Test
  void theGuardDropsWhenTheDrawEnds() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("bow");
    shield.bench.player.stopUsingItem();

    assertThat(shield.struck(shield.zombie(0.5D, 2D), 5D).isCancelled()).isFalse();
  }

  @Test
  void aShotInTheFirstMomentsOfTheDrawGoesBackToItsShooter() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeProjectile arrow = shot(archer);
    draw("bow");

    EntityDamageByEntityEvent hit = shotHit(arrow);
    shield.bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
    assertThat(arrow.velocity().z()).isPositive();
  }

  @Test
  void aDrawWhoseClickEndedOnABlockThatTookNoUseReturnsAnEarlyShotToo() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    FakeProjectile arrow = shot(shield.zombie(0.5D, 8D));
    shield.shield();
    FakeItem bow = FakeItem.tool("bow", 384);
    shield.bench.player.inventory().setMainHand(bow);
    shield.bench.player.setActiveItem(bow);
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bow, shield.bench.world.blockAt(0, SignatureBench.Y - 1, 4), BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));

    shotHit(arrow);
    shield.bench.advance(2);

    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
  }

  @Test
  void aShotLateInTheDrawIsBlockedButNotReturned() throws InterruptedException {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeProjectile arrow = shot(archer);
    draw("bow");
    Thread.sleep(400L);

    EntityDamageByEntityEvent hit = shotHit(arrow);
    shield.bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.shooter()).isSameAs(archer);
  }

  @Test
  void anAxeHitGetsThroughAndTemperedAegisDoesNotClearTheDisable() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    shield.bench.upgrade("blocking", TemperedAegis.class, 1);
    draw("bow");
    FakeLiving brute = shield.zombie(0.5D, 2D);
    brute.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    assertThat(shield.struck(brute, 5D).isCancelled()).isFalse();
    shield.bench.advance(40);

    assertThat(shield.bench.player.hasCooldown(Id.minecraft("shield"))).isTrue();
  }

  @Test
  void theArrowLoosedAfterABlockedHitIsAFullPowerCritical() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("bow");
    shield.struck(shield.zombie(0.5D, 2D), 5D);

    FakeProjectile arrow = loose(0.5F);

    assertThat(arrow.isCritical()).isTrue();
    assertThat(arrow.velocity().length()).isCloseTo(3D, within(0.001D));
    assertThat(arrow.damage()).isCloseTo(2.4D, within(0.001D));
  }

  @Test
  void theBonusGrowsWithLevel() {
    shield.ability(AbilitySlot.FIRST, 3, PaviseDraw.class);
    draw("bow");
    shield.struck(shield.zombie(0.5D, 2D), 5D);

    assertThat(loose(1F).damage()).isCloseTo(3D, within(0.001D));
  }

  @Test
  void theBonusIsSpentOnTheFirstArrow() {
    shield.ability(AbilitySlot.FIRST, 1, PaviseDraw.class);
    draw("bow");
    shield.struck(shield.zombie(0.5D, 2D), 5D);
    loose(1F);

    assertThat(loose(1F).isCritical()).isFalse();
  }

  @Test
  void anArrowWithoutABlockBeforeItIsPlain() {
    shield.ability(AbilitySlot.FIRST, 3, PaviseDraw.class);
    draw("bow");

    FakeProjectile arrow = loose(1F);

    assertThat(arrow.isCritical()).isFalse();
    assertThat(arrow.damage()).isCloseTo(2D, within(0.001D));
  }

  private void draw(String launcher) {
    shield.shield();
    FakeItem item = FakeItem.tool(launcher, 384);
    shield.bench.player.inventory().setMainHand(item);
    shield.bench.player.setActiveItem(item);
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        item, null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeProjectile loose(float force) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1D)));
    arrow.setShooter(shield.bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 1.5D));
    arrow.setDamage(2D);
    shield.bench.adapt.post(new EntityShootBowEvent(shield.bench.player, FakeItem.tool("bow", 384), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, force, true));
    return arrow;
  }

  private FakeProjectile shot(FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0D, 0D, -1D));
    return shot;
  }

  private EntityDamageByEntityEvent shotHit(FakeProjectile shot) {
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }
}
