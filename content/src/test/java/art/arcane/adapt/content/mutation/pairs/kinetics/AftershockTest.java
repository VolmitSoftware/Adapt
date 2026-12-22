package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.adaptation.kinetics.KineticsShockwave;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Chronos, second ability: Aftershock strikes the ground of every landed smash a second time. */
class AftershockTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving struck;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "chronos", SkillChronos.class);
    k.holdMace();
    struck = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void halfASecondAfterASmashTheEchoHitsTheSameGroundForFortyPercent() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    FakeLiving near = k.zombie(3.5D, 0.5D);
    FakeLiving far = k.zombie(8.0D, 0.5D);

    k.smash(struck, 4F);
    double before = near.damageTaken();
    k.bench.advance(12);

    assertThat(before).isZero();
    assertThat(near.damageTaken()).isCloseTo(echo(4D, 0.4D), within(1.0E-9D));
    assertThat(struck.damageTaken()).isCloseTo(echo(4D, 0.4D), within(1.0E-9D));
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theEchoThrowsCreaturesAwayFromTheImpactAgain() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    FakeLiving near = k.zombie(3.0D, 0.5D);

    k.smash(struck, 4F);
    k.bench.advance(12);

    assertThat(near.velocity().x()).isPositive();
    assertThat(near.velocity().y()).isPositive();
  }

  @Test
  void aFortyBlockSmashEchoesLikeATenBlockOne() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    FakeLiving apart = k.zombie(31.5D, 0.5D);

    k.smash(struck, 40F);
    k.bench.advance(12);
    k.smash(apart, 10F);
    k.bench.advance(12);

    assertThat(struck.damageTaken()).isCloseTo(apart.damageTaken(), within(1.0E-9D));
    assertThat(struck.damageTaken()).isCloseTo(echo(10D, 0.4D), within(1.0E-9D));
  }

  @Test
  void aHigherLevelEchoesHarderAndFurther() {
    k.learn(AbilitySlot.SECOND, 3, Aftershock.class);
    FakeLiving wide = k.zombie(5.3D, 0.5D);

    k.smash(struck, 4F);
    k.bench.advance(12);

    assertThat(wide.damageTaken()).isCloseTo(echo(4D, 0.7D), within(1.0E-9D));
  }

  @Test
  void aLevelOneEchoDoesNotReachFourBlocks() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    FakeLiving wide = k.zombie(5.5D, 0.5D);

    k.smash(struck, 4F);
    k.bench.advance(12);

    assertThat(wide.damageTaken()).isZero();
  }

  @Test
  void playersTakeHalfTheEchoAtMostEightPoints() {
    k.learn(AbilitySlot.SECOND, 3, Aftershock.class);
    FakePlayer rival = rival();

    k.smash(struck, 40F);
    k.bench.advance(12);

    assertThat(echo(10D, 0.7D) * 0.5D).isGreaterThan(8D);
    assertThat(rival.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aSmallerEchoIsHalvedForPlayersBelowTheCap() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    FakePlayer rival = rival();

    k.smash(struck, 4F);
    k.bench.advance(12);

    assertThat(rival.damageTaken()).isCloseTo(echo(4D, 0.4D) * 0.5D, within(1.0E-9D));
  }

  @Test
  void anEchoNeverEchoesAndIsNotASmashToOtherHooks() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);

    k.smash(struck, 4F);
    k.bench.advance(60);

    assertThat(struck.damageTaken()).isCloseTo(echo(4D, 0.4D), within(1.0E-9D));
    assertThat(struck.lastDamageType()).isEqualTo(Aftershock.ECHO_DAMAGE);
    assertThat(struck.lastDamageType()).isNotEqualTo(Id.minecraft("mace_smash"));
    assertThat(struck.lastDamageSource()).isEqualTo(k.bench.player);
    assertThat(KineticsShockwave.thrown(struck.uuid())).isNull();
  }

  @Test
  void aShortFallLeavesNoEcho() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);

    k.smash(struck, 1F);
    k.bench.advance(12);

    assertThat(struck.damageTaken()).isZero();
  }

  @Test
  void onSpigotTheEchoFollowsTheMaceSmashHit() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    Adaptation<?> temporalEcho = k.bench.registry.getAdaptation(ChronosTemporalEcho.ID);
    assertThat(PlayerPreferences.set(temporalEcho, k.bench.profile, ChronosTemporalEcho.MELEE,
        CommonPreferences.Toggle.OFF)).isTrue();
    try (MockedStatic<AdaptApi> api = k.bukkit()) {
      k.bench.player.setFallDistance(4F);
      k.bench.adapt.post(k.damage(struck, "mace_smash", 20D));
      k.bench.advance(12);
    }

    assertThat(struck.damageTaken()).isCloseTo(echo(4D, 0.4D), within(1.0E-9D));
  }

  @Test
  void protectionStopsTheEcho() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);
    Protector deny = new Denial();
    AdaptApi.protection().register(deny);
    try {
      k.smash(struck, 4F);
      k.bench.advance(12);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(struck.damageTaken()).isZero();
  }

  @Test
  void anEchoDoesNotLandForAPlayerWhoLeft() {
    k.learn(AbilitySlot.SECOND, 1, Aftershock.class);

    k.smash(struck, 4F);
    k.bench.player.setOnline(false);
    k.bench.advance(12);

    assertThat(struck.damageTaken()).isZero();
  }

  private double echo(double fall, double share) {
    return MaceSmash.damage(fall, k.bench.player.inventory().mainHand()) * share;
  }

  private FakePlayer rival() {
    return k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }

  /** Refuses every PvE and PvP check, as a protected region does. */
  private static final class Denial implements Protector {
    @Override
    public String name() {
      return "region";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }
}
