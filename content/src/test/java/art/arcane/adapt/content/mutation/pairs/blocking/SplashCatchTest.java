package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.PotionContents;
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

/** Blocking leading Brewing, first ability: Splash Catch catches potions on the raised shield. */
class SplashCatchTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aHelpfulSplashIsTakenInAtHalfItsLength() {
    shield.ability(AbilitySlot.FIRST, 1, SplashCatch.class);
    FakeProjectile potion = thrown("swiftness");

    assertThat(caught(potion).isCancelled()).isTrue();

    assertThat(shield.bench.player.effect(SPEED).durationTicks()).isEqualTo(900);
  }

  @Test
  void aHarmfulSplashFliesBackFromLevelTwo() {
    shield.ability(AbilitySlot.FIRST, 2, SplashCatch.class);
    FakeProjectile potion = thrown("poison");

    ProjectileHitEvent hit = caught(potion);
    shield.bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(potion.shooter()).isSameAs(shield.bench.player);
  }

  @Test
  void aHarmfulSplashBreaksAtTheFirstLevel() {
    shield.ability(AbilitySlot.FIRST, 1, SplashCatch.class);

    assertThat(caught(thrown("poison")).isCancelled()).isFalse();
  }

  private FakeProjectile thrown(String potion) {
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    shield.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 1800, 0));
    shield.bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    FakeProjectile thrown = shot("splash_potion", shield.zombie(0.5D, 8D));
    FakeItem item = FakeItem.of("splash_potion");
    item.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    thrown.setItem(item);
    return thrown;
  }

  private ProjectileHitEvent caught(FakeProjectile potion) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new ProjectileHitEvent(potion, shield.bench.player, null, null));
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
