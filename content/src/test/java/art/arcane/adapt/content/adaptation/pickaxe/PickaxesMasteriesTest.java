package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class PickaxesMasteriesTest {
  private static final Id LIGHT = Id.minecraft("light");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> pickaxes;
  private final Lights lights = new Lights();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).viewers(lights.host()).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    pickaxes = registry.getSkill("pickaxe");
    PlayerSkillLine line = profile.getData().getSkillLine("pickaxe");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), pickaxes)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void pickaxesDeclaresThreeMasteriesOverTwelveAdaptationsAndACapstone() {
    assertThat(pickaxes.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Veinbreaker.ID, Borer.ID, OreReader.ID);
    assertThat(pickaxes.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(pickaxes, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> pickaxes.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(pickaxes.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(12);
    assertThat(Masteries.perk(pickaxes, Masteries.group(pickaxes, Veinbreaker.ID))).contains("1-block");
    assertThat(Masteries.perk(pickaxes, Masteries.group(pickaxes, Borer.ID))).contains("5 seconds");
    assertThat(Masteries.perk(pickaxes, Masteries.group(pickaxes, OreReader.ID))).contains("by 2", "60 seconds");
    assertThat(Masteries.capstoneText(pickaxes)).contains("5 blocks", "+2 blocks");
  }

  @Test
  void veinbreakerJumpsAOneBlockStoneGapToTheSameOre() {
    buy(Veinbreaker.ID);
    gappedVein();

    vein();

    assertThat(world.blockAt(3, 60, 0).isAir()).isTrue();
  }

  @Test
  void veinminerStopsAtAStoneGapWithoutVeinbreaker() {
    gappedVein();

    vein();

    assertThat(world.blockAt(1, 60, 0).isAir()).isTrue();
    assertThat(world.blockAt(3, 60, 0).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void borerKeepsTheDeepslateBoostFiveSecondsLonger() {
    buy(Borer.ID);
    learn(PickaxeDeepCore.class, 1);
    double before = breakSpeed();

    dig("deepslate");
    platform.scheduler().advance(80);

    assertThat(breakSpeed()).isGreaterThan(before);
  }

  @Test
  void borerKeepsTheObsidianBoostFiveSecondsLonger() {
    buy(Borer.ID);
    learn(PickaxeObsidianRush.class, 3);
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    double before = breakSpeed();

    dig("obsidian");
    platform.scheduler().advance(140);

    assertThat(breakSpeed()).isGreaterThan(before);
  }

  @Test
  void theDeepslateBoostEndsOnTimeWithoutBorer() {
    learn(PickaxeDeepCore.class, 1);
    double before = breakSpeed();

    dig("deepslate");
    platform.scheduler().advance(80);

    assertThat(breakSpeed()).isEqualTo(before);
  }

  @Test
  void oreReaderDoublesGlowMinerRangeAfterAScan() {
    buy(OreReader.ID);
    PickaxeGlowMiner miner = scan();

    pulse(miner, 400);

    assertThat(lights.lit().keySet()).anyMatch((BlockPos lit) -> lit.x() >= 9);
  }

  @Test
  void aScanLeavesGlowMinerRangeAloneWithoutOreReader() {
    PickaxeGlowMiner miner = scan();

    pulse(miner, 400);

    assertThat(lights.lit()).isNotEmpty();
    assertThat(lights.lit().keySet()).noneMatch((BlockPos lit) -> lit.x() >= 9);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndOnModLoadersReachesFiveBlocks() {
    double base = bareReach();
    assertThat(Masteries.buyCapstone(profile.getData(), pickaxes)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    hold();
    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base + 3D);

    capstone();
    hold();

    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base + 5D);
  }

  @Test
  void theCapstoneLeavesTheVeinminerRangeAloneOnModLoaders() {
    capstone();
    longVein();

    vein();

    assertThat(world.blockAt(3, 60, 0).isAir()).isTrue();
    assertThat(world.blockAt(5, 60, 0).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void onBukkitTheCapstoneWidensVeinminerByTwoBlocksInsteadOfReach() {
    double base = bareReach();
    capstone();
    longVein();

    try (MockedStatic<AdaptApi> api = bukkit()) {
      hold();
      vein();
    }

    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base + 3D);
    assertThat(world.blockAt(5, 60, 0).isAir()).isTrue();
  }

  @Test
  void onBukkitVeinminerKeepsItsRangeWithoutTheCapstone() {
    longVein();

    try (MockedStatic<AdaptApi> api = bukkit()) {
      vein();
    }

    assertThat(world.blockAt(3, 60, 0).isAir()).isTrue();
    assertThat(world.blockAt(5, 60, 0).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), pickaxes, Masteries.group(pickaxes, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Veinbreaker.ID);
    buy(Borer.ID);
    buy(OreReader.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), pickaxes)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = pickaxes.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void gappedVein() {
    learn(PickaxeVeinminer.class, 1);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore").set(2, 60, 0, "stone").set(3, 60, 0, "iron_ore");
  }

  private void longVein() {
    learn(PickaxeVeinminer.class, 1);
    for (int x = 0; x <= 5; x++) {
      world.set(x, 60, 0, "iron_ore");
    }
  }

  private void vein() {
    player.setSneaking(true);
    BlockRef origin = world.blockAt(0, 60, 0);
    adapt.post(new BlockBreakEvent(player, origin, true, 0));
    origin.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);
  }

  private double breakSpeed() {
    return player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
  }

  private void dig(String type) {
    double before = breakSpeed();
    BlockRef block = world.set(0, 60, 0, type).blockAt(0, 60, 0);
    adapt.post(new BlockDamageEvent(player, block, player.inventory().mainHand(), false));
    adapt.awaitTicks(() -> breakSpeed() > before, 2_000L);
  }

  /** Learns Glow Miner and Quarry Sense, sets an ore inside the plain range and one only the doubled range reaches, and scans. */
  private PickaxeGlowMiner scan() {
    PickaxeGlowMiner miner = learn(PickaxeGlowMiner.class, 1);
    learn(PickaxeQuarrySense.class, 1);
    world.set(2, 61, 0, "diamond_ore").set(10, 61, 0, "diamond_ore");
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    adapt.awaitTicks(() -> profile.getData().getStat("pickaxe.quarry-sense.scans") >= 1D, 5_000L);
    return miner;
  }

  private void pulse(PickaxeGlowMiner miner, int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      miner.pulse(player);
    }
  }

  private void hold() {
    int held = player.inventory().heldSlot();
    adapt.post(new PlayerItemHeldEvent(player, held + 1, held));
  }

  /** The block reach with no pickaxe in the hand the next held-item event names. */
  private double bareReach() {
    int held = player.inventory().heldSlot();
    player.inventory().setItem(held + 1, FakeItem.of("stick"));
    adapt.post(new PlayerItemHeldEvent(player, held, held + 1));
    return player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE);
  }

  /** {@link AdaptApi#platform()} answering as a Bukkit server, everything else unchanged. */
  private MockedStatic<AdaptApi> bukkit() {
    AdaptPlatform real = AdaptApi.platform();
    PlatformHost host = mock(PlatformHost.class, delegatesTo(real.host()));
    doReturn(PlatformFamily.BUKKIT).when(host).family();
    AdaptPlatform bukkit = new AdaptPlatform(host, real.scheduler(), real.fx(), real.viewers(), real.menus(),
        real.permissions(), real.protection(), real.recipes());
    MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::platform).thenReturn(bukkit);
    return api;
  }

  /** The light blocks Glow Miner shows the player. */
  private static final class Lights implements InvocationHandler {
    private final Map<BlockPos, Integer> lit = new HashMap<>();

    ViewerHost host() {
      return (ViewerHost) Proxy.newProxyInstance(ViewerHost.class.getClassLoader(), new Class<?>[]{ViewerHost.class}, this);
    }

    synchronized Map<BlockPos, Integer> lit() {
      return new HashMap<>(lit);
    }

    @Override
    public synchronized Object invoke(Object proxy, Method method, Object[] args) {
      if (method.getName().equals("sendBlockState")) {
        Loc at = (Loc) args[1];
        BlockStateRef state = (BlockStateRef) args[2];
        BlockPos pos = new BlockPos(at.blockX(), at.blockY(), at.blockZ());
        if (state.type().equals(LIGHT)) {
          lit.put(pos, Integer.parseInt(state.property("level")));
        } else {
          lit.remove(pos);
        }
        return true;
      }
      Class<?> type = method.getReturnType();
      if (type == boolean.class) {
        return false;
      }
      if (type == int.class) {
        return 0;
      }
      if (type == java.util.Collection.class) {
        return List.of();
      }
      return null;
    }
  }
}
