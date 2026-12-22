package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Excavation, second ability: Turf Ram tunnels through soft ground behind the shield. */
class TurfRamTest {
  private static final int Y = SignatureBench.Y;
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private ShieldBench shield;
  private FakeItem spade;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
    for (int x = -8; x <= 8; x++) {
      for (int z = -4; z <= 16; z++) {
        shield.bench.world.set(x, Y - 1, z, "stone");
      }
    }
    shield.bench.world.drops(DIRT, List.of(new FakeItem(DIRT, 1)));
    spade = FakeItem.tool("iron_shovel", 250);
    shield.bench.player.inventory().setItem(2, spade);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void sneakingSwapFacingDirtDrivesATunnelDigsItIntoTheInventoryAndWearsTheShovel() {
    TurfRam ram = learn(1);
    bank(1, 8);

    PlayerSwapHandItemsEvent swap = swap(true);
    shield.bench.advance(24);

    assertThat(swap.isCancelled()).isTrue();
    for (int z = 1; z <= 4; z++) {
      assertThat(block(0, Y, z).isAir()).isTrue();
      assertThat(block(0, Y + 1, z).isAir()).isTrue();
    }
    assertThat(block(0, Y, 5).type()).isEqualTo(DIRT);
    assertThat(carried(DIRT)).isEqualTo(8);
    assertThat(shield.bench.player.inventory().item(2).damage()).isEqualTo(8);
    assertThat(shield.bench.ready(ram)).isFalse();
  }

  @Test
  void aLongerLevelDrivesFartherAndTheTopLevelDigsTwoWide() {
    learn(3);
    bank(0, 10);
    bank(1, 10);

    swap(true);
    shield.bench.advance(24);

    assertThat(block(0, Y, 8).isAir()).isTrue();
    assertThat(block(0, Y, 9).type()).isEqualTo(DIRT);
    assertThat(block(0, Y, 8).isAir() && (block(1, Y, 8).isAir() || block(-1, Y, 8).isAir())).isTrue();
  }

  @Test
  void aPlainSwapGivesGroundSwellAndLeavesTheGroundAlone() {
    TurfRam ram = learn(1);
    GroundSwell swell = swell();
    bank(1, 8);

    swap(false);
    shield.bench.advance(24);

    assertThat(block(0, Y, 1).type()).isEqualTo(DIRT);
    assertThat(shield.bench.ready(swell)).isFalse();
    assertThat(shield.bench.ready(ram)).isTrue();
  }

  @Test
  void aSneakingSwapKeepsGroundSwellOutWhenTurfRamTakesIt() {
    TurfRam ram = learn(1);
    GroundSwell swell = swell();
    bank(1, 8);

    swap(true);
    shield.bench.advance(24);

    assertThat(shield.bench.ready(ram)).isFalse();
    assertThat(shield.bench.ready(swell)).isTrue();
  }

  @Test
  void facingStoneDoesNothingAndStartsNoCooldown() {
    TurfRam ram = learn(1);
    bank(1, 8, "stone");

    PlayerSwapHandItemsEvent swap = swap(true);
    shield.bench.advance(24);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(block(0, Y, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(shield.bench.ready(ram)).isTrue();
  }

  @Test
  void withoutAShovelOnTheHotbarNothingHappens() {
    TurfRam ram = learn(1);
    bank(1, 8);
    shield.bench.player.inventory().setItem(2, FakeItem.empty());

    PlayerSwapHandItemsEvent swap = swap(true);
    shield.bench.advance(24);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(block(0, Y, 1).type()).isEqualTo(DIRT);
    assertThat(shield.bench.ready(ram)).isTrue();
  }

  @Test
  void fallingBlocksAboveTheNextColumnStopTheDriveBeforeIt() {
    learn(1);
    bank(1, 8);
    shield.bench.world.set(0, Y + 2, 3, "gravel");

    swap(true);
    shield.bench.advance(24);

    assertThat(block(0, Y, 2).isAir()).isTrue();
    assertThat(block(0, Y, 3).type()).isEqualTo(DIRT);
    assertThat(block(0, Y + 2, 3).type()).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void aBlockTheOwnerMayNotBreakStopsTheLineAtIt() {
    learn(1);
    bank(1, 8);
    Protector claim = new Claim(3D);
    AdaptApi.protection().register(claim);
    try {
      swap(true);
      shield.bench.advance(24);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(block(0, Y, 2).isAir()).isTrue();
    assertThat(block(0, Y, 3).type()).isEqualTo(DIRT);
  }

  @Test
  void anOpenGapWiderThanTwoBlocksEndsTheDrive() {
    learn(3);
    bank(1, 2);
    bank(6, 9);

    swap(true);
    shield.bench.advance(24);

    assertThat(block(0, Y, 1).isAir()).isTrue();
    assertThat(block(0, Y, 6).type()).isEqualTo(DIRT);
  }

  @Test
  void aGapOfTwoBlocksIsCrossed() {
    learn(3);
    bank(1, 2);
    bank(5, 8);

    swap(true);
    shield.bench.advance(24);

    assertThat(block(0, Y, 5).isAir()).isTrue();
    assertThat(block(0, Y, 8).isAir()).isTrue();
  }

  @Test
  void aCreatureAtTheExitIsHurtKnockedAsideAndSlowed() {
    learn(1);
    bank(1, 8);
    FakeLiving zombie = shield.zombie(0.5D, 5.2D);

    swap(true);
    shield.bench.advance(24);

    assertThat(20D - zombie.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(Math.abs(zombie.velocity().x())).isGreaterThan(0.2D);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aPlayerInTheLineIsPushedButNotSlowed() {
    learn(1);
    bank(1, 8);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 5.2D);

    swap(true);
    shield.bench.advance(24);

    assertThat(rival.health()).isLessThan(rival.maxHealth());
    assertThat(Math.abs(rival.velocity().x())).isGreaterThan(0.2D);
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aSecondPressDuringTheCooldownDigsNothingMore() {
    learn(1);
    bank(1, 8);
    swap(true);
    shield.bench.advance(24);
    bank(6, 8);

    swap(true);
    shield.bench.advance(24);

    assertThat(block(0, Y, 6).type()).isEqualTo(DIRT);
  }

  private TurfRam learn(int level) {
    return shield.ability(AbilitySlot.SECOND, level, TurfRam.class);
  }

  private GroundSwell swell() {
    shield.bench.kit.learn("blocking", "excavation", AbilitySlot.FIRST, 1);
    return shield.bench.handler("blocking", "excavation", AbilitySlot.FIRST, GroundSwell.class);
  }

  private void bank(int from, int to) {
    bank(from, to, "dirt");
  }

  private void bank(int from, int to, String type) {
    for (int z = from; z <= to; z++) {
      for (int x = -2; x <= 2; x++) {
        shield.bench.world.set(x, Y, z, type);
        shield.bench.world.set(x, Y + 1, z, type);
      }
    }
  }

  private PlayerSwapHandItemsEvent swap(boolean sneak) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.bench.player.setSneaking(sneak);
    return shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), shield.bench.player.inventory().mainHand()));
  }

  private art.arcane.adapt.platform.world.BlockRef block(int x, int y, int z) {
    return shield.bench.world.blockAt(x, y, z);
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : shield.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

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
      return check != ProtectionCheck.BLOCK_BREAK || location == null || location.z() < edge;
    }
  }
}
