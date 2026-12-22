package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.Experience;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Enchanting, first ability: Rune Glide glides on experience once Skyrunner's charges are spent. */
class RuneGlideTest {
  private static final double HIGH = 90D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;
  private RuneGlide glide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aGlideStartsOnlyWithZeroChargesAndNoWall() {
    learn(1);
    aloft();
    sky.charges.put(bench.player.uuid(), 1);
    sneak();
    assertThat(glide.gliding(bench.player)).isFalse();

    release();
    sky.charges.put(bench.player.uuid(), 0);
    bench.world.set(1, (int) HIGH, 0, "stone");
    falling();
    sneak();
    assertThat(glide.gliding(bench.player)).isFalse();

    release();
    bench.player.moveTo(new Loc(bench.world, 8.5D, HIGH, 0.5D, 0F, 0F));
    falling();
    sneak();
    assertThat(glide.gliding(bench.player)).isTrue();
  }

  @Test
  void theGlideHoldsTheFallAndCarriesAlongTheLookAtLevelOne() {
    learn(1);
    aloft();
    sneak();
    bench.player.setVelocity(new Vec3(0D, -1.2D, 0D));
    bench.advance(10);

    Vec3 velocity = bench.player.velocity();
    assertThat(velocity.y()).isCloseTo(-0.08D, within(1.0E-6D));
    assertThat(velocity.withY(0D).length()).isGreaterThan(0.1D).isLessThanOrEqualTo(0.4D + 1.0E-6D);
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aHigherLevelGlidesFaster() {
    learn(3);
    aloft();
    sneak();
    bench.advance(40);

    assertThat(bench.player.velocity().withY(0D).length()).isGreaterThan(0.5D).isLessThanOrEqualTo(0.6D + 1.0E-6D);
  }

  @Test
  void theGlideNeverGainsHeight() {
    learn(3);
    aloft();
    sneak();
    bench.player.setVelocity(new Vec3(0D, 0.6D, 0D));
    bench.advance(3);

    assertThat(bench.player.velocity().y()).isLessThanOrEqualTo(0D);
  }

  @Test
  void experienceIsSpentAtTheLevelRate() {
    learn(1);
    aloft();
    Experience.setPoints(bench.player, 100);
    sneak();
    bench.advance(59);
    int levelOne = 100 - Experience.points(bench.player);
    release();

    bench.kit.learn("agility", "enchanting", AbilitySlot.FIRST, 3);
    Experience.setPoints(bench.player, 100);
    sneak();
    bench.advance(59);
    int levelThree = 100 - Experience.points(bench.player);

    assertThat(levelOne).isEqualTo(10);
    assertThat(levelThree).isEqualTo(6);
  }

  @Test
  void aHitEndsTheGlide() {
    learn(2);
    aloft();
    sneak();
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 1.5D, 0.5D);

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));

    assertThat(glide.gliding(bench.player)).isFalse();
    bench.advance(2);
    AgilityParents.move(bench);
    assertThat(glide.gliding(bench.player)).isFalse();
  }

  @Test
  void runningOutOfExperienceEndsTheGlide() {
    learn(1);
    aloft();
    Experience.setPoints(bench.player, 2);
    sneak();
    assertThat(glide.gliding(bench.player)).isTrue();

    bench.advance(20);

    assertThat(glide.gliding(bench.player)).isFalse();
    assertThat(Experience.points(bench.player)).isZero();
  }

  @Test
  void noExperienceNoGlide() {
    learn(3);
    aloft();
    Experience.setPoints(bench.player, 0);
    sneak();

    assertThat(glide.gliding(bench.player)).isFalse();
  }

  @Test
  void landingEndsTheGlide() {
    learn(1);
    aloft();
    sneak();
    bench.player.setOnGround(true);
    bench.advance(2);

    assertThat(glide.gliding(bench.player)).isFalse();
  }

  private void sneak() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void release() {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
  }

  /** Skyrunner's own air moves (a high jump with a charge, a wall kick on release) throw the player up; fall again. */
  private void falling() {
    bench.player.setVelocity(new Vec3(0D, -0.2D, 0D));
  }

  /** Puts the player in open air, falling slowly, with Skyrunner's charges spent and experience to spend. */
  private void aloft() {
    bench.player.moveTo(new Loc(bench.world, 0.5D, HIGH, 0.5D, 0F, 0F));
    bench.player.setOnGround(false);
    falling();
    sky.charges.put(bench.player.uuid(), 0);
    Experience.setPoints(bench.player, 500);
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.FIRST, level);
    sky = AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    glide = bench.handler("agility", "enchanting", AbilitySlot.FIRST, RuneGlide.class);
  }
}
