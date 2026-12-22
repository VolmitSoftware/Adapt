package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Kinetics leading Pickaxe, first ability: Drill Lance. */
class DrillLanceTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "pickaxe", SkillPickaxes.class);
    k.holdSpear();
    pickaxe = FakeItem.tool("iron_pickaxe", 250);
    k.bench.player.inventory().setItem(1, pickaxe);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void levelOneBoresASixBlockOneByTwoTunnelAndWearsThePickaxeByOnePerBlock() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();

    lunge();

    for (int z = 1; z <= 6; z++) {
      assertThat(k.bench.world.blockAt(0, Y, z).isAir()).as("z" + z).isTrue();
      assertThat(k.bench.world.blockAt(0, Y + 1, z).isAir()).as("z" + z).isTrue();
    }
    assertThat(k.bench.world.blockAt(0, Y, 7).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(1, Y, 1).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(0, Y + 2, 1).isAir()).isFalse();
    assertThat(k.bench.player.inventory().item(1).damage()).isEqualTo(12);
  }

  @Test
  void levelThreeBoresATwelveBlockTwoByTwoTunnel() {
    k.learn(AbilitySlot.FIRST, 3, DrillLance.class);
    mountain();

    lunge();

    for (int z = 1; z <= 12; z++) {
      for (int x = -1; x <= 0; x++) {
        for (int y = Y; y <= Y + 1; y++) {
          assertThat(k.bench.world.blockAt(x, y, z).isAir()).as(x + "," + y + "," + z).isTrue();
        }
      }
    }
    assertThat(k.bench.world.blockAt(0, Y, 13).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(1, Y, 1).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(-2, Y, 1).isAir()).isFalse();
  }

  @Test
  void aLungeWithoutAHotbarPickaxeBoresNothing() {
    k.learn(AbilitySlot.FIRST, 3, DrillLance.class);
    mountain();
    k.bench.player.inventory().setItem(1, FakeItem.empty());

    lunge();

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  @Test
  void obsidianStopsTheTunnelForAnIronPickaxe() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();
    k.bench.world.set(0, Y, 3, "obsidian");

    lunge();

    assertThat(k.bench.world.blockAt(0, Y, 2).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(0, Y + 1, 3).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(0, Y, 4).isAir()).isFalse();
  }

  @Test
  void aFluidBesideTheNextColumnStopsTheTunnelBeforeIt() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();
    k.bench.world.set(0, Y + 1, 4, "water");

    lunge();

    assertThat(k.bench.world.blockAt(0, Y, 2).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(0, Y, 3).isAir()).isFalse();
  }

  @Test
  void aChestStopsTheTunnel() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();
    k.bench.world.set(0, Y, 3, "chest");

    lunge();

    assertThat(k.bench.world.blockAt(0, Y, 3).isAir()).isFalse();
    assertThat(k.bench.world.blockAt(0, Y, 4).isAir()).isFalse();
  }

  @Test
  void placedStoneIsLeftStanding() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      lunge();
    }

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isFalse();
    assertThat(k.bench.player.inventory().item(1).damage()).isZero();
  }

  @Test
  void claimedRockIsRefused() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();
    Protector deny = new DenyBreaks();
    AdaptApi.protection().register(deny);
    try {
      lunge();
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isFalse();
    assertThat(k.bench.player.inventory().item(1).damage()).isZero();
  }

  @Test
  void aPickaxeTooWornToPayStopsTheBore() {
    k.learn(AbilitySlot.FIRST, 1, DrillLance.class);
    mountain();
    pickaxe.setDamage(249);

    lunge();

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  private void lunge() {
    k.lunge();
    k.bench.advance(12);
  }

  /** Solid stone ahead along +z, wide and tall enough for the biggest tunnel. */
  private void mountain() {
    for (int z = 1; z <= 16; z++) {
      for (int x = -3; x <= 3; x++) {
        for (int y = Y - 1; y <= Y + 4; y++) {
          k.bench.world.set(x, y, z, "stone");
        }
      }
    }
  }

  private record DenyBreaks() implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
