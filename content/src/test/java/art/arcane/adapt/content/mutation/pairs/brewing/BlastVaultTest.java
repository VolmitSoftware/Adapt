package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Agility, second ability: Blast Vault throws you forward off a splash you brewed at your feet. */
class BlastVaultTest {
  private static final double GROUND = SignatureBench.Y;
  private static final float DOWN = 70F;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void vault(int level) {
    bench.ability("brewing", "agility", AbilitySlot.SECOND, level);
  }

  private ItemRef splash(String potion) {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, potion);
  }

  /** Throws {@code potion} with the given stance and breaks it {@code ahead} blocks in front, reaching {@code hit}. */
  private PotionSplashEvent toss(ItemRef potion, boolean sprinting, float pitch, double ahead, LivingRef... hit) {
    bench.player.setSprinting(sprinting);
    bench.player.setOnGround(true);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.moveTo(bench.player.location().withRotation(0F, pitch));
    FakeProjectile thrown = launch(potion);
    thrown.moveTo(bench.player.location().add(0D, 0D, ahead));
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  private FakeProjectile launch(ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.eyeLocation());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.world.add(thrown);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
    return thrown;
  }

  private EntityDamageEvent fall() {
    EntityDamageEvent hurt = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D,
        FinalDamage.IDENTITY));
    new FallGuard.Watch().on(hurt);
    return hurt;
  }

  private void moveTo(boolean onGround) {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 0.5D);
    bench.player.setOnGround(onGround);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  @Test
  void aSprintingThrowAtYourFeetVaultsEightBlocksAlongYourLookAtLevelOne() {
    vault(1);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.BLAST_VAULT);

    PotionSplashEvent e = toss(splash("swiftness"), true, DOWN, 0.5D);

    Vec3 launch = bench.player.velocity();
    assertThat(e.isCancelled()).isTrue();
    assertThat(launch.y()).isEqualTo(1.2D);
    assertThat(launch.x()).isCloseTo(0D, within(1.0E-6D));
    assertThat(launch.z()).isCloseTo(BlastVault.horizontalSpeed(8D, 1.2D), within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void levelThreeVaultsTwiceAsFar() {
    vault(3);

    toss(splash("swiftness"), true, DOWN, 0.5D);

    assertThat(bench.player.velocity().z()).isCloseTo(BlastVault.horizontalSpeed(16D, 1.2D), within(1.0E-6D));
    assertThat(BlastVault.horizontalSpeed(16D, 1.2D)).isCloseTo(2D * BlastVault.horizontalSpeed(8D, 1.2D), within(1.0E-6D));
  }

  @Test
  void firesOnlyWhenSprintingPitchedDownAndBrokenWithinTwoBlocks() {
    vault(3);

    assertThat(toss(splash("swiftness"), false, DOWN, 0.5D).isCancelled()).isFalse();
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(toss(splash("swiftness"), true, 30F, 0.5D).isCancelled()).isFalse();
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(toss(splash("swiftness"), true, DOWN, 3D).isCancelled()).isFalse();
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aSplashSomeoneElseBrewedDoesNotVault() {
    vault(3);
    ItemRef theirs = Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("swiftness"));
    Brews.stamp(theirs, UUID.randomUUID());

    toss(theirs, true, DOWN, 0.5D);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void harmfulEffectsSkipTheThrowerAndLandOnPursuersAtTheTakeoff() {
    vault(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, GROUND, -1.5D);

    toss(splash("slowness"), true, DOWN, 0.5D, bench.player, zombie);

    assertThat(bench.player.hasEffect(BrewTestKit.SLOWNESS)).isFalse();
    assertThat(zombie.hasEffect(BrewTestKit.SLOWNESS)).isTrue();
    assertThat(bench.player.velocity().y()).isEqualTo(1.2D);
  }

  @Test
  void helpfulEffectsLandOnTheThrower() {
    vault(1);

    toss(splash("swiftness"), true, DOWN, 0.5D, bench.player);

    assertThat(bench.player.hasEffect(BrewTestKit.SPEED)).isTrue();
  }

  @Test
  void theVaultLandingTakesNoFallDamageButTheNextFallDoes() {
    vault(1);
    toss(splash("swiftness"), true, DOWN, 0.5D);
    moveTo(false);

    assertThat(fall().isCancelled()).isTrue();

    moveTo(true);
    bench.advance(2);
    moveTo(false);
    moveTo(true);
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void theCooldownBlocksASecondVaultUntilItEnds() {
    vault(1);
    toss(splash("swiftness"), true, DOWN, 0.5D);

    toss(splash("swiftness"), true, DOWN, 0.5D);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(BlastVault.coolingDown(bench.player)).isTrue();

    bench.advance(121);
    toss(splash("swiftness"), true, DOWN, 0.5D);
    assertThat(bench.player.velocity().y()).isEqualTo(1.2D);
  }

  @Test
  void lingeringPotionsDoNotVault() {
    vault(3);
    bench.player.setSprinting(true);
    bench.player.moveTo(bench.player.location().withRotation(0F, DOWN));
    ItemRef lingering = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "slowness");
    FakeProjectile thrown = launch(lingering);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));

    bench.adapt.post(new LingeringPotionSplashEvent(thrown, lingering, cloud));

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(BlastVault.coolingDown(bench.player)).isFalse();
  }
}
