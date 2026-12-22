package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeClouds;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Blocking, second ability: Bulwark Cloud hardens your lingering cloud into a projectile-proof dome. */
class BulwarkCloudTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final double Z = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeClouds clouds;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillBlocking.class));
    BrewTestKit.registries(bench.platform);
    clouds = FakeClouds.install();
  }

  @AfterEach
  void stop() {
    clouds.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void anArrowShotFromOutsideStopsAtTheEdge() {
    dome(1);
    List<AdaptEffectEvent> sparks = BrewTestKit.cues(bench, BrewingDeclarations.Cues.BULWARK_CLOUD);
    FakeProjectile arrow = arrow(2.5D, zombie(10D));

    bench.advance(2);

    assertThat(arrow.isValid()).isFalse();
    assertThat(sparks).hasSize(1);
    assertThat(sparks.getFirst().args().flag("stop")).isTrue();
  }

  @Test
  void aHitInsideByAShotFromOutsideIsCancelled() {
    dome(1);
    FakeProjectile arrow = arrow(2.5D, zombie(10D));

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(arrow, bench.player, null, null));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void anArrowShotFromInsidePassesOut() {
    dome(1);
    FakePlayer archer = bench.platform.player("Archer", 1.5D, SignatureBench.Y, Z);
    FakeProjectile arrow = arrow(2.5D, archer);

    bench.advance(4);
    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(arrow, zombie(5D), null, null));

    assertThat(arrow.isValid()).isTrue();
    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void theCloudHoldsTheDomeRadiusWhileTheDomeStandsAndShrinksAfter() {
    EntityRef cloud = dome(2);

    bench.advance(100);
    assertThat(clouds.radius(cloud)).isEqualTo(4D);
    assertThat(clouds.radiusPerTick(cloud)).isZero();

    bench.advance(62);
    assertThat(clouds.radiusPerTick(cloud)).isNegative();
  }

  @Test
  void theFirstLevelDomeLetsAnArrowFourBlocksOutThrough() {
    dome(1);
    FakeProjectile arrow = arrow(4.5D, zombie(12D));

    bench.advance(2);

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void theTopLevelDomeStopsAnArrowFourBlocksOut() {
    dome(3);
    FakeProjectile arrow = arrow(4.5D, zombie(12D));

    bench.advance(2);

    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void alliesInsideTakeTheHelpfulEffectsAndMonstersDoNot() {
    dome(1);
    FakeLiving pet = BrewTestKit.pet(bench, 2D);
    FakeLiving monster = zombie(1.5D);

    bench.advance(20);

    assertThat(pet.effect(BrewTestKit.REGENERATION)).isNotNull();
    assertThat(bench.player.effect(BrewTestKit.REGENERATION)).isNotNull();
    assertThat(monster.hasEffect(BrewTestKit.REGENERATION)).isFalse();
  }

  @Test
  void theDomeFallsAtTheEndOfItsLife() {
    dome(1);
    bench.advance(122);
    FakeProjectile arrow = arrow(2.5D, zombie(10D));

    bench.advance(2);

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aRaiseOutsideYourCloudOrInSomeoneElsesRaisesNothing() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 3);
    FakePlayer other = bench.platform.player("Other", 20D, SignatureBench.Y, Z);
    EntityRef far = plant(bench.player, 15D);
    EntityRef theirs = plant(other, 0.5D);

    raise();
    FakeProjectile arrow = arrow(2.5D, zombie(10D));
    bench.advance(2);

    assertThat(arrow.isValid()).isTrue();
    assertThat(clouds.radiusPerTick(far)).isZero();
    assertThat(clouds.radius(theirs)).isEqualTo(3D);
  }

  @Test
  void theCooldownShortensFromThirtySecondsToTwenty() {
    BulwarkCloud bulwark = bench.handler("brewing", "blocking", AbilitySlot.SECOND, BulwarkCloud.class);
    dome(1);

    assertThat(bench.ready(bulwark)).isFalse();
    assertThat(bulwark.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(bulwark.cooldownMillis(2)).isEqualTo(25_000L);
    assertThat(bulwark.cooldownMillis(3)).isEqualTo(20_000L);
  }

  private EntityRef dome(int level) {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, level);
    EntityRef cloud = plant(bench.player, 0.5D);
    raise();
    return cloud;
  }

  private EntityRef plant(FakePlayer thrower, double x) {
    ItemRef potion = BrewTestKit.brewed(thrower, Potions.Type.LINGERING, "regeneration");
    Loc at = new Loc(bench.world, x, SignatureBench.Y, Z);
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(thrower);
    FakeEntity cloud = bench.world.add(new FakeEntity(FakeClouds.CLOUD, at));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    return cloud;
  }

  private void raise() {
    ItemRef shield = FakeItem.of("shield");
    bench.player.inventory().setOffHand(shield);
    bench.player.setBlocking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield, null,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeProjectile arrow(double x, EntityRef shooter) {
    FakeProjectile arrow = new FakeProjectile(ARROW, new Loc(bench.world, x, SignatureBench.Y + 1D, Z));
    arrow.setShooter(shooter);
    return bench.world.add(arrow);
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, Z);
  }
}
