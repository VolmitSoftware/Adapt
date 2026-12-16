package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.PlacementStore;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.ThrowingPresentation;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Deep Salvager, Coral Gardener and passive swim XP, each against the loop that would farm it. */
class SeaborneFarmingRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private PlacementStore placements;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 41D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    placements = new PlacementStore();
    for (int x = -2; x <= 6; x++) {
      for (int z = -2; z <= 2; z++) {
        platform.world().set(x, 41, z, "water");
      }
    }
  }

  @AfterEach
  void stop() {
    placements.close();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void oneTreasureFittingOutOfThreeCountsAsSalvaged() {
    FakeContainer chest = new FakeContainer(1);
    FakeItem stack = FakeItem.of("gold_ingot");
    chest.setItem(0, stack.copyWithAmount(63));

    assertThat(SeaborneDeepSalvager.addTreasure(chest, stack.copyWithAmount(3))).isOne();
    assertThat(chest.item(0).amount()).isEqualTo(64);
    assertThat(SeaborneDeepSalvager.addTreasure(chest, stack)).isZero();
  }

  @Test
  void deepSalvagerPaysANaturalChestOnceAndAPlacedChestNever() {
    SeaborneDeepSalvager salvager = learn(SeaborneDeepSalvager.class, 4);
    player.setInWater(true);

    BlockRef natural = chestAt(2, 41, 0);
    assertThat(open(natural)).isPositive();
    double paid = XpPaid.by(profile, salvager);
    assertThat(paid).isPositive();
    assertThat(open(natural)).isZero();

    adapt.post(new BlockBreakEvent(player, natural, true, 0));
    platform.world().set(2, 41, 0, "water");
    BlockRef replaced = placeChest(2, 41, 0);
    assertThat(open(replaced)).isZero();

    BlockRef placed = placeChest(4, 41, 0);
    assertThat(open(placed)).isZero();
    assertThat(XpPaid.by(profile, salvager)).isEqualTo(paid);
  }

  @Test
  void aFailedSalvageFlyInStillStampsTheChestAndPaysXp() {
    SeaborneDeepSalvager salvager = learn(SeaborneDeepSalvager.class, 4);
    player.setInWater(true);
    RuntimeException failure = ThrowingPresentation.install(FlyInPort.class);

    BlockRef chest = chestAt(2, 41, 0);
    assertThat(open(chest)).isPositive();

    assertThat(XpPaid.by(profile, salvager)).isPositive();
    assertThat(open(chest)).isZero();
    assertThat(platform.log().errors()).contains(failure);
  }

  @Test
  void coralGardenerPaysNoXpForReplacingAReefBlockJustBroken() {
    SeaborneCoralGardener gardener = learn(SeaborneCoralGardener.class, 1);

    placeReef(3, 40, 1);
    double first = XpPaid.by(profile, gardener);
    assertThat(first).isPositive();

    adapt.post(new BlockBreakEvent(player, platform.world().blockAt(3, 40, 1), true, 0));
    platform.world().set(3, 40, 1, "water");
    placeReef(3, 40, 1);

    assertThat(XpPaid.by(profile, gardener)).isEqualTo(first);
  }

  @Test
  void aCurrentCarryingAnIdlePlayerPaysNoSwimXp() throws Exception {
    player.setInWater(true);
    player.setRemainingAir(200);

    drift();
    pulseSwim();
    assertThat(swimXp()).isZero();

    adapt.post(new PlayerInputEvent(player, new PlayerInput(true, false, false, false, false, false, false)));
    drift();
    pulseSwim();
    assertThat(swimXp()).isPositive();
  }

  private void drift() {
    Loc from = player.location();
    Loc to = from.add(1D, 0D, 0D);
    adapt.post(new PlayerMoveEvent(player, from, to));
    player.moveTo(to);
  }

  private void pulseSwim() throws ReflectiveOperationException {
    Method pulse = SkillSeaborne.class.getDeclaredMethod("pulseSwimmingXp", PlayerRef.class, long.class);
    pulse.setAccessible(true);
    pulse.invoke(registry.getSkill("seaborne"), player, 2120L);
  }

  private double swimXp() {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot source : profile.getData().getXpEarnings().snapshot()) {
      if (source.source().contains("swim")) {
        requested += source.requested();
      }
    }
    return requested;
  }

  private BlockRef chestAt(int x, int y, int z) {
    platform.world().set(x, y, z, "chest");
    platform.world().blockEntity(new BlockPos(x, y, z));
    return platform.world().blockAt(x, y, z);
  }

  private BlockRef placeChest(int x, int y, int z) {
    BlockRef chest = chestAt(x, y, z);
    adapt.post(new BlockPlaceEvent(player, chest, FakeBlockState.of("water"), platform.world().blockAt(x, y - 1, z),
        FakeItem.of("chest"), Hand.MAIN_HAND));
    return chest;
  }

  private void placeReef(int x, int y, int z) {
    platform.world().set(x, y, z, "prismarine");
    adapt.post(new BlockPlaceEvent(player, platform.world().blockAt(x, y, z), FakeBlockState.of("water"),
        platform.world().blockAt(x, y - 1, z), FakeItem.of("prismarine"), Hand.MAIN_HAND));
  }

  private int open(BlockRef chest) {
    InventoryRef inventory = chest.container();
    int before = filled(inventory);
    adapt.post(new InventoryOpenEvent(player, InventoryKind.CHEST, inventory, chest, null));
    return filled(inventory) - before;
  }

  private static int filled(InventoryRef inventory) {
    int count = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      if (inventory.item(slot) != null && !inventory.item(slot).isEmpty()) {
        count++;
      }
    }
    return count;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("seaborne").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(adaptation, level);
    return adaptation;
  }
}
