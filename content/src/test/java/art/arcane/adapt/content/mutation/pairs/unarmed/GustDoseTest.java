package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Brewing, third ability: Gust Dose blows a potion cloud or your last splash forward. */
class GustDoseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBrewing.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GustDose learn(int level) {
    bench.ability("unarmed", "brewing", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "brewing", AbilitySlot.THIRD, GustDose.class);
  }

  private FakeEntity cloud(String potion) {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D)));
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft(potion), List.of(), List.of()));
    return cloud;
  }

  @Test
  void aClapBlowsTheCloudForwardAndDosesTheThrownMobAtTheFirstLevel() {
    learn(1);
    FakeEntity cloud = cloud("poison");

    moves.clap();
    bench.advance(3);

    assertThat(cloud.location().z()).isGreaterThan(5D);
    assertThat(zombie.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(100);
  }

  @Test
  void theTopLevelDosesForTwelveSeconds() {
    learn(3);
    cloud("long_weakness");

    moves.clap();
    bench.advance(3);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(240);
  }

  @Test
  void withoutACloudOrSplashNothingIsBlown() {
    learn(3);

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private void splash(EntityRef thrower, EffectInstance... effects) {
    FakeItem item = FakeItem.of("splash_potion");
    FakeProjectile bottle = new FakeProjectile(Id.minecraft("splash_potion"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D));
    bottle.setShooter(thrower);
    bottle.setItem(item);
    bench.adapt.post(new PotionSplashEvent(bottle, item, List.of(effects), Map.<LivingRef, Double>of()));
  }

  @Test
  void aSplashYouThrewDosesTheNextClap() {
    learn(1);
    splash(bench.player, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(100);
  }

  @Test
  void aSplashOlderThanTheWindowDosesNothing() {
    learn(1).getConfig().splashWindowMillis = -1L;
    splash(bench.player, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void someoneElsesSplashDosesNothing() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 4.5D, SignatureBench.Y, 0.5D);
    splash(other, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void aSplashIsSpentByOneClap() {
    learn(1);
    PairCooldowns.set(bench.handler("unarmed", "brewing", AbilitySlot.THIRD, GustDose.class), 0L);
    splash(bench.player, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));
    moves.clap();
    bench.advance(3);
    zombie.removeEffect(Id.minecraft("slowness"));
    zombie.setVelocity(Vec3.ZERO);

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aSelfHealingSplashDoesNotArmTheClap() {
    learn(1);
    splash(bench.player, EffectInstance.of(Id.minecraft("instant_health"), 1, 0),
        EffectInstance.of(Id.minecraft("regeneration"), 900, 0));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(bench.player.heardSounds()).isEmpty();
    splash(bench.player, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));
    moves.clap();
    bench.advance(3);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aHealingSplashDoesNotReplaceAStoredSlownessSplash() {
    learn(1);
    splash(bench.player, EffectInstance.of(Id.minecraft("slowness"), 1800, 0));
    splash(bench.player, EffectInstance.of(Id.minecraft("instant_health"), 1, 0));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aHarmingSplashIsNeverRepeated() {
    learn(3);
    splash(bench.player, EffectInstance.of(Id.minecraft("instant_damage"), 1, 1));

    moves.clap();
    bench.advance(3);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(zombie.hasEffect(Id.minecraft("instant_damage"))).isFalse();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aCloudsInstantEffectIsNotDosed() {
    learn(1);
    cloud("harming");

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("instant_damage"))).isFalse();
  }

  @Test
  void aCloudsBuffIsNotBlownOntoMobs() {
    learn(1);
    cloud("swiftness");

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void theSplashGustBlowsFromWhereThePotionBrokeInItsColour() {
    learn(1);
    EffectInstance slowness = EffectInstance.of(Id.minecraft("slowness"), 1800, 0);
    splash(bench.player, slowness);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.clap();

      assertThat(spy.named("gust")).singleElement().satisfies((UnarmedCueSpy.Sent gust) -> {
        assertThat(gust.at().position()).isEqualTo(new Vec3(0.5D, SignatureBench.Y, 2.5D));
        assertThat(gust.args().color("tint", null)).isEqualTo(BrewFx.color(List.of(slowness)));
      });
    }
  }
}
