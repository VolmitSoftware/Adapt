package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Agility leading Pickaxe, first ability: Bore Dash bores a tunnel along a pickaxe air dash. */
class BoreDashTest {
  private static final int Y = SignatureBench.Y;
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
    pickaxe = FakeItem.tool("iron_pickaxe", 250);
    bench.player.holding(pickaxe);
    bench.world.drops(Id.minecraft("stone"), List.of(new FakeItem(COBBLESTONE, 1)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void levelOneBoresAOneByTwoTunnelFourBlocksLong() {
    learn(1);
    mountain(1);

    dash();

    for (int z = 1; z <= 4; z++) {
      assertThat(bench.world.blockAt(0, Y, z).isAir()).isTrue();
      assertThat(bench.world.blockAt(0, Y + 1, z).isAir()).isTrue();
    }
    assertThat(bench.world.blockAt(0, Y, 5).isAir()).isFalse();
    assertThat(bench.world.blockAt(1, Y, 1).isAir()).isFalse();
    assertThat(bench.world.blockAt(0, Y + 2, 1).isAir()).isFalse();
  }

  @Test
  void levelThreeBoresAThreeByThreeTunnelEightBlocksLong() {
    learn(3);
    mountain(1);

    dash();

    for (int z = 1; z <= 8; z++) {
      for (int x = -1; x <= 1; x++) {
        for (int y = Y; y <= Y + 2; y++) {
          assertThat(bench.world.blockAt(x, y, z).isAir()).as(x + "," + y + "," + z).isTrue();
        }
      }
    }
    assertThat(bench.world.blockAt(0, Y, 9).isAir()).isFalse();
    assertThat(bench.world.blockAt(2, Y, 1).isAir()).isFalse();
  }

  @Test
  void aSecondDashInTheSameAirtimeBoresNothing() {
    learn(1);
    mountain(1);
    dash();
    mountain(1);

    AgilityParents.leftClickAir(bench);
    bench.advance(6);

    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  @Test
  void aDashWithoutAPickaxeBoresNothing() {
    learn(3);
    mountain(1);
    bench.player.holding(FakeItem.empty());

    dash();

    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  @Test
  void boredBlocksPayNoPickaxeXp() {
    learn(1);
    mountain(1);
    double before = bench.profile.getData().getSkillLine("pickaxe").getXp();

    dash();

    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isTrue();
    assertThat(bench.profile.getData().getSkillLine("pickaxe").getXp()).isEqualTo(before);
  }

  @Test
  void dropsGoToTheInventory() {
    learn(1);
    mountain(1);

    dash();

    assertThat(carried(COBBLESTONE)).isEqualTo(8);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void whatDoesNotFitDropsAtTheTunnelEnd() {
    learn(1);
    mountain(1);
    for (int stack = 0; stack < 45; stack++) {
      bench.player.inventory().addItem(new FakeItem(Id.minecraft("dirt"), 64));
    }

    dash();

    assertThat(bench.world.items()).isNotEmpty();
    assertThat(bench.world.items().stream().allMatch((FakeItemEntity item) -> item.location().z() >= 3.5D)).isTrue();
  }

  @Test
  void eachBoredBlockWearsThePickaxeByOne() {
    learn(1);
    mountain(1);

    dash();

    assertThat(pickaxe.damage()).isEqualTo(8);
  }

  @Test
  void placedBlocksAreNotBored() {
    learn(3);
    mountain(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      dash();
    }

    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isFalse();
    assertThat(pickaxe.damage()).isZero();
  }

  @Test
  void claimedRockIsRefused() {
    learn(1);
    mountain(1);
    Protector deny = new DenyBreaks();
    AdaptApi.protection().register(deny);
    try {
      dash();
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isFalse();
    assertThat(pickaxe.damage()).isZero();
  }

  @Test
  void obsidianIsLeftStandingForAnIronPickaxe() {
    learn(1);
    mountain(1);
    bench.world.set(0, Y, 1, "obsidian");
    bench.world.set(0, Y + 1, 1, "obsidian");

    dash();
    assertThat(bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  private void dash() {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(8);
  }

  /** Solid stone from {@code from} blocks ahead along +z, wide and tall enough for the biggest tunnel. */
  private void mountain(int from) {
    for (int z = from; z <= 12; z++) {
      for (int x = -3; x <= 3; x++) {
        for (int y = Y - 1; y <= Y + 4; y++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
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
