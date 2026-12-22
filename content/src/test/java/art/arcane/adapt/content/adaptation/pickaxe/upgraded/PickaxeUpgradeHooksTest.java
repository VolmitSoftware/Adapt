package art.arcane.adapt.content.adaptation.pickaxe.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBores;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVeinminer;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks pair abilities use to read and extend Earthshaker, Prospector's Charge, Motherlode and Eternal Pick. */
class PickaxeUpgradeHooksTest {
  private static final Id AIR = Id.minecraft("air");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final int CX = 0;
  private static final int CY = 50;
  private static final int CZ = 8;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Delver", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    Earthshaker.faceDepth(null);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onBoredReportsTheFaceTravelAndTheBlocksReallyBroken() {
    mutate();
    learn(Earthshaker.class, 1);
    List<Earthshaker.Bore> bores = new ArrayList<>();
    List<List<BlockRef>> batches = new ArrayList<>();
    subscriptions.add(Earthshaker.onBored(bores::add));
    PickaxeBores.onBatch(Id.adapt("test/batch"), (PlayerRef who, List<BlockRef> cells) -> batches.add(cells));
    try {
      BlockRef origin = boreFace("stone");

      assertThat(bores).singleElement().satisfies((Earthshaker.Bore bore) -> {
        assertThat(bore.player()).isSameAs(player);
        assertThat(bore.origin()).isEqualTo(origin);
        assertThat(bore.face()).isEqualTo(BlockFace.SOUTH);
        assertThat(bore.broken()).hasSize(8);
      });
      assertThat(batches).singleElement().satisfies((List<BlockRef> cells) -> assertThat(cells).hasSize(8));
    } finally {
      PickaxeBores.remove(Id.adapt("test/batch"));
    }
  }

  @Test
  void addBoreableLetsTheBoreCutAnExtraBlockType() {
    mutate();
    learn(Earthshaker.class, 1);
    subscriptions.add(Earthshaker.addBoreable((PlayerRef who, Id type) -> type.equals(Id.minecraft("netherrack"))));
    player.setSneaking(true);
    world.set(0, 60, 2, "netherrack").set(1, 60, 2, "netherrack").set(0, 61, 2, "dirt");
    BlockRef origin = world.blockAt(0, 60, 2);

    breakAndAdvance(origin);

    assertThat(world.blockAt(1, 60, 2).isAir()).isTrue();
    assertThat(world.blockAt(0, 61, 2).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void faceDepthCutsDeeperAlongTheTravel() {
    mutate();
    learn(Earthshaker.class, 1);
    Earthshaker.faceDepth((PlayerRef who, Id type) -> 2);
    player.setSneaking(true);
    world.set(0, 60, 2, "stone").set(0, 60, 3, "stone").set(1, 60, 3, "stone");

    breakAndAdvance(world.blockAt(0, 60, 2));

    assertThat(world.blockAt(0, 60, 3).isAir()).isTrue();
    assertThat(world.blockAt(1, 60, 3).isAir()).isTrue();
  }

  @Test
  void shapeFaceWidensTheFaceAndHardSpeedAllCountsEveryBlock() {
    mutate();
    learn(Earthshaker.class, 1);
    subscriptions.add(Earthshaker.shapeFace((PlayerRef who, BlockRef origin) -> new Earthshaker.Face(5, 3, 1, true)));
    player.setSneaking(true);
    world.set(0, 60, 2, "stone").set(2, 60, 2, "stone").set(-2, 61, 2, "stone").set(3, 60, 2, "stone");

    breakAndAdvance(world.blockAt(0, 60, 2));

    assertThat(world.blockAt(2, 60, 2).isAir()).isTrue();
    assertThat(world.blockAt(-2, 61, 2).isAir()).isTrue();
    assertThat(world.blockAt(3, 60, 2).type()).isEqualTo(STONE);
    assertThat(Earthshaker.cells(BlockFace.SOUTH, BlockFace.SOUTH, world.blockAt(0, 60, 2), 1, 1, 3)).hasSize(2);
  }

  @Test
  void yieldToTakesTheSneakBreakAwayFromTheBore() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    player.setSneaking(true);
    BlockRef origin = world.set(0, 60, 2, "stone").blockAt(0, 60, 2);
    assertThat(earthshaker.bores(player, origin)).isTrue();

    subscriptions.add(Earthshaker.yieldTo((PlayerRef who, BlockRef block) -> block.equals(origin)));

    assertThat(earthshaker.bores(player, origin)).isFalse();
  }

  @Test
  void isStoneAndBoreableReadEarthshakersLists() {
    assertThat(Earthshaker.isStone(STONE)).isTrue();
    assertThat(Earthshaker.isStone(Id.minecraft("deepslate"))).isTrue();
    assertThat(Earthshaker.isStone(Id.minecraft("obsidian"))).isFalse();
    assertThat(Earthshaker.boreable(Id.minecraft("obsidian"), FakeItem.tool("diamond_pickaxe", 1561))).isTrue();
    assertThat(Earthshaker.boreable(Id.minecraft("obsidian"), FakeItem.tool("stone_pickaxe", 131))).isFalse();
    assertThat(Earthshaker.boreable(Id.minecraft("dirt"), FakeItem.tool("diamond_pickaxe", 1561))).isFalse();
  }

  @Test
  void onCraftedChangesTheChargeRecipeOutput() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    ItemRef made = ((ProspectorsCharge) earthshaker.getTools().getFirst()).create(new ProspectorsCharge.Data());
    Id source = Id.adapt("test/crafted");
    ProspectorsCharge.onCrafted(source, (PlayerRef who, ItemRef result) -> result.copyWithAmount(3));
    try {
      PrepareItemCraftEvent event = adapt.post(new PrepareItemCraftEvent(player, List.of(), ProspectorsCharge.ID,
          CraftItemEvent.RecipeKind.SHAPELESS, false, made));
      assertThat(event.result().amount()).isEqualTo(3);
    } finally {
      ProspectorsCharge.onCrafted(source, null);
    }
  }

  @Test
  void aShapedPlanOpensOnlyItsBlocksAndTheDetonationIsHeard() {
    Earthshaker earthshaker = chargeSetup();
    BlockRef target = block(2, 0, 0);
    subscriptions.add(ProspectorsCharge.shapePlan((PlayerRef who, BlockRef center, BlockFace pressed, int radius, int level,
                                                   ItemRef pickaxe, ItemRef charge) -> List.of(center, target)));
    List<ProspectorsCharge.Detonation> heard = new ArrayList<>();
    subscriptions.add(ProspectorsCharge.onDetonated(heard::add));
    holdCharges(earthshaker, 2);

    press(center());
    player.inventory().setHeldSlot(3);
    platform.scheduler().advance(earthshaker.getConfig().chargeFuseTicks + 20);

    assertThat(center().isAir()).isTrue();
    assertThat(target.isAir()).isTrue();
    assertThat(block(1, 0, 0).type()).isEqualTo(STONE);
    assertThat(heard).singleElement().satisfies((ProspectorsCharge.Detonation detonation) -> {
      assertThat(detonation.player()).isSameAs(player);
      assertThat(detonation.center()).isEqualTo(center());
      assertThat(detonation.spent()).isNotNull();
    });
  }

  @Test
  void aHeldChargeWaitsUntilItIsSetOff() {
    Earthshaker earthshaker = chargeSetup();
    List<BlockRef> held = new ArrayList<>();
    subscriptions.add(ProspectorsCharge.control((PlayerRef who, BlockRef charge) -> held.add(charge)));
    holdCharges(earthshaker, 2);

    press(center());
    player.inventory().setHeldSlot(3);
    platform.scheduler().advance(earthshaker.getConfig().chargeFuseTicks + 20);
    assertThat(center().type()).isEqualTo(STONE);

    assertThat(ProspectorsCharge.detonate(player, held.getFirst(), true)).isTrue();
    platform.scheduler().advance(20);

    assertThat(center().isAir()).isTrue();
    assertThat(ProspectorsCharge.detonate(player, held.getFirst(), true)).isFalse();
  }

  @Test
  void aHeldChargeSetOffWithoutRockOpensNothing() {
    Earthshaker earthshaker = chargeSetup();
    List<BlockRef> held = new ArrayList<>();
    subscriptions.add(ProspectorsCharge.control((PlayerRef who, BlockRef charge) -> held.add(charge)));
    holdCharges(earthshaker, 2);
    press(center());

    assertThat(ProspectorsCharge.detonate(player, held.getFirst(), false)).isTrue();
    player.inventory().setHeldSlot(3);
    platform.scheduler().advance(20);

    assertThat(center().type()).isEqualTo(STONE);
  }

  @Test
  void liveLimitLetsSeveralChargesLiveAtOnce() {
    Earthshaker earthshaker = chargeSetup();
    holdCharges(earthshaker, 3);
    subscriptions.add(ProspectorsCharge.liveLimit((PlayerRef who) -> 2));

    press(center());
    press(block(0, 3, 0));
    press(block(0, -3, 0));

    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void detonateAtStartsAWiderBlastWithoutACraftedCharge() {
    Earthshaker earthshaker = chargeSetup();
    player.inventory().setHeldSlot(3);
    List<ProspectorsCharge.Detonation> heard = new ArrayList<>();
    subscriptions.add(ProspectorsCharge.onDetonated(heard::add));

    assertThat(ProspectorsCharge.current()).isSameAs(earthshaker.charge);
    assertThat(ProspectorsCharge.current().detonate(player, center(), 1, player.inventory().mainHand())).isTrue();
    platform.scheduler().advance(earthshaker.getConfig().chargeFuseTicks + 40);

    assertThat(center().isAir()).isTrue();
    assertThat(block(2, 0, 0).isAir()).isTrue();
    assertThat(heard).singleElement().satisfies((ProspectorsCharge.Detonation detonation) ->
        assertThat(detonation.radius()).isEqualTo(earthshaker.getChargeRadius(1) + 1));
    assertThat(earthshaker.charge.detonate(player, block(0, 0, 4), 0, FakeItem.of("dirt"))).isFalse();
  }

  @Test
  void pressSetsABloodChargeAndShapePressSetsItsFuse() {
    Earthshaker earthshaker = chargeSetup();
    subscriptions.add(ProspectorsCharge.shapePress(new ProspectorsCharge.PressShaper() {
      @Override
      public int fuseTicks(PlayerRef who, BlockRef wall, int fuseTicks) {
        return 5;
      }

      @Override
      public boolean pressInLava(PlayerRef who) {
        return false;
      }
    }));
    player.inventory().setHeldSlot(3);

    assertThat(ProspectorsCharge.press(player, center(), BlockFace.UP)).isNotNull();
    platform.scheduler().advance(25);

    assertThat(center().isAir()).isTrue();
    assertThat(earthshaker.charge.detonate(player, block(0, 0, 4), 0, player.inventory().mainHand())).isTrue();
  }

  @Test
  void addOpenableLetsAChargeOpenAnExtraBlock() {
    Earthshaker earthshaker = chargeSetup();
    world.set(CX + 1, CY, CZ, "netherrack");
    subscriptions.add(ProspectorsCharge.addOpenable((PlayerRef who, Id type) -> type.equals(Id.minecraft("netherrack"))));
    player.inventory().setHeldSlot(3);

    assertThat(earthshaker.charge.detonate(player, center(), 0, player.inventory().mainHand())).isTrue();
    platform.scheduler().advance(earthshaker.getConfig().chargeFuseTicks + 40);

    assertThat(block(1, 0, 0).isAir()).isTrue();
  }

  @Test
  void theChargeDataCarriesAShapedForm() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    ProspectorsCharge tool = (ProspectorsCharge) earthshaker.getTools().getFirst();
    ProspectorsCharge.Data shaped = new ProspectorsCharge.Data();
    shaped.form = "BORE";

    ItemRef item = tool.create(shaped);

    assertThat(tool.read(item).orElseThrow().form).isEqualTo("BORE");
  }

  @Test
  void veinOfFollowsMotherlodesVeinUpToTheCapAndOnVeinHearsTheMinedCells() {
    mutate();
    Motherlode motherlode = learn(Motherlode.class, 1);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore").set(2, 60, 0, "iron_ore").set(3, 60, 0, "iron_ore");
    BlockRef origin = world.blockAt(0, 60, 0);

    assertThat(motherlode.veinOf(player, origin, 2)).hasSize(2);
    assertThat(motherlode.veinOf(player, origin, 10)).hasSize(3);

    List<Integer> natural = new ArrayList<>();
    List<Set<BlockRef>> veins = new ArrayList<>();
    Id key = Id.adapt("test/vein");
    Motherlode.onVein(key, (PlayerRef who, Id ore, List<BlockRef> cells, int count) -> natural.add(cells.size()));
    subscriptions.add(PickaxeVeinminer.onVeinBroken((PlayerRef who, Id ore, BlockRef from, Set<BlockRef> broken) -> veins.add(broken)));
    try {
      player.setSneaking(true);
      breakAndAdvance(origin);
    } finally {
      Motherlode.onVein(key, null);
    }

    assertThat(natural).containsExactly(3);
    assertThat(veins).singleElement().satisfies((Set<BlockRef> broken) -> assertThat(broken).hasSize(3));
  }

  @Test
  void boreFaceBreaksTheOriginAndFaceWithAPickaxeOutOfHandAndChargesIt() {
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);
    player.holding(FakeItem.empty());
    Earthshaker earthshaker = earthshaker();
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, "stone");
      }
    }
    world.set(1, 61, 2, "dirt");
    List<Earthshaker.Bore> bores = new ArrayList<>();
    subscriptions.add(Earthshaker.onBored(bores::add));

    int broken = earthshaker.boreFace(player, world.blockAt(0, 60, 2), BlockFace.SOUTH, pick);

    assertThat(broken).isEqualTo(8);
    assertThat(world.blockAt(0, 60, 2).isAir()).isTrue();
    assertThat(world.blockAt(-1, 59, 2).isAir()).isTrue();
    assertThat(world.blockAt(1, 61, 2).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(pick.damage()).isEqualTo(8);
    assertThat(bores).isEmpty();
  }

  @Test
  void boreFaceRefusesANonPickaxe() {
    world.set(0, 60, 2, "stone");

    assertThat(earthshaker().boreFace(player, world.blockAt(0, 60, 2), BlockFace.SOUTH, FakeItem.of("stick")))
        .isZero();
    assertThat(world.blockAt(0, 60, 2).type()).isEqualTo(STONE);
  }

  @Test
  void quarryBoresTheSneakFaceAfterTheOriginBreaksWithTheGivenPickaxe() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);
    player.holding(FakeItem.empty());
    player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, "stone");
      }
    }
    List<Earthshaker.Bore> bores = new ArrayList<>();
    subscriptions.add(Earthshaker.onBored(bores::add));
    BlockRef origin = world.blockAt(0, 60, 2);

    earthshaker.quarry(player, origin, pick, BlockFace.SOUTH);
    origin.setType(AIR, false);
    platform.scheduler().advance(1);

    assertThat(bores).singleElement().satisfies((Earthshaker.Bore bore) -> assertThat(bore.broken()).hasSize(8));
    assertThat(pick.damage()).isEqualTo(8);
  }

  @Test
  void quarryNeedsTheSneak() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);
    world.set(0, 60, 2, "stone").set(1, 60, 2, "stone");
    BlockRef origin = world.blockAt(0, 60, 2);

    earthshaker.quarry(player, origin, pick, BlockFace.SOUTH);
    origin.setType(AIR, false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(1, 60, 2).type()).isEqualTo(STONE);
  }

  @Test
  void veinmineTakesTheVeinWithTheGivenPickaxe() {
    mutate();
    Motherlode motherlode = learn(Motherlode.class, 1);
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);
    player.holding(FakeItem.empty());
    player.setSneaking(true);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore").set(2, 60, 0, "iron_ore").set(3, 60, 0, "iron_ore");
    BlockRef origin = world.blockAt(0, 60, 0);
    List<Integer> natural = new ArrayList<>();
    Id key = Id.adapt("test/veinmine");
    Motherlode.onVein(key, (PlayerRef who, Id ore, List<BlockRef> cells, int count) -> natural.add(count));
    try {
      motherlode.veinmine(player, origin, pick);
      origin.setType(AIR, false);
      platform.scheduler().advance(1);
    } finally {
      Motherlode.onVein(key, null);
    }

    assertThat(world.blockAt(3, 60, 0).isAir()).isTrue();
    assertThat(pick.damage()).isEqualTo(3);
    assertThat(natural).containsExactly(4);
  }

  @Test
  void veinmineSkipsWithoutMotherlode() {
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);
    player.setSneaking(true);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore");
    BlockRef origin = world.blockAt(0, 60, 0);

    motherlode().veinmine(player, origin, pick);
    origin.setType(AIR, false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(1, 60, 0).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  private Earthshaker earthshaker() {
    return SkillHost.of(registry.getSkill("pickaxe")).getUpgrades().stream().filter(Earthshaker.class::isInstance)
        .map(Earthshaker.class::cast).findFirst().orElseThrow();
  }

  private Motherlode motherlode() {
    return SkillHost.of(registry.getSkill("pickaxe")).getUpgrades().stream().filter(Motherlode.class::isInstance)
        .map(Motherlode.class::cast).findFirst().orElseThrow();
  }

  @Test
  void hardenStackAddsATierWithinTheGivenCapAndTierReadsIt() {
    mutate();
    EternalPick eternal = learn(EternalPick.class, 3);

    assertThat(eternal.hardenStack(player, 1, 1000L)).isTrue();
    assertThat(eternal.hardenStack(player, 1, 1000L)).isTrue();

    assertThat(eternal.tier(player)).isEqualTo(1);
    assertThat(player.effect(RESISTANCE).amplifier()).isZero();
  }

  @Test
  void addStacksAndKeepStacksOnceGuardASpend() {
    mutate();
    EternalPick eternal = learn(EternalPick.class, 1);

    assertThat(eternal.addStacks(player, 4)).isEqualTo(4);
    eternal.keepStacksOnce(player);

    assertThat(eternal.spend(player)).isFalse();
    assertThat(eternal.hardening.stacks(player)).isEqualTo(4);
    assertThat(eternal.spend(player)).isTrue();
    assertThat(eternal.hardening.stacks(player)).isZero();
  }

  private BlockRef boreFace(String type) {
    player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, type);
      }
    }
    BlockRef origin = world.blockAt(0, 60, 2);
    breakAndAdvance(origin);
    return origin;
  }

  private void breakAndAdvance(BlockRef origin) {
    adapt.post(new BlockDamageEvent(player, origin, player.inventory().mainHand(), false));
    adapt.post(new BlockBreakEvent(player, origin, true, 0));
    origin.setType(AIR, false);
    platform.scheduler().advance(1);
  }

  private Earthshaker chargeSetup() {
    mutate();
    Earthshaker earthshaker = learn(Earthshaker.class, 1);
    player.inventory().setItem(3, FakeItem.tool("diamond_pickaxe", 1561));
    for (int x = -5; x <= 5; x++) {
      for (int y = -5; y <= 5; y++) {
        for (int z = -5; z <= 5; z++) {
          world.set(CX + x, CY + y, CZ + z, "stone");
        }
      }
    }
    return earthshaker;
  }

  private void holdCharges(Earthshaker earthshaker, int amount) {
    ItemRef charges = ((ProspectorsCharge) earthshaker.getTools().getFirst()).create(new ProspectorsCharge.Data());
    charges.setAmount(amount);
    player.inventory().setItem(0, charges);
    player.inventory().setHeldSlot(0);
  }

  private void press(BlockRef wall) {
    ItemRef hand = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, hand, wall,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private BlockRef center() {
    return block(0, 0, 0);
  }

  private BlockRef block(int dx, int dy, int dz) {
    return world.blockAt(CX + dx, CY + dy, CZ + dz);
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("pickaxe", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("pickaxe"), registry.getSkill("stealth"), "Delver"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("pickaxe")).getUpgrades().stream().filter(type::isInstance)
        .map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("pickaxe").setAdaptation(upgrade, level);
    return upgrade;
  }
}
