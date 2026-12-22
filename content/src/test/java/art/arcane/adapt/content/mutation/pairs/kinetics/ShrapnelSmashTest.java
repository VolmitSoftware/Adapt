package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Architect, first ability: Shrapnel Smash throws hotbar blocks at the crowd around a landed smash. */
class ShrapnelSmashTest {
  private static final int Y = SignatureBench.Y;
  private static final Id COBBLE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "architect", SkillArchitect.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aLandedSmashThrowsOneBlockAtEachOfThreeFoesAtLevelOne() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    List<FakeLiving> crowd = crowd(5);

    k.smash(crowd.get(0), 8F);

    assertThat(struck(crowd)).isEqualTo(3);
    assertThat(crowd.get(0).damageTaken()).isCloseTo(8D, within(1.0E-9D));
    assertThat(hotbarCount()).isEqualTo(2);
  }

  @Test
  void aHigherLevelHitsMoreFoesHarder() {
    k.learn(AbilitySlot.FIRST, 3, ShrapnelSmash.class);
    hotbar(1, 20);
    List<FakeLiving> crowd = crowd(10);

    k.smash(crowd.get(0), 8F);

    assertThat(struck(crowd)).isEqualTo(8);
    assertThat(crowd.get(0).damageTaken()).isCloseTo(10D, within(1.0E-9D));
    assertThat(hotbarCount()).isEqualTo(12);
  }

  @Test
  void theFallBonusStopsAtEightBlocks() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    FakeLiving foe = k.zombie(2.5D, 0.5D);

    k.smash(foe, 60F);

    assertThat(foe.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aShorterFallHitsLighter() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    FakeLiving foe = k.zombie(2.5D, 0.5D);

    k.smash(foe, 4F);

    assertThat(foe.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aPlayerTakesAtMostFourFromABlock() {
    k.learn(AbilitySlot.FIRST, 3, ShrapnelSmash.class);
    hotbar(1, 5);
    FakePlayer other = k.bench.platform.player("Other", 3.5D, Y, 0.5D);
    FakeLiving zombie = k.zombie(2.5D, 0.5D);

    k.smash(zombie, 8F);

    assertThat(other.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void blocksComeFromTheHotbarOnlyAndNeverFromTheOffHand() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    k.bench.player.inventory().setOffHand(new FakeItem(COBBLE, 8));
    k.bench.player.inventory().setItem(20, new FakeItem(COBBLE, 8));
    FakeLiving foe = k.zombie(2.5D, 0.5D);

    k.smash(foe, 8F);

    assertThat(foe.damageTaken()).isZero();
    assertThat(k.bench.player.inventory().offHand().amount()).isEqualTo(8);
  }

  @Test
  void aBlockOutsideTheListIsNotThrown() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    k.bench.player.inventory().setItem(1, new FakeItem(Id.minecraft("tnt"), 5));
    FakeLiving foe = k.zombie(2.5D, 0.5D);

    k.smash(foe, 8F);

    assertThat(foe.damageTaken()).isZero();
    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(5);
  }

  @Test
  void aSmashUnderTheVanillaFallThrowsNothing() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    FakeLiving foe = k.zombie(2.5D, 0.5D);

    k.smash(foe, 1F);

    assertThat(foe.damageTaken()).isZero();
    assertThat(hotbarCount()).isEqualTo(5);
  }

  @Test
  void aFoeOutsideEightBlocksIsLeftAlone() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    FakeLiving near = k.zombie(2.5D, 0.5D);
    FakeLiving far = k.zombie(12.5D, 0.5D);

    k.smash(near, 8F);

    assertThat(near.damageTaken()).isGreaterThan(0D);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aProtectedTargetIsNotHitAndKeepsItsBlock() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    FakeLiving foe = k.zombie(2.5D, 0.5D);
    Protector pve = new Denial();
    AdaptApi.protection().register(pve);
    try {
      k.smash(foe, 8F);
    } finally {
      AdaptApi.protection().unregister(pve);
    }

    assertThat(foe.damageTaken()).isZero();
    assertThat(hotbarCount()).isEqualTo(5);
  }

  @Test
  void theBlocksNeverPlaceAnythingInTheWorld() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    hotbar(1, 5);
    List<FakeLiving> crowd = crowd(3);

    k.smash(crowd.get(0), 8F);
    k.bench.advance(40);

    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        for (int y = Y - 1; y <= Y + 3; y++) {
          assertThat(k.bench.world.blockAt(x, y, z).type()).isNotEqualTo(COBBLE);
        }
      }
    }
  }

  @Test
  void fewerBlocksThanFoesThrowsOnlyWhatIsHeld() {
    k.learn(AbilitySlot.FIRST, 3, ShrapnelSmash.class);
    hotbar(1, 2);
    List<FakeLiving> crowd = crowd(5);

    k.smash(crowd.get(0), 8F);

    assertThat(struck(crowd)).isEqualTo(2);
    assertThat(hotbarCount()).isZero();
  }

  private void hotbar(int slot, int count) {
    k.bench.player.inventory().setItem(slot, new FakeItem(COBBLE, count));
  }

  private int hotbarCount() {
    int total = 0;
    for (int slot = 0; slot < 9; slot++) {
      var stack = k.bench.player.inventory().item(slot);
      total += stack != null && !stack.isEmpty() && stack.type().equals(COBBLE) ? stack.amount() : 0;
    }
    return total;
  }

  private List<FakeLiving> crowd(int size) {
    List<FakeLiving> crowd = new ArrayList<>();
    for (int i = 0; i < size; i++) {
      crowd.add(k.zombie(2.5D + i * 0.5D, 0.5D));
    }
    return crowd;
  }

  private static int struck(List<FakeLiving> crowd) {
    int count = 0;
    for (FakeLiving foe : crowd) {
      count += foe.damageTaken() > 0D ? 1 : 0;
    }
    return count;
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
