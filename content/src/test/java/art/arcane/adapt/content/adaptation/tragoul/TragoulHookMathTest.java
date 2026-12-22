package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The small hooks on TragOul's classes that need no running server. */
class TragoulHookMathTest {
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private TestPlatform platform;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
  }

  @Test
  void aLanceGenerationIsStampedReadAndCleared() {
    FakeLiving corpse = zombie();
    assertThat(PairLanceChain.generation(corpse)).isZero();
    assertThat(PairLanceChain.mayFollowUp(corpse)).isTrue();

    PairLanceChain.stamp(corpse, 2);
    assertThat(PairLanceChain.generation(corpse)).isEqualTo(2);
    assertThat(PairLanceChain.mayFollowUp(corpse)).isTrue();

    PairLanceChain.stamp(corpse, PairLanceChain.MAX_GENERATION, Id.adapt("test/arrow"));
    assertThat(PairLanceChain.mayFollowUp(corpse)).isFalse();
    assertThat(PairLanceChain.origin(corpse)).isEqualTo(Id.adapt("test/arrow"));

    PairLanceChain.stamp(corpse, 0);
    assertThat(PairLanceChain.generation(corpse)).isZero();
    assertThat(PairLanceChain.origin(corpse)).isNull();
  }

  @Test
  void aServantsOwnerIsReadFromItsTag() {
    FakeLiving servant = zombie();
    UUID owner = UUID.randomUUID();
    assertThat(ServantRoles.owner(servant)).isNull();

    servant.data().set(DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING), owner.toString());

    assertThat(ServantRoles.owner(servant)).isEqualTo(owner);
  }

  @Test
  void aShareReplacesTheEvenSplitAndKeepsTheBonus() {
    assertThat(TragoulGlobe.splitDamage(12D, 2, 1D, 0D)).isCloseTo(TragoulGlobe.damagePerEntity(12D, 2, 1D), within(1.0E-9D));
    assertThat(TragoulGlobe.splitDamage(12D, 2, 1D, 0.5D)).isCloseTo(7D, within(1.0E-9D));
    assertThat(TragoulGlobe.splitDamage(Double.NaN, 2, 1D, 0.5D)).isZero();
  }

  @Test
  void theLargestRegisteredShareWinsUntilItIsCancelled() {
    PlayerRef player = mock(PlayerRef.class);
    Subscription low = TragoulGlobe.splitShare(Id.adapt("test/low"), (PlayerRef who, Double hit) -> 0.25D);
    Subscription high = TragoulGlobe.splitShare(Id.adapt("test/high"), (PlayerRef who, Double hit) -> hit / 40D);

    assertThat(TragoulGlobe.shareOf(player, 20D)).isEqualTo(0.5D);
    high.cancel();
    assertThat(TragoulGlobe.shareOf(player, 20D)).isEqualTo(0.25D);
    low.cancel();
    assertThat(TragoulGlobe.shareOf(player, 20D)).isZero();
  }

  @Test
  void extraDeathSenseTargetsAnswerOnlyForMobs() {
    PlayerRef owner = mock(PlayerRef.class);
    PlayerRef other = mock(PlayerRef.class);
    FakeLiving mob = zombie();
    Subscription subscription = TragoulDeathSense.extraTargets(Id.adapt("test/sense"),
        (PlayerRef who, LivingRef target) -> GlowColor.AQUA);

    assertThat(TragoulDeathSense.extraColor(owner, mob)).isEqualTo(GlowColor.AQUA);
    assertThat(TragoulDeathSense.extraColor(owner, other)).isNull();
    subscription.cancel();
    assertThat(TragoulDeathSense.extraColor(owner, mob)).isNull();
  }

  @Test
  void aMarkedMobCarriesTheOwnersPlagueWhileAfflicted() {
    PlayerRef owner = mock(PlayerRef.class);
    when(owner.uuid()).thenReturn(UUID.randomUUID());
    FakeLiving mob = zombie();
    mob.addEffect(EffectInstance.of(POISON, 200, 0));
    TragoulPlague plague = new TragoulPlague(null, new TragoulPlague.Settings() {
      @Override
      public boolean ignorePassiveMobs() {
        return false;
      }

      @Override
      public int maxSpreadTargets() {
        return 4;
      }

      @Override
      public int amplifierBonus() {
        return 1;
      }

      @Override
      public int maxGenerations() {
        return 2;
      }

      @Override
      public long afflictionFreshnessMillis() {
        return 10_000L;
      }

      @Override
      public double spreadRadius(int level) {
        return 8D;
      }

      @Override
      public int spreadDurationTicks(int level) {
        return 100;
      }
    }, (PlayerRef who, int spread) -> {
    });
    assertThat(plague.affliction(mob, owner)).isEqualTo(TragoulNova.Affliction.NONE);

    TragoulPlague.markOwner(mob, owner);

    assertThat(plague.affliction(mob, owner)).isEqualTo(TragoulNova.Affliction.POISON);
  }

  private FakeLiving zombie() {
    return platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 61D, 0.5D)));
  }
}
