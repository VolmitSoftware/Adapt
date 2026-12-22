package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Hunter, third ability: Staked Snare. */
class StakedSnareTest {
  private static final int SNARE_SLOT = 5;
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private KineticsBench k;
  private StakedSnare snare;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aPinningHitSpendsOneSnareStakesItAndRootsTheTargetAtLevelOne() {
    learn(1, 3);
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      k.bench.kit.hit(k.bench.player, zombie, HIT, false);

      assertThat(Roots.rooted(zombie)).isTrue();
      assertThat(snares()).isEqualTo(2);
      assertThat(snare.liveStakes(k.bench.player)).isEqualTo(1);
      assertThat(spy.named("staked_snare")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 0
          && sent.args().flag("staked"));
    }
    k.bench.advance(41);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void theRootGrowsWithTheLevel() {
    learn(3, 3);
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, zombie, HIT, false);
    k.bench.advance(61);

    assertThat(Roots.rooted(zombie)).isTrue();
    k.bench.advance(20);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void noSnareInTheInventoryMeansNoStakeAndNoRoot() {
    learn(3, 0);
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, zombie, HIT, false);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(snare.liveStakes(k.bench.player)).isZero();
  }

  @Test
  void aHitOutsideTheSweetRangeStakesNothing() {
    learn(3, 3);
    FakeLiving zombie = k.zombie(0.5D, 1.5D);
    k.bench.kit.hit(k.bench.player, zombie, HIT, false);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(snares()).isEqualTo(3);
  }

  @Test
  void atMostTwoStakesStandButEveryPinStillRoots() {
    learn(1, 5);
    FakeLiving a = k.zombie(-1.5D, 4.5D);
    FakeLiving b = k.zombie(0.5D, 4.5D);
    FakeLiving c = k.zombie(2.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, a, HIT, false);
    k.bench.kit.hit(k.bench.player, b, HIT, false);
    k.bench.kit.hit(k.bench.player, c, HIT, false);

    assertThat(snare.liveStakes(k.bench.player)).isEqualTo(2);
    assertThat(Roots.rooted(c)).isTrue();
    assertThat(snares()).isEqualTo(2);
  }

  @Test
  void theStakeCatchesOnlyAsManyCrossersAsTheLevelAllows() {
    learn(1, 3);
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, zombie, HIT, false);
    FakeLiving first = k.zombie(0.5D, 4.5D);
    scan();
    FakeLiving second = k.zombie(0.5D, 4.5D);
    scan();

    assertThat(snareRooted(first)).isTrue();
    assertThat(snareRooted(second)).isFalse();
  }

  @Test
  void immuneBossesAreIgnoredAndKeepTheSnare() {
    learn(3, 3);
    FakeLiving warden = FakeMob.at(k.bench.world, Id.minecraft("warden"), 0.5D, SignatureBench.Y, 4.5D);
    k.bench.kit.hit(k.bench.player, warden, HIT, false);

    assertThat(Roots.rooted(warden)).isFalse();
    assertThat(snares()).isEqualTo(3);
  }

  @Test
  void playersAreSlowedNeverRooted() {
    learn(2, 3);
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 4.5D);
    k.bench.kit.hit(k.bench.player, rival, HIT, false);

    assertThat(rival.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(rival.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(2);
    assertThat(Roots.rooted(rival)).isFalse();
  }

  @Test
  void aRootedTargetTakesAFullChargeFromAStandstill() {
    learn(1, 0);
    FakeLiving control = k.zombie(-1.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, control, HIT, false);
    k.bench.advance(20);
    double still = k.bench.kit.hit(k.bench.player, control, HIT, false).damage();
    k.bench.player.inventory().setItem(SNARE_SLOT, HunterSnares.buildSnareItem(3));
    FakeLiving zombie = k.zombie(1.5D, 4.5D);
    k.bench.kit.hit(k.bench.player, zombie, HIT, false);
    k.bench.advance(20);
    double charged = k.bench.kit.hit(k.bench.player, zombie, HIT, false).damage();

    assertThat(charged).isGreaterThan(still);
  }

  @Test
  void whereBuildingIsRefusedTheRootLandsButNoStakeStays() {
    learn(1, 3);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      FakeLiving zombie = k.zombie(0.5D, 4.5D);
      k.bench.kit.hit(k.bench.player, zombie, HIT, false);

      assertThat(Roots.rooted(zombie)).isTrue();
      assertThat(snare.liveStakes(k.bench.player)).isZero();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  private void learn(int level, int snareItems) {
    snare = k.learn(AbilitySlot.THIRD, level, StakedSnare.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("hunter", StalkersTrail.class, 1);
    k.holdSpear();
    if (snareItems > 0) {
      k.bench.player.inventory().setItem(SNARE_SLOT, HunterSnares.buildSnareItem(snareItems));
    }
  }

  private void scan() {
    PairAbility.owned(StalkersTrail.ID, StalkersTrail.class).onTick();
    k.bench.advance(2);
  }

  private int snares() {
    return k.bench.player.inventory().item(SNARE_SLOT).amount();
  }

  private static boolean snareRooted(FakeLiving creature) {
    return creature.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(StalkersTrail.ID.toString(), "root")) != null;
  }

  /** Land where the player may not build. */
  private record Claim() implements Protector {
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
