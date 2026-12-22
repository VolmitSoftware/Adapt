package art.arcane.adapt.content.adaptation.herbalism.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismScarecrows;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks Herbalism's upgrades expose to pair abilities. */
class HerbalismUpgradeHooksTest {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer player;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    player = bench.player;
    bench.kit.mutate("herbalism", "stealth");
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    bench.close();
  }

  @Test
  void absorbHooksHearEachAbsorbWithTheIncomingDamage() {
    IronStomach stomach = bench.upgrade("herbalism", IronStomach.class, 1);
    fed(20, 10F);
    List<double[]> heard = new ArrayList<>();
    subscriptions.add(HerbalismHungerShield.onAbsorb((PlayerRef p, EntityDamageEvent hit, double absorbed, double incoming) ->
        heard.add(new double[] {absorbed, incoming})));

    double left = damage(10D).damage();

    assertThat(heard).hasSize(1);
    assertThat(heard.get(0)[1]).isEqualTo(10D);
    assertThat(heard.get(0)[0]).isEqualTo(10D * stomach.getEffectiveness(1));
    assertThat(left).isEqualTo(10D - heard.get(0)[0]);
  }

  @Test
  void theStopHookRunsOnceWhenFoodReachesTheFloor() {
    bench.upgrade("herbalism", IronStomach.class, 1);
    fed(HerbalismHungerShield.MIN_FOOD, 0F);
    AtomicInteger stops = new AtomicInteger();
    subscriptions.add(HerbalismHungerShield.onAbsorb(new HerbalismHungerShield.AbsorbHook() {
      @Override
      public void absorbed(PlayerRef p, EntityDamageEvent hit, double absorbed, double incoming) {
      }

      @Override
      public void stopped(PlayerRef p) {
        stops.incrementAndGet();
      }
    }));

    damage(4D);
    damage(4D);

    assertThat(stops).hasValue(1);
  }

  @Test
  void aPerFoodBonusMakesEachFoodPointAbsorbMore() {
    bench.upgrade("herbalism", IronStomach.class, 1);
    fed(10, 0F);
    subscriptions.add(HerbalismHungerShield.onAbsorb(new HerbalismHungerShield.AbsorbHook() {
      @Override
      public void absorbed(PlayerRef p, EntityDamageEvent hit, double absorbed, double incoming) {
      }

      @Override
      public double perFood(PlayerRef p, EntityDamageEvent hit, double base) {
        return base * 2D;
      }
    }));

    double left = damage(10D).damage();

    assertThat(left).isEqualTo(5D);
    assertThat(player.foodLevel() + player.saturation()).isBetween(7F, 8F);
  }

  @Test
  void shareHooksAddUpToTheCapAndAFullShareOverrides() {
    EntityDamageEvent hit = new EntityDamageEvent(player, DamageCause.MAGIC, MAGIC, 10D, FinalDamage.IDENTITY);
    subscriptions.add(HerbalismHungerShield.onShare((PlayerRef p, EntityDamageEvent e, double base) -> base + 0.2D));
    subscriptions.add(HerbalismHungerShield.onShare((PlayerRef p, EntityDamageEvent e, double base) -> base + 0.3D));

    assertThat(HerbalismHungerShield.shareFor(player, hit, 0.3D, 0.9D)).isCloseTo(0.8D, Offset.offset(1E-9));
    assertThat(HerbalismHungerShield.shareFor(player, hit, 0.6D, 0.9D)).isEqualTo(0.9D);

    subscriptions.add(HerbalismHungerShield.onShare((PlayerRef p, EntityDamageEvent e, double base) -> 1D));

    assertThat(HerbalismHungerShield.shareFor(player, hit, 0.3D, 0.9D)).isEqualTo(1D);
  }

  @Test
  void ironStomachReadsTheShareHooks() {
    bench.upgrade("herbalism", IronStomach.class, 1);
    fed(20, 10F);
    subscriptions.add(HerbalismHungerShield.onShare((PlayerRef p, EntityDamageEvent e, double base) -> 1D));

    assertThat(damage(10D).damage()).isZero();
  }

  @Test
  void costHooksPayAtTheFloorButNeverForPlayerHits() {
    bench.upgrade("herbalism", IronStomach.class, 1);
    fed(HerbalismHungerShield.MIN_FOOD, 0F);
    subscriptions.add(HerbalismHungerShield.onCost((PlayerRef p, EntityDamageEvent e, double unpaid) -> unpaid));

    assertThat(damage(10D).damage()).isLessThan(10D);

    FakePlayer rival = bench.platform.player("Rival", 2D, Y, 0D);
    EntityDamageByEntityEvent duel = bench.adapt.post(new EntityDamageByEntityEvent(player, rival, rival,
        DamageCause.ENTITY_ATTACK, MAGIC, 10D, false, FinalDamage.IDENTITY));

    assertThat(duel.damage()).isEqualTo(10D);
  }

  @Test
  void absorbForPaysAPetsHitFromItsOwnersFoodDownToTheFloor() {
    IronStomach stomach = bench.upgrade("herbalism", IronStomach.class, 1);
    fed(10, 0F);
    FakeLiving pet = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1D, Y, 0D));
    EntityDamageEvent bite = new EntityDamageEvent(pet, DamageCause.ENTITY_ATTACK, MAGIC, 10D, FinalDamage.IDENTITY);

    double absorbed = stomach.absorbFor(player, bite, 0.5D, 8);

    assertThat(absorbed).isEqualTo(2D);
    assertThat(bite.damage()).isEqualTo(8D);
    assertThat(player.foodLevel()).isEqualTo(8);
  }

  @Test
  void feedAddsTheMealAndItsExtraShareCappedAtAFullBar() {
    IronStomach stomach = bench.upgrade("herbalism", IronStomach.class, 1);
    fed(4, 0F);

    stomach.feed(player, FakeItem.of("bread"));

    assertThat(player.foodLevel()).isEqualTo(14);

    stomach.feed(player, FakeItem.of("cooked_beef"));

    assertThat(player.foodLevel()).isEqualTo(20);
  }

  @Test
  void pulseListenersHearEachWildgrowthPulseWithTheLevel() throws InterruptedException {
    Wildgrowth wildgrowth = bench.upgrade("herbalism", Wildgrowth.class, 2);
    fed(20, 5F);
    List<Integer> levels = new ArrayList<>();
    subscriptions.add(Wildgrowth.onPulse((PlayerRef p, Integer level) -> levels.add(level)));

    long deadline = System.currentTimeMillis() + 5_000L;
    while (levels.isEmpty() && System.currentTimeMillis() < deadline) {
      wildgrowth.onTick();
      bench.advance(1);
      Thread.sleep(10L);
    }

    assertThat(levels).isNotEmpty().allMatch((Integer level) -> level == 2);
  }

  @Test
  void wildgrowthIsActiveOnlyAboveItsFoodFloor() {
    Wildgrowth wildgrowth = bench.upgrade("herbalism", Wildgrowth.class, 1);
    fed(20, 0F);

    assertThat(wildgrowth.active(player)).isTrue();

    fed(10, 0F);

    assertThat(wildgrowth.active(player)).isFalse();
  }

  @Test
  void sweepHarvestsTheFieldAndReportsToListenersUnlessItIsAnEcho() {
    HarvestMoon moon = bench.upgrade("herbalism", HarvestMoon.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    List<Integer> swept = new ArrayList<>();
    List<BlockRef> harvested = new ArrayList<>();
    subscriptions.add(HarvestMoon.onSweep((PlayerRef p, List<HarvestMoon.Pick> picks) -> swept.add(picks.size())));
    subscriptions.add(HarvestMoon.onHarvest(Id.adapt("test/harvest"), (PlayerRef p, BlockRef crop) -> harvested.add(crop)));
    crop(1, 1, 7);
    crop(2, 1, 7);

    moon.sweep(player, block(1, 1), 3D, false);

    assertThat(swept).containsExactly(2);
    assertThat(harvested).hasSize(2);
    assertThat(block(1, 1).state().age() == 0 || block(1, 1).type().isAir()).isTrue();

    crop(1, 1, 7);
    moon.sweep(player, block(1, 1), 3D, true);

    assertThat(swept).containsExactly(2);
    assertThat(harvested).hasSize(2);
    assertThat(block(1, 1).state().age() == 0 || block(1, 1).type().isAir()).isTrue();
  }

  @Test
  void fieldHooksSeeUnripeCropsNearestFirstAndWhatTheyRipenJoinsTheSweep() {
    HarvestMoon moon = bench.upgrade("herbalism", HarvestMoon.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    crop(1, 1, 7);
    crop(3, 1, 2);
    crop(2, 1, 3);
    List<BlockPos> seen = new ArrayList<>();
    subscriptions.add(HarvestMoon.beforeSweep((PlayerRef p, BlockRef target, List<BlockRef> unripe) -> {
      for (BlockRef crop : unripe) {
        seen.add(crop.pos());
      }
      BlockRef nearest = unripe.get(0);
      nearest.setState(nearest.state().with("age", "7"), false);
    }));

    moon.sweep(player, block(1, 1), 3D, false);

    assertThat(seen).containsExactly(new BlockPos(2, Y, 1), new BlockPos(3, Y, 1));
    assertThat(block(2, 1).state().age() == 0 || block(2, 1).type().isAir()).isTrue();
    assertThat(block(3, 1).state().age()).isEqualTo(2);
  }

  @Test
  void reapHandsEveryStackToTheSinkAndCountsTheCrops() {
    HarvestMoon moon = bench.upgrade("herbalism", HarvestMoon.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    crop(1, 1, 7);
    crop(1, 2, 7);
    List<ItemRef> sunk = new ArrayList<>();

    int crops = moon.reap(player, block(1, 1), 3D, sunk::add);

    assertThat(crops).isEqualTo(2);
    assertThat(sunk).extracting(ItemRef::type).contains(WHEAT);
    assertThat(player.inventory().contains(WHEAT, 1)).isFalse();
  }

  @Test
  void theGestureCooldownIsSharedWithTheClickSweep() {
    HarvestMoon moon = bench.upgrade("herbalism", HarvestMoon.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));

    assertThat(moon.gestureReady(player)).isTrue();

    moon.markGesture(player);

    assertThat(moon.gestureReady(player)).isFalse();
    crop(1, 1, 7);
    click(block(1, 1));
    assertThat(block(1, 1).state().age()).isEqualTo(7);
  }

  @Test
  void theScarecrowsArePublicAndEachPostKnowsItsHead() {
    HarvestMoon moon = bench.upgrade("herbalism", HarvestMoon.class, 1);
    HerbalismScarecrows scarecrows = moon.scarecrows();
    player.holding(((Scarecrow) moon.getTools().getFirst()).worn(0));
    BlockRef ground = bench.world.blockAt(4, Y - 1, 4);
    bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), ground, BlockFace.UP, ground.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    bench.advance(2);

    List<HerbalismScarecrows.Post> posts = scarecrows.of(player.uuid());

    assertThat(posts).hasSize(1);
    Loc head = posts.get(0).head();
    assertThat(head).isNotNull();
    assertThat(head.x()).isEqualTo(4.5D);
    assertThat(head.z()).isEqualTo(4.5D);
  }

  private void fed(int food, float saturation) {
    player.setFoodLevel(food);
    player.setSaturation(saturation);
  }

  private EntityDamageEvent damage(double amount) {
    return bench.adapt.post(new EntityDamageEvent(player, DamageCause.MAGIC, MAGIC, amount, FinalDamage.IDENTITY));
  }

  private void crop(int x, int z, int age) {
    bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
  }

  private BlockRef block(int x, int z) {
    return bench.world.blockAt(x, Y, z);
  }

  private void click(BlockRef block) {
    bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
