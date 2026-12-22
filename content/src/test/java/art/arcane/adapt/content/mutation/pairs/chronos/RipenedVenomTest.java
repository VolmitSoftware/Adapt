package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Brewing, third ability: Ripened Venom bursts your Poison and Wither and ripens refused Poison. */
class RipenedVenomTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void poisonOnUndeadBecomesWither() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    splash(EffectInstance.of(POISON, 432, 1), zombie);
    bench.advance(3);

    assertThat(zombie.effect(WITHER)).isNotNull();
    assertThat(zombie.effect(POISON)).isNull();
    bench.advance(45);
    assertThat(zombie.isDead()).isTrue();
  }

  @Test
  void poisonOnSpidersBecomesWither() {
    learn(1);
    FakeLiving spider = mob("spider", 2.5D);

    splash(EffectInstance.of(POISON, 432, 1), spider);
    bench.advance(3);

    assertThat(spider.effect(WITHER)).isNotNull();
  }

  @Test
  void burstDealsTheWholeCourseInTime() {
    learn(1);
    FakeLiving pillager = mob("pillager", 2.5D);

    splash(EffectInstance.of(POISON, 200, 0), pillager);
    bench.advance(20);
    double midway = pillager.health();
    bench.advance(25);

    assertThat(midway).isGreaterThan(12D).isLessThan(20D);
    assertThat(pillager.health()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void theTopLevelBurstsFasterAndHarder() {
    learn(3);
    FakeLiving pillager = mob("pillager", 2.5D);

    splash(EffectInstance.of(POISON, 200, 0), pillager);
    bench.advance(25);

    assertThat(pillager.health()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void poisonCanKillMobs() {
    learn(1);
    FakeLiving pillager = mob("pillager", 2.5D);

    splash(EffectInstance.of(POISON, 432, 1), pillager);
    bench.advance(45);

    assertThat(pillager.isDead()).isTrue();
  }

  @Test
  void aTippedArrowBurstsItsShareOfTheCourse() {
    learn(1);
    FakeLiving pillager = mob("pillager", 2.5D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    arrow.setShooter(bench.player);
    FakeItem tipped = FakeItem.of("tipped_arrow");
    tipped.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(POISON, 800, 0))));
    arrow.setItem(tipped);

    bench.adapt.post(new ProjectileHitEvent(arrow, pillager, null, null));
    bench.advance(45);

    assertThat(pillager.health()).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void witherSkeletonsAreUnaffected() {
    learn(3);
    FakeLiving skeleton = mob("wither_skeleton", 2.5D);
    skeleton.trait(EntityTrait.UNDEAD);

    splash(EffectInstance.of(POISON, 432, 1), skeleton);
    bench.advance(45);

    assertThat(skeleton.effect(WITHER)).isNull();
    assertThat(skeleton.health()).isEqualTo(20D);
  }

  @Test
  void playersAreNeverAffected() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);

    splash(EffectInstance.of(POISON, 432, 1), other);
    bench.advance(45);

    assertThat(other.health()).isEqualTo(other.maxHealth());
    assertThat(other.effect(WITHER)).isNull();
  }

  @Test
  void bossesBurstSlowerAndAreNotConverted() {
    learn(1);
    FakeLiving undeadBoss = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    undeadBoss.trait(EntityTrait.BOSS);
    FakeLiving boss = mob("pillager", 3.5D);
    boss.trait(EntityTrait.BOSS);

    splash(EffectInstance.of(POISON, 200, 0), undeadBoss, boss);
    bench.advance(45);
    double early = boss.health();
    bench.advance(40);

    assertThat(undeadBoss.effect(WITHER)).isNull();
    assertThat(undeadBoss.health()).isEqualTo(20D);
    assertThat(early).isGreaterThan(12D);
    assertThat(boss.health()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityPoisonStaysVanilla() {
    FakeLiving pillager = mob("pillager", 2.5D);

    splash(EffectInstance.of(POISON, 200, 0), pillager);
    bench.advance(45);

    assertThat(pillager.health()).isEqualTo(20D);
  }

  @Test
  void aSteepedBombPulseBurstsOnce() {
    learn(1);
    FakeLiving pillager = mob("pillager", 2.5D);

    RipenedVenom venom = bench.handler("chronos", "brewing", AbilitySlot.THIRD, RipenedVenom.class);
    venom.dose(bench.player, pillager, EffectInstance.of(POISON, 200, 0));
    venom.dose(bench.player, pillager, EffectInstance.of(POISON, 200, 0));
    bench.advance(45);

    assertThat(pillager.health()).isCloseTo(12D, within(1.0E-6D));
  }

  private void learn(int level) {
    bench.ability("chronos", "brewing", AbilitySlot.THIRD, level);
  }

  private FakeLiving mob(String type, double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return bench.world.add(mob);
  }

  private void splash(EffectInstance effect, LivingRef... targets) {
    FakeItem item = FakeItem.of("splash_potion");
    item.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effect)));
    FakeProjectile bottle = bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"),
        new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    bottle.setShooter(bench.player);
    bottle.setItem(item);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef target : targets) {
      affected.put(target, 1D);
    }
    bench.adapt.post(new PotionSplashEvent(bottle, item, List.of(effect), affected));
  }
}
