package art.arcane.adapt.content.adaptation.excavation.upgraded;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Grading Stakes level natural ground with the hotbar shovel, fill only from the inventory and never dig placed blocks. */
class GradingStakesTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SAND = Id.minecraft("sand");
  private static final int GROUND = 60;
  private static final int RUN = 100;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private FakeItem shovel;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Dredger", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    shovel = FakeItem.tool("iron_shovel", 250);
    player.inventory().setItem(2, shovel);
    for (int x = 0; x <= 5; x++) {
      for (int z = 10; z <= 15; z++) {
        for (int y = GROUND - 6; y <= GROUND; y++) {
          world.set(x, y, z, "dirt");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aGradeWithNothingToFillOrCutSettlesAsDirtAndASlamLastsItsLength() {
    assertThat(GradingStakes.gradeBlock(java.util.Map.of(), java.util.List.of())).isEqualTo(Id.minecraft("dirt"));
    assertThat(Landshaper.slamTicks(6)).isEqualTo(14);
  }

  @Test
  void theStakesCutBumpsAndFillHolesWithTheDugSoilUsingTheHotbarShovel() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt").set(2, GROUND + 2, 12, "dirt");
    world.set(3, GROUND, 13, "air").set(3, GROUND - 1, 13, "air");
    holdStakes(landshaper);

    plant(0, 10);
    plant(5, 15);
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(2, GROUND + 1, 12).isAir()).isTrue();
    assertThat(world.blockAt(2, GROUND + 2, 12).isAir()).isTrue();
    assertThat(world.blockAt(3, GROUND, 13).type()).isEqualTo(DIRT);
    assertThat(world.blockAt(3, GROUND - 1, 13).type()).isEqualTo(DIRT);
    assertThat(world.items()).isEmpty();
    assertThat(count(DIRT)).isZero();
    assertThat(player.inventory().heldSlot()).isEqualTo(2);
    assertThat(shovel.damage()).isEqualTo(2 * landshaper.getConfig().durabilityCostPerBlock);
    assertThat(XpPaid.by(profile, landshaper)).isPositive();
  }

  @Test
  void theFirstStakeIsReadableAsTheCornerAndThePlannedArea() {
    Landshaper landshaper = mutateAndLearn(1);
    holdStakes(landshaper);
    assertThat(GradingStakes.corner(player.inventory().mainHand())).isNull();
    assertThat(GradingStakes.planned(player, player.inventory().mainHand())).isNull();

    plant(2, 12);

    BlockRef corner = GradingStakes.corner(player.inventory().mainHand());
    assertThat(corner).isNotNull();
    assertThat(List.of(corner.x(), corner.y(), corner.z())).containsExactly(2, GROUND, 12);
    GradingStakes.Grade planned = GradingStakes.planned(player, player.inventory().mainHand());
    int reach = landshaper.getGradeSide(1) - 1;
    assertThat(planned).isEqualTo(new GradingStakes.Grade(world, 2 - reach, 2 + reach, 12 - reach, 12 + reach, GROUND));
  }

  @Test
  void aGradeHookCanTakeOverTheGradeOrHearItFinish() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt");
    holdStakes(landshaper);
    List<GradingStakes.Grade> replaced = new ArrayList<>();
    art.arcane.adapt.api.input.Subscription takeOver = GradingStakes.onGrade("test-take-over", new GradingStakes.GradeHook() {
      @Override
      public boolean replace(PlayerRef p, GradingStakes.Grade g) {
        replaced.add(g);
        return true;
      }

      @Override
      public void after(PlayerRef p, GradingStakes.Grade g, List<BlockRef> cut, List<BlockRef> filled) {
      }
    });
    try {
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    } finally {
      takeOver.cancel();
    }
    assertThat(replaced).containsExactly(new GradingStakes.Grade(world, 0, 5, 10, 15, GROUND));
    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);

    List<BlockRef> cuts = new ArrayList<>();
    art.arcane.adapt.api.input.Subscription listen = GradingStakes.onGrade("test-after", new GradingStakes.GradeHook() {
      @Override
      public boolean replace(PlayerRef p, GradingStakes.Grade g) {
        return false;
      }

      @Override
      public void after(PlayerRef p, GradingStakes.Grade g, List<BlockRef> cut, List<BlockRef> filled) {
        cuts.addAll(cut);
      }
    });
    try {
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    } finally {
      listen.cancel();
    }
    assertThat(world.blockAt(2, GROUND + 1, 12).isAir()).isTrue();
    assertThat(cuts).hasSize(1);
  }

  @Test
  void aCutRuleBreaksRockTheGradeWouldStopAt() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "stone").set(2, GROUND + 2, 12, "dirt");
    holdStakes(landshaper);
    List<BlockRef> broken = new ArrayList<>();
    art.arcane.adapt.api.input.Subscription rule = GradingStakes.extendCut(new GradingStakes.CutRule() {
      @Override
      public boolean cuts(PlayerRef p, BlockRef cell) {
        return cell.type().equals(Id.minecraft("stone"));
      }

      @Override
      public int breakTicks(PlayerRef p, BlockRef cell) {
        return 2;
      }

      @Override
      public boolean breakCell(PlayerRef p, BlockRef cell) {
        broken.add(cell);
        world.set(cell.x(), cell.y(), cell.z(), "air");
        return true;
      }

      @Override
      public int sideBonus(PlayerRef p) {
        return 0;
      }

      @Override
      public ItemRef fill(PlayerRef p, Id material) {
        return null;
      }
    });
    try {
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    } finally {
      rule.cancel();
    }

    assertThat(broken).hasSize(1);
    assertThat(world.blockAt(2, GROUND + 1, 12).isAir()).isTrue();
    assertThat(world.blockAt(2, GROUND + 2, 12).isAir()).isTrue();
  }

  @Test
  void aUseRouteThatTakesTheClickStopsTheStakes() {
    Landshaper landshaper = mutateAndLearn(1);
    holdStakes(landshaper);
    List<BlockRef> firsts = new ArrayList<>();
    art.arcane.adapt.api.input.Subscription route = GradingStakes.useRoute("test-route",
        (PlayerRef p, art.arcane.adapt.api.mutation.ToolUse use, BlockRef first) -> {
          firsts.add(first);
          return true;
        });
    try {
      plant(2, 12);
    } finally {
      route.cancel();
    }
    assertThat(firsts).hasSize(1);
    assertThat(firsts.getFirst()).isNull();
    assertThat(GradingStakes.corner(player.inventory().mainHand())).isNull();
  }

  @Test
  void theStakesLoreSaysHowToLevelAndPullThem() {
    List<String> lines = new ArrayList<>();

    ((GradingStakes) upgrade().getTools().getFirst()).applyLore(new GradingStakes.Data(), lines);

    assertThat(String.join("\n", lines)).contains("Right-click two corners to level the ground between them",
        "Sneak-right-click to pull the stakes", "Needs a shovel in your hotbar and dirt, sand or gravel to fill");
  }

  @Test
  void theStakesAreInertWithoutTheMutation() {
    Landshaper landshaper = upgrade();
    profile.getData().getSkillLine("excavation").setAdaptation(landshaper, 3);
    world.set(2, GROUND + 1, 12, "dirt");
    holdStakes(landshaper);

    plant(0, 10);
    plant(5, 15);
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);
  }

  @Test
  void placedSoilIsNeverDugSoItCannotBeCycledForXp() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt");
    holdStakes(landshaper);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(argThat((BlockRef block) -> block.y() > GROUND)))
          .thenReturn(true);
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    }

    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);
    assertThat(XpPaid.by(profile, landshaper)).isZero();
  }

  @Test
  void aKeptBlockStopsItsColumnSoNothingIsLeftFloating() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt").set(2, GROUND + 2, 12, "dirt");
    world.set(4, GROUND + 1, 14, "dirt").set(4, GROUND + 2, 14, "grass_block").set(4, GROUND + 3, 14, "oak_log");
    holdStakes(landshaper);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(argThat((BlockRef block) -> block.x() == 2 && block.y() == GROUND + 2)))
          .thenReturn(true);
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    }

    assertThat(world.blockAt(2, GROUND + 2, 12).type()).isEqualTo(DIRT);
    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);
    assertThat(world.blockAt(4, GROUND + 2, 14).type()).isEqualTo(Id.minecraft("grass_block"));
    assertThat(world.blockAt(4, GROUND + 1, 14).type()).isEqualTo(DIRT);
  }

  @Test
  void holesAreFilledOnlyFromTheInventoryAndStopWhenItRunsOut() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(3, GROUND, 13, "air").set(3, GROUND - 1, 13, "air").set(4, GROUND, 14, "air");
    player.inventory().setItem(20, new FakeItem(SAND, 2));
    holdStakes(landshaper);

    plant(0, 10);
    plant(5, 15);
    platform.scheduler().advance(RUN);

    assertThat(count(SAND)).isZero();
    assertThat(world.blockAt(3, GROUND - 1, 13).type()).isEqualTo(SAND);
    int filled = 0;
    for (BlockRef cell : List.of(world.blockAt(3, GROUND, 13), world.blockAt(4, GROUND, 14))) {
      if (!cell.isAir()) {
        filled++;
      }
    }
    assertThat(filled).isEqualTo(1);
  }

  @Test
  void holesPastTheInventoryAreFilledFromAddedSoilSources() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(3, GROUND, 13, "air").set(3, GROUND - 1, 13, "air").set(4, GROUND, 14, "air");
    player.inventory().setItem(20, new FakeItem(SAND, 2));
    holdStakes(landshaper);
    int[] stored = {1};
    art.arcane.adapt.api.input.Subscription source = ExcavationFuel.addSource(new ExcavationFuel.SoilSource() {
      @Override
      public int available(PlayerRef p) {
        return stored[0];
      }

      @Override
      public int take(PlayerRef p, int amount) {
        int taken = Math.min(amount, stored[0]);
        stored[0] -= taken;
        return taken;
      }
    });
    try {
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    } finally {
      source.cancel();
    }

    assertThat(stored[0]).isZero();
    assertThat(world.blockAt(3, GROUND, 13).isAir()).isFalse();
    assertThat(world.blockAt(3, GROUND - 1, 13).isAir()).isFalse();
    assertThat(world.blockAt(4, GROUND, 14).isAir()).isFalse();
  }

  @Test
  void aCutRuleFillIsTakenBeforeTheInventory() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(4, GROUND, 14, "air");
    player.inventory().setItem(20, new FakeItem(SAND, 1));
    holdStakes(landshaper);
    List<Id> asked = new ArrayList<>();
    art.arcane.adapt.api.input.Subscription rule = GradingStakes.extendCut(new GradingStakes.CutRule() {
      @Override
      public boolean cuts(PlayerRef p, BlockRef cell) {
        return false;
      }

      @Override
      public int breakTicks(PlayerRef p, BlockRef cell) {
        return 1;
      }

      @Override
      public boolean breakCell(PlayerRef p, BlockRef cell) {
        return false;
      }

      @Override
      public int sideBonus(PlayerRef p) {
        return 0;
      }

      @Override
      public ItemRef fill(PlayerRef p, Id material) {
        asked.add(material);
        return new FakeItem(material, 1);
      }
    });
    try {
      plant(0, 10);
      plant(5, 15);
      platform.scheduler().advance(RUN);
    } finally {
      rule.cancel();
    }

    assertThat(asked).containsExactly(SAND);
    assertThat(world.blockAt(4, GROUND, 14).type()).isEqualTo(SAND);
    assertThat(count(SAND)).isEqualTo(1);
  }

  @Test
  void aHoleDeeperThanTheReachIsLeftAlone() {
    Landshaper landshaper = mutateAndLearn(1);
    for (int y = GROUND - 4; y <= GROUND; y++) {
      world.set(3, y, 13, "air");
    }
    player.inventory().setItem(20, new FakeItem(DIRT, 10));
    holdStakes(landshaper);

    plant(0, 10);
    plant(5, 15);
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(3, GROUND, 13).isAir()).isTrue();
    assertThat(count(DIRT)).isEqualTo(10);
  }

  @Test
  void usesInTheTicksAfterTheFirstStakeStartNoGrade() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(0, GROUND + 1, 10, "dirt");
    holdStakes(landshaper);

    use(world.blockAt(0, GROUND, 10));
    for (int tick = 1; tick <= 4; tick++) {
      platform.scheduler().advance(1);
      use(world.blockAt(0, GROUND, 10));
    }
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(0, GROUND + 1, 10).type()).isEqualTo(DIRT);
  }

  @Test
  void aHeldFirstStakeNeverGradesAndAFreshSecondStakeDoes() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(0, GROUND + 1, 10, "dirt");
    holdStakes(landshaper);
    use(world.blockAt(0, GROUND, 10));
    for (int tick = 4; tick <= 40; tick += 4) {
      platform.scheduler().advance(4);
      use(world.blockAt(0, GROUND, 10));
    }
    platform.scheduler().advance(RUN);
    assertThat(world.blockAt(0, GROUND + 1, 10).type()).isEqualTo(DIRT);

    use(world.blockAt(5, GROUND, 15));
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(0, GROUND + 1, 10).isAir()).isTrue();
  }

  @Test
  void aRealPlayerSetsTheSecondStakeThreeTicksAfterTheFirstAndItsEchoPlantsNoNewStake() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt");
    holdStakes(landshaper);

    rewritingClick(world.blockAt(0, GROUND, 10));
    platform.scheduler().advance(3);
    rewritingClick(world.blockAt(5, GROUND, 15));
    GradingStakes stakes = (GradingStakes) landshaper.getTools().getFirst();
    assertThat(stakes.read(player.inventory().mainHand()).orElseThrow().world).isNull();
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(2, GROUND + 1, 12).isAir()).isTrue();
  }

  @Test
  void stakesTooFarApartLevelNothing() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt").set(12, GROUND, 10, "dirt");
    holdStakes(landshaper);

    plant(0, 10);
    plant(12, 10);
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);
    assertThat(player.actionBars()).isNotEmpty();
  }

  @Test
  void pullingTheStakesBeforeTheRunLevelsNothing() {
    Landshaper landshaper = mutateAndLearn(1);
    world.set(2, GROUND + 1, 12, "dirt");
    holdStakes(landshaper);

    plant(0, 10);
    plant(5, 15);
    player.setSneaking(true);
    use(null);
    player.setSneaking(false);
    platform.scheduler().advance(RUN);

    assertThat(world.blockAt(2, GROUND + 1, 12).type()).isEqualTo(DIRT);
    assertThat(shovel.damage()).isZero();
  }

  @Test
  void stakesArePlantedWhereThePlayerMayBuild() {
    Landshaper landshaper = mutateAndLearn(1);
    holdStakes(landshaper);
    List<BlockRef> planted = recordStakes();
    try {
      plant(0, 10);
      plant(5, 15);
    } finally {
      AdaptPorts.uninstall(DeclaredContent.class);
    }

    assertThat(planted).hasSize(2);
  }

  @Test
  void noStakeIsPlantedWhereThePlayerMayNotBuild() {
    Landshaper landshaper = mutateAndLearn(1);
    holdStakes(landshaper);
    List<BlockRef> planted = recordStakes();
    Protector noBuilding = new NoBuilding();
    AdaptApi.protection().register(noBuilding);
    try {
      plant(0, 10);
      plant(5, 15);
    } finally {
      AdaptApi.protection().unregister(noBuilding);
      AdaptPorts.uninstall(DeclaredContent.class);
    }

    assertThat(planted).isEmpty();
  }

  private List<BlockRef> recordStakes() {
    List<BlockRef> planted = new ArrayList<>();
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public <D> boolean placeBlock(CustomBlock.Definition<D> definition, BlockRef block, int lifetimeTicks) {
        planted.add(block);
        return true;
      }
    });
    return planted;
  }

  /** Land where the player may neither break nor place blocks. */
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
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_BREAK && check != ProtectionCheck.BLOCK_PLACE;
    }
  }

  /** A stake, then a pause long enough that the next use is a click of its own. */
  private void plant(int x, int z) {
    use(world.blockAt(x, GROUND, z));
    platform.scheduler().advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
  }

  private void use(BlockRef block) {
    ItemRef hand = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, block == null ? InteractAction.RIGHT_CLICK_AIR
        : InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, hand, block, BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  /** A stake that rewrites the held stakes: Paper follows it with a second click on the block, its use denied. */
  private void rewritingClick(BlockRef block) {
    use(block);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void holdStakes(Landshaper landshaper) {
    player.inventory().setItem(0, ((GradingStakes) landshaper.getTools().getFirst()).create(new GradingStakes.Data()));
    player.inventory().setHeldSlot(0);
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }

  private Landshaper mutateAndLearn(int level) {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("excavation", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("excavation"), registry.getSkill("stealth"),
        "Dredger")).isEqualTo(SkillMutations.Result.MUTATED);
    Landshaper landshaper = upgrade();
    profile.getData().getSkillLine("excavation").setAdaptation(landshaper, level);
    return landshaper;
  }

  private Landshaper upgrade() {
    return SkillHost.of(registry.getSkill("excavation")).getUpgrades().stream().filter(Landshaper.class::isInstance)
        .map(Landshaper.class::cast).findFirst().orElseThrow();
  }
}
