package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, first ability: Ready Remedy drinks the right potion before the hazard lands. */
class ReadyRemedyTest {
  private static final int Y = SignatureBench.Y;
  private static final Id POTION = Id.minecraft("potion");
  private static final Id BOTTLE = Id.minecraft("glass_bottle");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ReadyRemedy remedy;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
    BrewBench.registries(bench);
    InsightReads.forget(bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("discovery", "brewing", AbilitySlot.FIRST, level);
    remedy = bench.handler("discovery", "brewing", AbilitySlot.FIRST, ReadyRemedy.class);
    assertThat(remedy).isNotNull();
  }

  private void lavaAhead() {
    bench.world.set(new BlockPos(0, Y - 1, 2), FakeBlockState.of("lava"));
    bench.player.setOnGround(true);
    bench.player.setVelocity(new Vec3(0D, 0D, 0.2D));
  }

  private void floor() {
    bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of("stone"));
  }

  private static EffectInstance fireResistance(int ticks, int amplifier) {
    return EffectInstance.of(BrewBench.FIRE_RESISTANCE, ticks, amplifier);
  }

  @Test
  void lavaInTheNextBlocksDrinksFireResistanceBeforeContact() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "ready_remedy");

    remedy.check(bench.player);

    assertThat(bench.player.effect(BrewBench.FIRE_RESISTANCE)).satisfies((EffectInstance effect) ->
        assertThat(effect.durationTicks()).isEqualTo(5400));
    assertThat(bench.count(POTION)).isZero();
    assertThat(bench.count(BOTTLE)).isEqualTo(1);
    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.args().integer("hazard", -1)).isEqualTo(ReadyRemedy.Hazard.LAVA.ordinal()));
  }

  @Test
  void lavaFarAheadOrBesideTheWayChangesNothing() {
    learn(1);
    bench.world.set(new BlockPos(0, Y - 1, 8), FakeBlockState.of("lava"));
    bench.player.setOnGround(true);
    bench.player.setVelocity(new Vec3(0D, 0D, 0.2D));
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isFalse();
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void aLongFallDrinksSlowFallingMidAir() {
    learn(1);
    floor();
    bench.player.setOnGround(false);
    bench.player.setFallDistance(20F);
    bench.player.setVelocity(new Vec3(0D, -0.6D, 0D));
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.SLOW_FALLING, 1800, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.effect(BrewBench.SLOW_FALLING)).satisfies((EffectInstance effect) ->
        assertThat(effect.durationTicks()).isEqualTo(2700));
  }

  @Test
  void aShortFallDoesNothing() {
    learn(1);
    floor();
    bench.player.setOnGround(false);
    bench.player.setFallDistance(4F);
    bench.player.setVelocity(new Vec3(0D, -0.6D, 0D));
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.SLOW_FALLING, 1800, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.SLOW_FALLING)).isFalse();
  }

  @Test
  void airBelowHalfWithNoPocketAboveDrinksWaterBreathing() {
    learn(1);
    int eye = bench.player.eyeLocation().blockY();
    for (int dy = 0; dy <= 5; dy++) {
      bench.world.set(new BlockPos(0, eye + dy, 0), FakeBlockState.of("water"));
    }
    bench.player.setRemainingAir(100);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.WATER_BREATHING, 3600, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.WATER_BREATHING)).isTrue();
  }

  @Test
  void anAirPocketWithinReachKeepsTheBottleCorked() {
    learn(1);
    int eye = bench.player.eyeLocation().blockY();
    bench.world.set(new BlockPos(0, eye, 0), FakeBlockState.of("water"));
    bench.player.setRemainingAir(100);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.WATER_BREATHING, 3600, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.WATER_BREATHING)).isFalse();
  }

  @Test
  void aReadyCaveSpiderWithinFourBlocksDrinksRegeneration() {
    learn(1);
    DiscoveryMob spider = threat("cave_spider", 2.5D);
    read(spider);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.REGENERATION)).isTrue();
  }

  @Test
  void aPoisonerYouNeverReadIsIgnored() {
    learn(1);
    threat("cave_spider", 2.5D);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.REGENERATION)).isFalse();
  }

  @Test
  void healingIsNeverDrunkEvenWithTheHazardComing() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.INSTANT_HEALTH, 1, 0)));
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0), EffectInstance.of(BrewBench.INSTANT_HEALTH, 1, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isFalse();
    assertThat(bench.count(POTION)).isEqualTo(2);
  }

  @Test
  void theStrongestMatchingPotionIsDrunkFirst() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(1800, 1)));

    remedy.check(bench.player);

    assertThat(bench.player.effect(BrewBench.FIRE_RESISTANCE).amplifier()).isEqualTo(1);
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void aSplashBottleIsBrokenOnYourself() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.bottle("splash_potion", fireResistance(2400, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isTrue();
    assertThat(bench.count(Id.minecraft("splash_potion"))).isZero();
  }

  @Test
  void aPlayerFightInTheLastTenSecondsSuspendsEveryTrigger() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    FakePlayer rival = bench.platform.player("Rival", 5D, Y, 5D);
    new CombatTag.Feed().on(new EntityDamageByEntityEvent(bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isFalse();
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void eachHazardKindWaitsThirtySecondsButOtherKindsStillAnswer() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    remedy.check(bench.player);
    bench.player.removeEffect(BrewBench.FIRE_RESISTANCE);

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isFalse();
    assertThat(bench.count(POTION)).isEqualTo(1);
    floor();
    bench.player.setOnGround(false);
    bench.player.setFallDistance(20F);
    bench.player.setVelocity(new Vec3(0D, -0.6D, 0D));
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.SLOW_FALLING, 1800, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.hasEffect(BrewBench.SLOW_FALLING)).isTrue();
  }

  @Test
  void theTopLevelStretchesThePotionTwiceAsLong() {
    learn(3);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));

    remedy.check(bench.player);

    assertThat(bench.player.effect(BrewBench.FIRE_RESISTANCE).durationTicks()).isEqualTo(7200);
  }

  @Test
  void anAutoDrinkPaysNoBrewingExperience() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));
    double before = bench.profile.getData().getSkillLine("brewing").getXp();

    remedy.check(bench.player);

    assertThat(bench.profile.getData().getSkillLine("brewing").getXp()).isEqualTo(before);
  }

  @Test
  void aTickOfTheAbilityLooksAheadOnItsOwn() {
    learn(1);
    lavaAhead();
    bench.player.inventory().addItem(BrewBench.potion(fireResistance(3600, 0)));

    remedy.onTick();
    bench.advance(2);

    assertThat(bench.player.hasEffect(BrewBench.FIRE_RESISTANCE)).isTrue();
    assertThat(bench.count(BOTTLE)).isEqualTo(1);
  }

  private DiscoveryMob threat(String type, double x) {
    DiscoveryMob mob = bench.world.add(new DiscoveryMob(Id.minecraft(type), new Loc(bench.world, x, Y, 0.5D)));
    bench.platform.host().track(mob);
    return mob;
  }

  private void read(DiscoveryMob mob) {
    long now = AdaptApi.clock().millis();
    InsightReads.observe(bench.player, mob, now, 0L);
    InsightReads.observe(bench.player, mob, now, 0L);
  }
}
