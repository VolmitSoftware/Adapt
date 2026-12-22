package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Kinetics leading Architect, third ability: Palisade raises a wall of carried blocks when a spear brace is held. */
class PalisadeTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "architect", SkillArchitect.class);
    for (int x = -6; x <= 6; x++) {
      for (int z = -4; z <= 8; z++) {
        k.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
    k.holdSpear();
    k.bench.player.setOnGround(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void holdingTheBraceRaisesAWallTwoBlocksAhead() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);

    hold(11);

    assertThat(wall()).isEqualTo(6);
    assertThat(stone(0, Y, 2)).isTrue();
    assertThat(stone(-1, Y + 1, 2)).isTrue();
    assertThat(stone(2, Y, 2)).isFalse();
    assertThat(carried()).isEqualTo(58);
  }

  @Test
  void letGoBeforeHalfASecondRaisesNothing() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    k.brace();

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(5);
    k.bench.player.setSneaking(false);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    k.bench.advance(10);

    assertThat(wall()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aHigherLevelRaisesAWiderTallerWallThatRisesFromTheMiddleOut() {
    k.learn(AbilitySlot.THIRD, 3, Palisade.class);
    carry(64);

    hold(10);
    int first = wall();
    k.bench.advance(5);

    assertThat(first).isLessThan(15);
    assertThat(wall()).isEqualTo(15);
    assertThat(stone(2, Y + 2, 2)).isTrue();
    assertThat(carried()).isEqualTo(49);
  }

  @Test
  void theWallStandsForItsTimeAndEveryBlockComesBack() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    hold(11);

    k.bench.advance(100);
    assertThat(wall()).isEqualTo(6);
    k.bench.advance(30);

    assertThat(wall()).isZero();
    assertThat(k.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void aCellThatIsNotAirIsNeverReplaced() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    k.bench.world.set(1, Y, 2, "short_grass");

    hold(11);

    assertThat(k.bench.world.blockAt(1, Y, 2).type()).isEqualTo(Id.minecraft("short_grass"));
    assertThat(wall()).isEqualTo(4);
  }

  @Test
  void aBlockAnotherPlayerBreaksDropsNothingAndOnlySurvivorsReturn() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    hold(11);

    k.bench.breakBlock(k.bench.world.blockAt(0, Y, 2));
    k.bench.world.set(0, Y, 2, "air");
    k.bench.advance(130);

    assertThat(k.bench.count(STONE)).isEqualTo(63);
    assertThat(wall()).isZero();
  }

  @Test
  void theCooldownKeepsASecondWallFromRising() {
    Palisade palisade = k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    hold(11);
    k.bench.advance(130);

    assertThat(k.bench.ready(palisade)).isFalse();
    hold(11);

    assertThat(wall()).isZero();
  }

  @Test
  void aSpearHitFromBehindTheWallPinsOneTierHarderOnACreatureBeyondIt() {
    Palisade palisade = k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    hold(11);
    FakeLiving beyond = k.zombie(0.5D, 4.5D);
    FakeLiving behind = k.zombie(0.5D, -2.5D);
    FakePlayer other = k.bench.platform.player("Other", 0.5D, Y, 4.5D);

    assertThat(palisade.tierBonus(k.bench.player, beyond)).isEqualTo(1);
    assertThat(palisade.tierBonus(k.bench.player, behind)).isZero();
    assertThat(palisade.tierBonus(k.bench.player, other)).isZero();
  }

  @Test
  void theOwnerReachesFartherWhileTheWallStands() {
    k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    assumeTrue(k.bench.player.hasAttribute(Attributes.ENTITY_INTERACTION_RANGE));
    double before = k.bench.player.attributeValue(Attributes.ENTITY_INTERACTION_RANGE);

    hold(11);

    assertThat(k.bench.player.attributeValue(Attributes.ENTITY_INTERACTION_RANGE)).isGreaterThan(before);
  }

  @Test
  void aClaimRefusesTheWallAndStartsNoCooldown() {
    Palisade palisade = k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    Protector claim = new NoBuilding();
    AdaptApi.protection().register(claim);
    try {
      hold(11);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(wall()).isZero();
    assertThat(carried()).isEqualTo(64);
    assertThat(k.bench.ready(palisade)).isTrue();
  }

  @Test
  void solidGroundAheadRefusesTheWall() {
    Palisade palisade = k.learn(AbilitySlot.THIRD, 1, Palisade.class);
    carry(64);
    k.bench.world.set(0, Y, 2, "stone");

    hold(11);

    assertThat(wall()).isEqualTo(1);
    assertThat(k.bench.ready(palisade)).isTrue();
  }

  @Test
  void noBlocksOrNoSpearBuildsNothing() {
    Palisade palisade = k.learn(AbilitySlot.THIRD, 1, Palisade.class);

    hold(11);
    assertThat(wall()).isZero();
    assertThat(k.bench.ready(palisade)).isTrue();

    carry(64);
    k.holdMace();
    hold(11);
    assertThat(wall()).isZero();
  }

  private void hold(int ticks) {
    k.brace();
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(ticks);
  }

  private void carry(int count) {
    k.bench.player.inventory().addItem(new FakeItem(STONE, count));
  }

  private int carried() {
    int total = 0;
    for (var stack : k.bench.player.inventory().contents()) {
      total += stack != null && !stack.isEmpty() && stack.type().equals(STONE) ? stack.amount() : 0;
    }
    return total;
  }

  private boolean stone(int x, int y, int z) {
    return k.bench.world.blockAt(x, y, z).type().equals(STONE);
  }

  /** Stone standing across the wall's rows, three blocks either side of the middle. */
  private int wall() {
    int count = 0;
    for (int x = -3; x <= 3; x++) {
      for (int y = Y; y <= Y + 3; y++) {
        count += stone(x, y, 2) ? 1 : 0;
      }
    }
    return count;
  }

  /** Refuses every block placement, as a claim the player does not own. */
  private static final class NoBuilding implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(art.arcane.adapt.platform.protection.ProtectionCheck check, PlayerRef player, Loc location,
                          EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
