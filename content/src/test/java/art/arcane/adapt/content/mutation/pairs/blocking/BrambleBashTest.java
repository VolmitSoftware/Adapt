package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerHarvestBlockEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Blocking leading Herbalism, second ability: Bramble Bash raises berry brambles around every landed bash. */
class BrambleBashTest {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
    for (int x = -8; x <= 8; x++) {
      for (int z = -6; z <= 10; z++) {
        shield.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashRaisesAThreeByThreePatchOfGrownBramblesAroundTheTarget() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(brambles()).isEqualTo(9);
    assertThat(bush(0, 2).state().age()).isEqualTo(3);
    assertThat(bush(-1, 1).type()).isEqualTo(BUSH);
    assertThat(bush(2, 2).type()).isNotEqualTo(BUSH);
  }

  @Test
  void theTopLevelRaisesAFiveByFivePatch() {
    shield.ability(AbilitySlot.SECOND, 3, BrambleBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(brambles()).isEqualTo(25);
  }

  @Test
  void thePatchIsRemovedAfterSixSecondsAtLevelOneAndTenAtLevelThree() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    shield.bash(shield.zombie(0.5D, 2.5D), 4D);
    shield.bench.advance(100);
    assertThat(brambles()).isEqualTo(9);
    shield.bench.advance(25);
    assertThat(brambles()).isZero();
  }

  @Test
  void thePatchLastsLongerAtTheTopLevel() {
    shield.ability(AbilitySlot.SECOND, 3, BrambleBash.class);
    shield.bash(shield.zombie(0.5D, 2.5D), 4D);
    shield.bench.advance(170);
    assertThat(brambles()).isEqualTo(25);
    shield.bench.advance(40);
    assertThat(brambles()).isZero();
  }

  @Test
  void theBerriesCannotBePickedOrUsed() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    shield.bash(shield.zombie(0.5D, 2.5D), 4D);
    shield.bench.advance(2);

    PlayerHarvestBlockEvent pick = new PlayerHarvestBlockEvent(shield.bench.player, bush(0, 2),
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND, List.of());
    shield.bench.adapt.post(pick);

    assertThat(pick.isCancelled()).isTrue();
  }

  @Test
  void aCreatureInTheBramblesIsSlowedAndCutOnlyWhileItMoves() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bash(target, 4D);
    shield.bench.advance(2);
    double before = target.damageTaken();

    EntityInsideBlockEvent first = inside(target, 0, 2);
    shield.bench.advance(10);
    EntityInsideBlockEvent still = inside(target, 0, 2);
    shield.bench.advance(10);
    target.moveTo(new Loc(shield.bench.world, 1.5D, Y, 2.5D));
    inside(target, 1, 2);

    assertThat(first.isCancelled()).isTrue();
    assertThat(still.isCancelled()).isTrue();
    assertThat(target.hasEffect(SLOWNESS)).isTrue();
    assertThat(target.damageTaken() - before).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void aCutHurtsMoreAtTheTopLevelAndAPlayerTakesHalf() {
    shield.ability(AbilitySlot.SECOND, 3, BrambleBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    FakePlayer rival = shield.bench.platform.player("Rival", 1.5D, Y, 2.5D);
    shield.bash(target, 4D);
    shield.bench.advance(2);
    double before = target.damageTaken();

    inside(target, 0, 2);
    inside(rival, 1, 2);

    assertThat(target.damageTaken() - before).isCloseTo(2D, within(1.0E-6D));
    assertThat(rival.damageTaken()).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void theOwnerPassesThroughFreely() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    shield.bash(shield.zombie(0.5D, 2.5D), 4D);
    shield.bench.advance(2);
    PlayerRef owner = shield.bench.player;

    EntityInsideBlockEvent walk = inside(owner, 0, 2);
    shield.bench.advance(10);
    inside(owner, 0, 2);

    assertThat(walk.isCancelled()).isTrue();
    assertThat(shield.bench.player.damageTaken()).isZero();
    assertThat(shield.bench.player.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void farmlandAndCropsStayClear() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    shield.bench.world.set(0, Y - 1, 2, "farmland");
    shield.bench.world.set(1, Y, 3, "wheat");
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(bush(0, 2).type()).isNotEqualTo(BUSH);
    assertThat(bush(1, 3).type()).isNotEqualTo(BUSH);
    assertThat(brambles()).isEqualTo(7);
  }

  @Test
  void aNewPatchReplacesTheOldOne() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    FakeLiving first = shield.zombie(0.5D, 2.5D);
    shield.bash(first, 4D);
    shield.bench.advance(2);
    assertThat(bush(0, 2).type()).isEqualTo(BUSH);

    FakeLiving second = shield.zombie(-5.5D, 8.5D);
    BashLanded.post(shield.bench.player, second, BashLanded.Source.TEMPERED_AEGIS);
    shield.bench.advance(2);

    assertThat(bush(0, 2).type()).isNotEqualTo(BUSH);
    assertThat(bush(-6, 8).type()).isEqualTo(BUSH);
  }

  @Test
  void spotsThePlayerMayNotBuildOnGetNoBrambles() {
    shield.ability(AbilitySlot.SECOND, 1, BrambleBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    Protector claim = new NoBuilding();
    AdaptApi.protection().register(claim);
    try {
      shield.bash(target, 4D);
      shield.bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(brambles()).isZero();
  }

  private EntityInsideBlockEvent inside(EntityRef entity, int x, int z) {
    return shield.bench.adapt.post(new EntityInsideBlockEvent(entity, bush(x, z)));
  }

  private BlockRef bush(int x, int z) {
    return shield.bench.world.blockAt(x, Y, z);
  }

  private int brambles() {
    int count = 0;
    for (int x = -8; x <= 8; x++) {
      for (int z = -6; z <= 10; z++) {
        count += shield.bench.world.blockAt(x, Y, z).type().equals(BUSH) ? 1 : 0;
      }
    }
    return count;
  }

  /** Refuses every block placement. */
  private static final class NoBuilding implements Protector {
    @Override
    public String name() {
      return "nobuild";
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
