package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Axes, second ability: Pillar Fell topples a cut natural rock column, mined into the pack. */
class PillarFellTest {
  private static final int Y = SignatureBench.Y;
  private static final int PX = 5;
  private static final int PZ = 5;
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id RAW_IRON = Id.minecraft("raw_iron");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.upgrade("axes", Timberfall.class, 1);
    bench.world.drops(Id.minecraft("stone"), List.of(new FakeItem(COBBLESTONE, 1)));
    bench.world.drops(Id.minecraft("iron_ore"), List.of(new FakeItem(RAW_IRON, 1)));
    for (int x = 0; x <= 14; x++) {
      for (int z = 0; z <= 14; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.SECOND, level);
  }

  /** A one block wide pillar of {@code height} blocks from the floor at x, z. */
  private BlockRef pillar(int x, int z, int height) {
    for (int y = Y; y < Y + height; y++) {
      bench.world.set(x, y, z, "stone");
    }
    return bench.world.blockAt(x, Y, z);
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

  private void cut(BlockRef foot) {
    PickaxeKit.mine(bench, foot);
    bench.advance(12);
  }

  private FakeLiving zombieAt(double x, double z) {
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  @Test
  void cuttingTheFootFellsTheWholeColumnIntoThePack() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);

    cut(foot);

    for (int y = Y; y < Y + 6; y++) {
      assertThat(bench.world.blockAt(PX, y, PZ).isAir()).as("y %d", y).isTrue();
    }
    assertThat(carried(COBBLESTONE)).isEqualTo(5);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aColumnJoinedToTheCeilingShearsAtTheJoint() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);
    for (int x = 2; x <= 8; x++) {
      for (int z = 2; z <= 8; z++) {
        bench.world.set(x, Y + 6, z, "stone");
      }
    }

    cut(foot);

    assertThat(bench.world.blockAt(PX, Y + 5, PZ).isAir()).isTrue();
    assertThat(bench.world.blockAt(PX, Y + 6, PZ).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.world.blockAt(4, Y + 6, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void feltedBlocksDropThroughTheToolIntoThePackAtOneDurabilityEach() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);
    bench.world.set(PX, Y + 3, PZ, "iron_ore");

    cut(foot);

    assertThat(carried(RAW_IRON)).isEqualTo(1);
    assertThat(pickaxe.damage()).isEqualTo(5);
  }

  @Test
  void aColumnWithAPlacedBlockOnlyLosesItsBase() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
          .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> ((BlockRef) call.getArgument(0)).y() == Y + 3);
      cut(foot);
    }

    assertThat(bench.world.blockAt(PX, Y + 1, PZ).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(carried(COBBLESTONE)).isZero();
  }

  @Test
  void aColumnHoldingAContainerStaysUp() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);
    bench.world.set(PX, Y + 3, PZ, "chest");

    cut(foot);

    assertThat(bench.world.blockAt(PX, Y + 1, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aPillarWiderThanThreeByThreeIsRefused() {
    learn(1);
    for (int x = PX; x < PX + 4; x++) {
      for (int z = PZ; z < PZ + 4; z++) {
        for (int y = Y; y < Y + 6; y++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }

    cut(bench.world.blockAt(PX, Y, PZ));

    assertThat(bench.world.blockAt(PX, Y + 2, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aTallerColumnIsTrimmedToTheLevelCap() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 20);

    cut(foot);

    assertThat(bench.world.blockAt(PX, Y + 15, PZ).isAir()).isTrue();
    assertThat(bench.world.blockAt(PX, Y + 16, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aShortStumpDoesNotFall() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 3);

    cut(foot);

    assertThat(bench.world.blockAt(PX, Y + 1, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aMobInTheStripTakesOnePerBlockAndSunderFromLevelTwo() {
    learn(2);
    bench.upgrade("axes", SunderingCleave.class, 1);
    BlockRef foot = pillar(PX, PZ, 6);
    FakeLiving inStrip = zombieAt(PX + 0.5D + 2.1D, PZ + 0.5D + 2.1D);
    FakeLiving beside = zombieAt(PX + 0.5D + 4D, PZ + 0.5D - 4D);

    cut(foot);

    assertThat(inStrip.damageTaken()).isCloseTo(6D, within(1.0E-6D));
    assertThat(AxesKit.sunderStacks(bench.player, inStrip)).isEqualTo(1);
    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void levelOneCrushesWithoutSunder() {
    learn(1);
    bench.upgrade("axes", SunderingCleave.class, 1);
    BlockRef foot = pillar(PX, PZ, 6);
    FakeLiving inStrip = zombieAt(PX + 0.5D + 2.1D, PZ + 0.5D + 2.1D);

    cut(foot);

    assertThat(inStrip.damageTaken()).isGreaterThan(0D);
    assertThat(AxesKit.sunderStacks(bench.player, inStrip)).isZero();
  }

  @Test
  void theDamageCapScalesWithTheLevel() {
    PillarFell fell = bench.handler("pickaxe", "axes", AbilitySlot.SECOND, PillarFell.class);
    assertThat(PillarFell.byLevel(fell.getConfig().damageCapByLevel, 1)).isEqualTo(8D);
    assertThat(PillarFell.byLevel(fell.getConfig().damageCapByLevel, 3)).isEqualTo(16D);
    learn(3);
    BlockRef foot = pillar(PX, PZ, 20);
    FakeLiving inStrip = zombieAt(PX + 0.5D + 6D, PZ + 0.5D + 6D);

    cut(foot);

    assertThat(inStrip.damageTaken()).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void aPlayerInTheStripTakesHalfAndNoSunderWherePvpIsAllowed() {
    learn(2);
    bench.upgrade("axes", SunderingCleave.class, 1);
    BlockRef foot = pillar(PX, PZ, 6);
    FakePlayer other = bench.platform.player("Bystander", PX + 0.5D + 2.1D, Y, PZ + 0.5D + 2.1D);

    cut(foot);

    assertThat(other.damageTaken()).isCloseTo(3D, within(1.0E-6D));
    assertThat(AxesKit.sunderStacks(bench.player, other)).isZero();
  }

  @Test
  void aPlayerInTheStripIsLeftAloneWherePvpIsRefused() {
    learn(2);
    BlockRef foot = pillar(PX, PZ, 6);
    FakePlayer other = bench.platform.player("Bystander", PX + 0.5D + 2.1D, Y, PZ + 0.5D + 2.1D);
    Protector noPvp = new Deny(ProtectionCheck.PVP, 0D);
    AdaptApi.protection().register(noPvp);
    try {
      cut(foot);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(other.damageTaken()).isZero();
  }

  @Test
  void aLandingStripInAClaimKeepsTheColumnStanding() {
    learn(1);
    BlockRef foot = pillar(PX, PZ, 6);
    Protector claim = new Deny(ProtectionCheck.BLOCK_BREAK, 8D);
    AdaptApi.protection().register(claim);
    try {
      cut(foot);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(PX, Y + 2, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void theCooldownScalesWithTheLevelAndBlocksASecondCut() {
    PillarFell fell = bench.handler("pickaxe", "axes", AbilitySlot.SECOND, PillarFell.class);
    assertThat(fell.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(fell.cooldownMillis(3)).isEqualTo(4_000L);
    learn(1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_PILLAR_FELL);
    cut(pillar(PX, PZ, 6));
    BlockRef second = pillar(PX + 4, PZ, 6);

    cut(second);

    assertThat(cues).hasSize(1);
    assertThat(bench.world.blockAt(PX + 4, Y + 2, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void withoutTimberfallNothingFalls() {
    learn(1);
    bench.upgrade("axes", Timberfall.class, 0);
    BlockRef foot = pillar(PX, PZ, 6);

    cut(foot);

    assertThat(bench.world.blockAt(PX, Y + 2, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void cuttingAMiddleBlockDoesNotTopple() {
    learn(1);
    pillar(PX, PZ, 8);
    cut(bench.world.blockAt(PX, Y + 3, PZ));
    assertThat(bench.world.blockAt(PX, Y + 5, PZ).type()).isEqualTo(Id.minecraft("stone"));
  }

  /** Refuses one kind of check at or beyond {@code fromX} (everywhere when 0). */
  private record Deny(ProtectionCheck refused, double fromX) implements Protector {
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
      return check != refused || (location != null && location.x() < fromX);
    }
  }
}
