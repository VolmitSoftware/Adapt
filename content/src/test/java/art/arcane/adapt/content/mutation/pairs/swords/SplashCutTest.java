package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Brewing, third ability: Splash Cut breaks a hotbar potion over the Crimson Cyclone slash. */
class SplashCutTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving primary;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillBrewing.class));
    swords.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    swords.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    primary = TargetingMob.monster(swords.bench, 1.5D, 0.5D);
    primary.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aReleaseSpendsOneHotbarPotionAndPoisonsEveryCreatureInReach() {
    learn(1);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 2));
    FakeLiving crowd = TargetingMob.monster(swords.bench, 3.0D, 0.5D);

    release();

    assertThat(swords.bench.player.inventory().item(3).amount()).isEqualTo(1);
    assertThat(thrown()).hasSize(1);
    assertThat(primary.effect(POISON).durationTicks()).isEqualTo(900);
    assertThat(crowd.effect(POISON).durationTicks()).isEqualTo(900);
  }

  @Test
  void withoutAPotionTheSlashIsPlain() {
    learn(1);

    release();

    assertThat(thrown()).isEmpty();
    assertThat(primary.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHelpfulPotionIsSkippedForTheFirstHarmfulOne() {
    learn(1);
    swords.bench.player.inventory().setItem(1, potion(Potions.Type.SPLASH, SPEED, 1));
    swords.bench.player.inventory().setItem(5, potion(Potions.Type.SPLASH, POISON, 1));

    release();

    assertThat(swords.bench.player.inventory().item(1).amount()).isEqualTo(1);
    assertThat(swords.bench.player.inventory().item(5).isEmpty()).isTrue();
    assertThat(primary.hasEffect(POISON)).isTrue();
    assertThat(primary.hasEffect(SPEED)).isFalse();
  }

  @Test
  void youAndYourPetsAreNotAffected() {
    learn(1);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 1));
    FakeLiving pet = TargetingMob.pet(swords.bench, swords.bench.player, 1.0D, 0.5D);

    release();

    assertThat(pet.hasEffect(POISON)).isFalse();
    assertThat(swords.bench.player.hasEffect(POISON)).isFalse();
    assertThat(primary.hasEffect(POISON)).isTrue();
  }

  @Test
  void theRadiusWithoutAShelfStopsAtThreeAndAHalfBlocksAtLevelOne() {
    learn(1);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 1));
    FakeLiving inside = TargetingMob.monster(swords.bench, 4.8D, 0.5D);
    FakeLiving outside = TargetingMob.monster(swords.bench, 5.4D, 0.5D);

    release();

    assertThat(inside.hasEffect(POISON)).isTrue();
    assertThat(outside.hasEffect(POISON)).isFalse();
  }

  @Test
  void theTopLevelReachesFiveAndAHalfBlocks() {
    learn(3);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 1));
    FakeLiving inside = TargetingMob.monster(swords.bench, 6.5D, 0.5D);
    FakeLiving outside = TargetingMob.monster(swords.bench, 7.4D, 0.5D);

    release();

    assertThat(inside.hasEffect(POISON)).isTrue();
    assertThat(outside.hasEffect(POISON)).isFalse();
  }

  @Test
  void witchsShelfWidensTheBreak() {
    learn(1);
    swords.bench.upgrade("brewing", WitchsShelf.class, 3);
    double reach = WitchsShelf.splashRadius(swords.bench.player, 3.5D);
    assertThat(reach).isGreaterThan(4.5D);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 1));
    FakeLiving wide = TargetingMob.monster(swords.bench, 1.5D + reach - 0.4D, 0.5D);

    release();

    assertThat(wide.hasEffect(POISON)).isTrue();
  }

  @Test
  void theSlashClockIsRespected() {
    learn(1);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.SPLASH, POISON, 4));

    release();
    release();

    assertThat(swords.bench.player.inventory().item(3).amount()).isEqualTo(3);
  }

  @Test
  void aLingeringPotionHitsAtAQuarterOfItsLength() {
    learn(1);
    swords.bench.player.inventory().setItem(3, potion(Potions.Type.LINGERING, POISON, 1));

    release();

    assertThat(thrown().getFirst().type().path()).isEqualTo("lingering_potion");
    assertThat(primary.effect(POISON).durationTicks()).isEqualTo(225);
  }

  @Test
  void theThrownSplashDoesNotApplyAgainThroughTheGame() {
    learn(1);
    ItemRef item = potion(Potions.Type.SPLASH, POISON, 1);
    swords.bench.player.inventory().setItem(3, item);

    release();
    ProjectileRef flask = thrown().getFirst();
    Map<art.arcane.adapt.platform.entity.LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(primary, 1D);
    PotionSplashEvent splash = swords.bench.adapt.post(new PotionSplashEvent(flask, item,
        List.of(EffectInstance.of(POISON, 900, 0)), affected));

    assertThat(splash.isCancelled()).isTrue();
  }

  private ItemRef potion(Potions.Type type, Id effect, int amount) {
    ItemRef item = Potions.of(type).addEffect(EffectInstance.of(effect, 900, 0)).build();
    item.setAmount(amount);
    return item;
  }

  private void release() {
    swords.fillFlow(primary);
    swords.crit(primary);
  }

  private List<ProjectileRef> thrown() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : swords.bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.type().path().endsWith("_potion")) {
        found.add(projectile);
      }
    }
    return found;
  }

  private void learn(int level) {
    swords.bench.ability("swords", "brewing", AbilitySlot.THIRD, level);
    assertThat(swords.bench.handler("swords", "brewing", AbilitySlot.THIRD, SplashCut.class)).isNotNull();
  }
}
