package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.adaptation.nether.NetherLavaSwim;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NetherMasterworkLavabornTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");

  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    AdaptPorts.uninstall(ClientFeatures.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void withoutTheClientModEyesInLavaGetHiddenFireResistanceUntilTheyLeave() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 62, 0, "lava");

    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    EffectInstance ward = player.effect(FIRE_RESISTANCE);
    assertThat(ward.particles()).isFalse();
    assertThat(ward.icon()).isFalse();
    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();

    world.set(0, 62, 0, "air");
    adapt.awaitTicks(() -> !player.hasEffect(FIRE_RESISTANCE), 5000L);
  }

  @Test
  void leavingLavaPutsOutTheFireItSet() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    player.setFireTicks(300);

    world.set(0, 61, 0, "air");
    adapt.awaitTicks(() -> player.fireTicks() == 0, 5000L);

    assertThat(player.fireTicks()).isZero();
  }

  @Test
  void feetInLavaAreWardedAndLavaDamageIsCancelled() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");

    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.LAVA, Id.minecraft("lava"), 4D, base -> base));

    assertThat(burn.isCancelled()).isTrue();
  }

  @Test
  void lavaStillBurnsWithoutMasterwork() {
    world.set(0, 61, 0, "lava");

    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.LAVA, Id.minecraft("lava"), 4D, base -> base));

    assertThat(burn.isCancelled()).isFalse();
  }

  @Test
  void aMasterworkedPlayerUnderLavaSwimsTheWayTheyMove() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");
    world.set(0, 62, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);

    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.1D, 0D, 0D)));

    assertThat(player.velocity().x()).isCloseTo(0.2D, within(1.0E-9D));
  }

  @Test
  void hungerDrainsTwiceAsFastUnderLava() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");
    world.set(0, 62, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    float start = player.exhaustion();

    player.setExhaustion(start + 1F);
    adapt.awaitTicks(() -> player.exhaustion() >= start + 2F, 5000L);

    assertThat(player.exhaustion()).isEqualTo(start + 2F);
  }

  @Test
  void aLongerFireResistanceIsNeitherShortenedNorTakenAway() {
    EffectInstance potion = EffectInstance.of(FIRE_RESISTANCE, 3600, 0);
    player.addEffect(potion);

    assertThat(NetherLavaSwim.lavaWard(player, 60)).isFalse();
    NetherLavaSwim.clearLavaWard(player, 60);

    assertThat(player.effect(FIRE_RESISTANCE)).isEqualTo(potion);
  }

  @Test
  void theWardRefreshesAndIsRemovedWithoutTouchingAShortPotion() {
    assertThat(NetherLavaSwim.lavaWard(player, 60)).isTrue();
    assertThat(NetherLavaSwim.lavaWard(player, 60)).isTrue();
    NetherLavaSwim.clearLavaWard(player, 60);
    assertThat(player.hasEffect(FIRE_RESISTANCE)).isFalse();

    EffectInstance potion = EffectInstance.of(FIRE_RESISTANCE, 40, 0);
    player.addEffect(potion);
    NetherLavaSwim.clearLavaWard(player, 60);
    assertThat(player.effect(FIRE_RESISTANCE)).isEqualTo(potion);
  }

  @Test
  void withTheClientModEyesInLavaGetLavaSightUntilTheyLeave() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.FX_CUES;
      }
    });
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 62, 0, "lava");

    adapt.awaitTicks(() -> player.hasEffect(NetherDeclarations.LAVA_SIGHT.id()), 5000L);
    assertThat(player.hasEffect(NIGHT_VISION)).isFalse();

    world.set(0, 62, 0, "air");
    adapt.awaitTicks(() -> !player.hasEffect(NetherDeclarations.LAVA_SIGHT.id()), 5000L);
  }

  @Test
  void fireTicksFromLavaAreCancelledAndPutOut() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");
    player.setFireTicks(200);

    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.FIRE_TICK, Id.minecraft("on_fire"), 1D, base -> base));

    assertThat(burn.isCancelled()).isTrue();
    assertThat(player.fireTicks()).isZero();
  }

  @Test
  void hungerDrainsAtTheUsualRateWithOnlyFeetInLava() {
    profile.getData().addMasterwork(SkillNether.ID);
    world.set(0, 61, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);
    float start = player.exhaustion();

    player.setExhaustion(start + 1F);
    long settled = System.currentTimeMillis() + 1500L;
    adapt.awaitTicks(() -> System.currentTimeMillis() > settled, 5000L);

    assertThat(player.exhaustion()).isEqualTo(start + 1F);
  }

  @Test
  void anUnmasterworkTakesTheLavaWardAwayAtOnce() {
    masterwork();
    world.set(0, 61, 0, "lava");
    adapt.awaitTicks(() -> player.hasEffect(FIRE_RESISTANCE), 5000L);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillNether.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(player.hasEffect(FIRE_RESISTANCE)).isFalse();
    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.LAVA, Id.minecraft("lava"), 4D, base -> base));
    assertThat(burn.isCancelled()).isFalse();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("nether");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether"))).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
