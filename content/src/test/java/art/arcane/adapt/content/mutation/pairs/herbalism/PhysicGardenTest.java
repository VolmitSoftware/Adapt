package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** Herbalism leading Brewing, third ability: Physic Garden grows a lingering potion into a flower bed. */
class PhysicGardenTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final Id POPPY = Id.minecraft("poppy");
  private static final Id ALLIUM = Id.minecraft("allium");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final double Y = SignatureBench.Y;
  private static final int GROWN = 15;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    floor("grass_block");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "brewing", AbilitySlot.THIRD, PhysicGarden.class)).isNotNull();
    bench.upgrade("brewing", MasterDistiller.class, 1);
  }

  private void floor(String block) {
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of(block));
      }
    }
  }

  private static FakeItem potion(EffectInstance... effects) {
    FakeItem potion = new FakeItem(LINGERING, 1);
    potion.setPotionContents(PotionContents.of(null).withCustomEffects(List.of(effects)));
    return potion;
  }

  private LingeringPotionSplashEvent splash(EntityRef thrower, FakeItem potion, double x, double z) {
    FakeProjectile thrown = new FakeProjectile(LINGERING, thrower.location());
    thrown.setShooter(thrower);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), new Loc(bench.world, x, Y, z)));
    return bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
  }

  private LingeringPotionSplashEvent splash(EntityRef thrower, FakeItem potion) {
    return splash(thrower, potion, 0.5D, 0.5D);
  }

  private int flowers(Id type) {
    int found = 0;
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        found += bench.world.blockAt(x, (int) Y, z).type().equals(type) ? 1 : 0;
      }
    }
    return found;
  }

  private double farthest(Id type, double cx, double cz) {
    double far = 0D;
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        if (bench.world.blockAt(x, (int) Y, z).type().equals(type)) {
          far = Math.max(far, Math.hypot(x - Math.floor(cx), z - Math.floor(cz)));
        }
      }
    }
    return far;
  }

  @Test
  void aLingeringPotionOnGrassGrowsMatchingFlowersAndTheCloudIsGone() {
    learn(1);

    LingeringPotionSplashEvent event = splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
    bench.advance(GROWN);

    assertThat(event.isCancelled()).isTrue();
    assertThat(event.cloud().isValid()).isFalse();
    assertThat(flowers(POPPY)).isBetween(8, 29);
    assertThat(farthest(POPPY, 0.5D, 0.5D)).isLessThanOrEqualTo(3D);
  }

  @Test
  void onPaperTheBottleStillSplashesInThePotionsColour() {
    learn(1);
    FakeItem potion = potion(EffectInstance.of(REGENERATION, 900, 0));

    try (MockedStatic<AdaptApi> paper = paper()) {
      splash(bench.player, potion);
      bench.advance(200);
    }

    assertThat(sent(BrewFx.swirl(Rgb.of(0xCD5CAB)))).isPositive();
    assertThat(sent(Particles.itemCrack(potion))).isPositive();
    assertThat(bench.player.heardSounds()).as("once, not on every pulse").containsOnlyOnce(SPLASH_BREAK);
  }

  @Test
  void onPaperPlayersWithTheModHearTheBottleBreakToo() {
    learn(1);
    CueClients clients = CueClients.install(bench.adapt, bench.player);
    FakePlayer plain = clients.plain(2D, Y, 2D);

    try (MockedStatic<AdaptApi> paper = paper()) {
      splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
    }

    assertThat(bench.player.heardSounds()).containsOnlyOnce(SPLASH_BREAK);
    assertThat(plain.heardSounds()).containsOnlyOnce(SPLASH_BREAK);
  }

  @Test
  void onAModServerTheGameSplashesTheBottleItself() {
    learn(1);
    FakeItem potion = potion(EffectInstance.of(REGENERATION, 900, 0));

    splash(bench.player, potion);
    bench.advance(200);

    assertThat(sent(Particles.itemCrack(potion))).isZero();
    assertThat(bench.player.heardSounds()).doesNotContain(SPLASH_BREAK);
  }

  private static MockedStatic<AdaptApi> paper() {
    AdaptPlatform real = AdaptApi.platform();
    PlatformHost host = mock(PlatformHost.class, delegatesTo(real.host()));
    doReturn(PlatformFamily.BUKKIT).when(host).family();
    AdaptPlatform platform = new AdaptPlatform(host, real.scheduler(), real.fx(), real.viewers(), real.menus(),
        real.permissions(), real.protection(), real.recipes());
    MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::platform).thenReturn(platform);
    return api;
  }

  private int sent(ParticleSpec spec) {
    int count = 0;
    for (RecordingFx.Particle particle : bench.platform.fx().particles()) {
      count += particle.spec().equals(spec) ? particle.count() : 0;
    }
    return count;
  }

  @Test
  void aHarmfulPotionGrowsAlliumInstead() {
    learn(1);

    splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)));
    bench.advance(GROWN);

    assertThat(flowers(ALLIUM)).isPositive();
    assertThat(flowers(POPPY)).isZero();
  }

  @Test
  void aHigherLevelGrowsWiderAndLastsLonger() {
    learn(3);

    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
    bench.advance(GROWN);

    assertThat(farthest(POPPY, 0.5D, 0.5D)).isGreaterThan(3.5D).isLessThanOrEqualTo(5D);
    bench.advance(1300);
    assertThat(flowers(POPPY)).as("90 seconds in, a level 3 bed holds 120").isPositive();
    bench.advance(1200);
    assertThat(flowers(POPPY)).isZero();
  }

  @Test
  void aLevelOneBedFadesAfterSixtySeconds() {
    learn(1);

    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
    bench.advance(1100);
    assertThat(flowers(POPPY)).isPositive();
    bench.advance(150);

    assertThat(flowers(POPPY)).isZero();
  }

  @Test
  void everyPulseGivesFriendsTheirLastingEffectsAndFoesTheirs() {
    learn(1);
    FakeLiving foe = MutationKit.zombie(bench.world, 1.5D, Y, 0.5D);
    FakeItem brew = potion(EffectInstance.of(REGENERATION, 900, 0), EffectInstance.of(POISON, 900, 1));

    splash(bench.player, brew);
    bench.advance(GROWN);

    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(80);
    assertThat(bench.player.hasEffect(POISON)).as("never the owner").isFalse();
    assertThat(foe.effect(POISON).durationTicks()).isEqualTo(80);
    assertThat(foe.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(foe.hasEffect(REGENERATION)).as("hostile mobs get no help").isFalse();
  }

  @Test
  void instantEffectsLandAtHalfStrengthEveryOtherPulse() {
    learn(1);
    bench.player.setHealth(10D);
    FakeLiving foe = MutationKit.zombie(bench.world, 1.5D, Y, 0.5D);
    double before = foe.health();

    splash(bench.player, potion(EffectInstance.of(INSTANT_HEALTH, 1, 0), EffectInstance.of(INSTANT_DAMAGE, 1, 0)));
    bench.advance(GROWN);

    assertThat(bench.player.health()).isEqualTo(12D);
    assertThat(before - foe.health()).isEqualTo(3D);
    bench.advance(40);
    assertThat(bench.player.health()).as("the second pulse is quiet").isEqualTo(12D);
    bench.advance(40);
    assertThat(bench.player.health()).isEqualTo(14D);
  }

  @Test
  void harmfulPulsesSkipVillagersAnimalsAndPlayersWhereFightingIsOff() {
    learn(1);
    FakeLiving villager = bench.world.add(new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, 1.5D, Y, 0.5D)));
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 1.5D, Y, 1.5D)));
    FakePlayer bystander = bench.platform.player("Bystander", 0.5D, Y, 1.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, Y, 0.5D);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)));
      bench.advance(GROWN + 45);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(villager.hasEffect(POISON)).isFalse();
    assertThat(cow.hasEffect(POISON)).isFalse();
    assertThat(bystander.hasEffect(POISON)).isFalse();
    assertThat(zombie.hasEffect(POISON)).isTrue();
  }

  @Test
  void aPlayerWherePvpIsAllowedIsPoisonedByTheField() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, Y, 1.5D);

    splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)));
    bench.advance(GROWN + 45);

    assertThat(rival.hasEffect(POISON)).isTrue();
  }

  @Test
  void aRefusedPlacementKeepsTheVanillaCloud() {
    learn(1);
    Protector noBuild = new NoBuild();
    AdaptApi.protection().register(noBuild);
    LingeringPotionSplashEvent event;
    try {
      event = splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
      bench.advance(GROWN);
    } finally {
      AdaptApi.protection().unregister(noBuild);
    }

    assertThat(event.isCancelled()).isFalse();
    assertThat(event.cloud().isValid()).isTrue();
    assertThat(flowers(POPPY)).isZero();
  }

  @Test
  void stoneAMobsPotionAndAMissingMasterDistillerAllKeepTheVanillaCloud() {
    learn(1);
    floor("stone");
    LingeringPotionSplashEvent onStone = splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
    floor("grass_block");
    FakeLiving witch = MutationKit.zombie(bench.world, -3.5D, Y, 0.5D);
    LingeringPotionSplashEvent thrownByMob = splash(witch, potion(EffectInstance.of(REGENERATION, 900, 0)));
    bench.advance(GROWN);

    assertThat(onStone.isCancelled()).isFalse();
    assertThat(thrownByMob.isCancelled()).isFalse();
    assertThat(flowers(POPPY)).isZero();
  }

  @Test
  void breakingAnyFlowerEndsTheBedAtOnce() {
    learn(1);
    splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)));
    bench.advance(GROWN);
    int x = 0;
    int z = 0;
    outer:
    for (x = -3; x <= 3; x++) {
      for (z = -3; z <= 3; z++) {
        if (bench.world.blockAt(x, (int) Y, z).type().equals(ALLIUM)) {
          break outer;
        }
      }
    }
    FakeLiving foe = MutationKit.zombie(bench.world, 1.5D, Y, 0.5D);

    bench.world.set(new BlockPos(x, (int) Y, z), FakeBlockState.of("air"));
    bench.breakBlock(bench.world.blockAt(x, (int) Y, z));
    bench.advance(100);

    assertThat(flowers(ALLIUM)).isZero();
    assertThat(foe.hasEffect(POISON)).isFalse();
  }

  @Test
  void aNewBedBeyondTheCapEndsTheOldest() {
    learn(1);
    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)), -8.5D, 0.5D);
    bench.advance(GROWN);
    int first = flowers(POPPY);
    assertThat(first).isPositive();

    splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)), 8.5D, 0.5D);
    bench.advance(GROWN);

    assertThat(flowers(POPPY)).as("the first bed is gone").isZero();
    assertThat(flowers(ALLIUM)).isPositive();
  }

  @Test
  void aLevelThreeCasterKeepsThreeBedsAtOnce() {
    learn(3);
    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)), -8.5D, 0.5D);
    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)), 0.5D, 8.5D);
    splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)), 8.5D, 0.5D);
    bench.advance(GROWN);

    assertThat(farthest(POPPY, 0.5D, 0.5D)).isGreaterThan(7D);
    int three = flowers(POPPY);

    splash(bench.player, potion(EffectInstance.of(POISON, 900, 0)), 0.5D, -8.5D);
    bench.advance(GROWN);

    assertThat(flowers(POPPY)).isLessThan(three);
    assertThat(flowers(ALLIUM)).isPositive();
  }

  @Test
  void growingAndPulsingEachSendTheirCue() {
    learn(1);
    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      splash(bench.player, potion(EffectInstance.of(REGENERATION, 900, 0)));
      bench.advance(GROWN);

      List<HerbalismCueSpy.Sent> sent = spy.named("physic_garden");
      assertThat(sent).hasSizeGreaterThanOrEqualTo(2);
      assertThat(sent.get(0).args().flag("pulse")).isFalse();
      assertThat(sent.get(0).args().number("radius", 0D)).isEqualTo(3D);
      assertThat(sent.get(0).args().has("tint")).isTrue();
      assertThat(sent.get(1).args().flag("pulse")).isTrue();
    }
  }

  /** A region where players may not hurt each other. */
  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }

  /** A claim nobody may build in. */
  private static final class NoBuild implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
