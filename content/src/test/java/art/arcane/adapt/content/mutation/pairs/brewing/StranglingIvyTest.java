package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Herbalism, first ability: Strangling Ivy drags fliers hit by a harmful brew to the ground. */
class StranglingIvyTest {
  private static final int Y = SignatureBench.Y;
  private static final int SETTLED = 18;
  private static final int HELD_LEVEL_1 = 6 + 10 + 60;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
    for (int x = -14; x <= 14; x++) {
      for (int z = -14; z <= 14; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "herbalism", AbilitySlot.FIRST, level);
  }

  private FakeLiving flier(String type, double x, double height, double z) {
    FakeLiving flier = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, Y + height, z)));
    flier.trait(EntityTrait.MONSTER);
    flier.trait(EntityTrait.ENEMY);
    return flier;
  }

  private void splash(FakeLiving... hit) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), bench.player.location(), hit);
  }

  @Test
  void aPoisonSplashDragsAPhantomToTheGroundAndHoldsIt() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);

    splash(phantom);
    bench.advance(SETTLED);

    assertThat(phantom.location().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(Roots.rooted(phantom)).isTrue();
    assertThat(phantom.hasGravity()).isTrue();
    assertThat(phantom.effect(BrewTestKit.POISON).durationTicks()).isEqualTo(1350);
  }

  @Test
  void theHoldEndsAfterItsLengthAndLetsTheCreatureGo() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);
    phantom.setGravity(false);

    splash(phantom);
    bench.advance(HELD_LEVEL_1 - 4);
    assertThat(Roots.rooted(phantom)).isTrue();
    bench.advance(10);

    assertThat(Roots.rooted(phantom)).isFalse();
    assertThat(phantom.hasGravity()).isFalse();
  }

  @Test
  void aRoofCloseOverThePhantomDoesNotBreakTheGrip() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 3D, 0.5D);
    bench.world.set(new BlockPos(0, Y + 4, 0), FakeBlockState.of("stone"));

    splash(phantom);
    bench.advance(SETTLED);

    assertThat(phantom.location().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(Roots.rooted(phantom)).isTrue();
  }

  @Test
  void blazesAndBreezesAreDraggedToo() {
    learn(1);
    FakeLiving blaze = flier("blaze", 0.5D, 4D, 0.5D);
    FakeLiving breeze = flier("breeze", 2.5D, 3D, 0.5D);

    splash(blaze, breeze);
    bench.advance(SETTLED);

    assertThat(blaze.location().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(breeze.location().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(Roots.rooted(blaze)).isTrue();
    assertThat(Roots.rooted(breeze)).isTrue();
  }

  @Test
  void aGhastIsPulledDownToTwoBlocksAboveTheAnchor() {
    learn(1);
    FakeLiving ghast = flier("ghast", 0.5D, 5D, 0.5D);

    splash(ghast);
    bench.advance(SETTLED);

    assertThat(ghast.location().y()).isCloseTo(Y - 1 + 2, within(1.0E-9D));
  }

  @Test
  void aSpiderClimbingAWallIsPulledOffIt() {
    learn(1);
    FakeLiving spider = flier("spider", 0.5D, 3D, 0.5D);
    spider.setClimbing(true);

    splash(spider);
    bench.advance(SETTLED);

    assertThat(spider.location().y()).isCloseTo(Y, within(1.0E-9D));
    assertThat(Roots.rooted(spider)).isTrue();
  }

  @Test
  void aMobStandingOnTheGroundIsLeftAlone() {
    learn(1);
    FakeLiving zombie = flier("zombie", 0.5D, 0D, 0.5D);
    zombie.setOnGround(true);

    splash(zombie);
    bench.advance(SETTLED);

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void noGroundWithinReachMeansNoEffect() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 12D, 0.5D);

    splash(phantom);
    bench.advance(SETTLED);

    assertThat(phantom.location().y()).isCloseTo(Y + 12, within(1.0E-9D));
    assertThat(Roots.rooted(phantom)).isFalse();
  }

  @Test
  void aLevelChangeLengthensTheReachAndTheHold() {
    FakeLiving high = flier("phantom", 0.5D, 8D, 0.5D);
    learn(1);
    splash(high);
    bench.advance(SETTLED);
    assertThat(Roots.rooted(high)).isFalse();

    bench.kit.learn("brewing", "herbalism", AbilitySlot.FIRST, 3);
    splash(high);
    bench.advance(SETTLED);
    assertThat(Roots.rooted(high)).isTrue();
    bench.advance(HELD_LEVEL_1 - SETTLED + 10);
    assertThat(Roots.rooted(high)).isTrue();
    bench.advance(40);
    assertThat(Roots.rooted(high)).isFalse();
  }

  @Test
  void bossesAreNeverDragged() {
    learn(3);
    FakeLiving boss = flier("phantom", 0.5D, 5D, 0.5D);
    boss.trait(EntityTrait.BOSS);

    splash(boss);
    bench.advance(SETTLED);

    assertThat(boss.location().y()).isCloseTo(Y + 5, within(1.0E-9D));
    assertThat(Roots.rooted(boss)).isFalse();
  }

  @Test
  void anAirbornePlayerOnlyGetsHalvedSpeedAndSlownessOne() {
    learn(1);
    FakePlayer glider = bench.platform.player("Glider", 0.5D, Y + 5D, 0.5D);
    glider.setGliding(true);
    glider.setVelocity(new Vec3(2D, 0D, 0D));

    splash(glider);
    bench.advance(SETTLED);

    assertThat(glider.location().y()).isCloseTo(Y + 5, within(1.0E-9D));
    assertThat(glider.velocity().x()).isCloseTo(1D, within(1.0E-9D));
    assertThat(glider.effect(BrewTestKit.SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(glider.effect(BrewTestKit.SLOWNESS).amplifier()).isZero();
    assertThat(Roots.rooted(glider)).isFalse();
  }

  @Test
  void claimedLandIsSkipped() {
    learn(1);
    Protector claim = new Claim(5D);
    AdaptApi.protection().register(claim);
    try {
      FakeLiving phantom = flier("phantom", 10.5D, 5D, 0.5D);

      splash(phantom);
      bench.advance(SETTLED);

      assertThat(Roots.rooted(phantom)).isFalse();
      assertThat(phantom.location().y()).isCloseTo(Y + 5, within(1.0E-9D));
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void groundAPlayerBuiltIsNotAnAnchor() {
    learn(1);
    XpProvenance.recordPlacement(bench.world.blockAt(0, Y - 1, 0), bench.player);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);

    splash(phantom);
    bench.advance(SETTLED);

    assertThat(Roots.rooted(phantom)).isFalse();
  }

  @Test
  void aThrowGroundsNoMoreThanItsCap() {
    learn(1);
    FakeLiving[] flock = new FakeLiving[5];
    for (int i = 0; i < flock.length; i++) {
      flock[i] = flier("phantom", -4D + i * 2D, 5D, 0.5D);
    }

    splash(flock);
    bench.advance(SETTLED);

    long held = List.of(flock).stream().filter(Roots::rooted).count();
    assertThat(held).isEqualTo(3);
  }

  @Test
  void aSplashSomeoneElseBrewedGrowsNoIvy() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);
    PlayerRef other = bench.platform.player("OtherBrewer", 6.5D, Y, 6.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(other, Potions.Type.SPLASH, "poison"), bench.player.location(), phantom);
    bench.advance(SETTLED);

    assertThat(Roots.rooted(phantom)).isFalse();
  }

  @Test
  void aHelpfulSplashGrowsNoIvy() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "regeneration"), bench.player.location(), phantom);
    bench.advance(SETTLED);

    assertThat(Roots.rooted(phantom)).isFalse();
  }

  @Test
  void aCreatureKnockedFarFromItsSpotIsReleased() {
    learn(1);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);
    splash(phantom);
    bench.advance(SETTLED);
    assertThat(Roots.rooted(phantom)).isTrue();

    phantom.moveTo(new Loc(bench.world, 9.5D, Y, 0.5D));
    bench.advance(3);

    assertThat(Roots.rooted(phantom)).isFalse();
  }

  @Test
  void aLingeringCloudGroundsEachCreatureOnceAndHonoursTheCap() {
    learn(1);
    FakeLiving[] flock = new FakeLiving[4];
    for (int i = 0; i < flock.length; i++) {
      flock[i] = flier("phantom", -3D + i * 2D, 5D, 0.5D);
    }
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    Brews.stampCloud(cloud, bench.player.uuid());
    for (int round = 0; round < 3; round++) {
      bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"),
          List.of(EffectInstance.of(BrewTestKit.POISON, 200, 0)), List.of(flock)));
    }
    bench.advance(SETTLED);

    assertThat(List.of(flock).stream().filter(Roots::rooted).count()).isEqualTo(3);
  }

  @Test
  void theIvyCueCarriesTheClimbAndTheHold() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.STRANGLING_IVY);
    FakeLiving phantom = flier("phantom", 0.5D, 5D, 0.5D);

    splash(phantom);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("climb", 0)).isEqualTo(6);
    assertThat(cues.getFirst().args().integer("ticks", 0)).isEqualTo(6 + 10 + 60 + 6);
    assertThat(cues.getFirst().args().vector("top", Vec3.ZERO).y()).isCloseTo(Y + 5, within(1.0E-9D));
  }

  /** Refuses building east of a line. */
  private record Claim(double x) implements Protector {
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
      return (check != ProtectionCheck.BLOCK_PLACE && check != ProtectionCheck.REGION) || location == null || location.x() <= x;
    }
  }
}
