package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryVillagerAtt;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerTradeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, third ability: Village Founder prices your own villagers as a hero would. */
class VillageFounderTest {
  private static final int Y = SignatureBench.Y;
  private static final Id HERO = Id.minecraft("hero_of_the_village");
  private static final long WORK_TIME = 3_000L;
  private static final long NIGHT = 13_000L;
  private static final long GAP = 60_001L;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Clock clock;
  private Merchants merchants;

  @BeforeEach
  void start() {
    merchants = new Merchants();
    AdaptPorts.install(MerchantPort.class, merchants);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
    rig.bench.world.fullTime(WORK_TIME);
  }

  @AfterEach
  void stop() {
    rig.close();
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    AdaptPorts.uninstall(MerchantPort.class);
  }

  private VillageFounder learn(int level) {
    return rig.learn(AbilitySlot.THIRD, level, VillageFounder.class);
  }

  private FakeLiving villager() {
    return rig.bench.world.add(new FakeLiving(Id.minecraft("villager"), new Loc(rig.bench.world, 3.5D, Y, 3.5D)));
  }

  /** Your own bed and lectern beside the villager. */
  private void built() {
    rig.place(6, Y, 3, "white_bed");
    rig.place(4, Y, 3, "lectern");
  }

  private void open(FakeLiving villager) {
    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, villager, Hand.MAIN_HAND, Vec3.ZERO));
  }

  private int price(FakeLiving villager, int base, int special) {
    int price = special;
    for (MerchantPort.PriceHook hook : merchants.hooks) {
      price = hook.specialPrice(rig.bench.player, villager, FakeItem.of("enchanted_book"), base, price);
    }
    return price;
  }

  private void trade(FakeLiving villager) {
    rig.bench.adapt.post(new PlayerTradeEvent(rig.bench.player, villager, FakeItem.of("enchanted_book"), true, true));
  }

  private void tick(VillageFounder founder) {
    founder.onTick();
    rig.bench.advance(1);
  }

  @Test
  void yourVillagerPricesAsHeroThreeWithNoEffect() {
    learn(1);
    built();
    FakeLiving villager = villager();

    open(villager);

    assertThat(price(villager, 22, 0)).isEqualTo(-DiscoveryVillagerAtt.heroDiscount(22, 2));
    assertThat(rig.bench.player.effect(HERO)).isNull();
  }

  @Test
  void theTopLevelPricesAsHeroFive() {
    learn(3);
    built();
    FakeLiving villager = villager();

    open(villager);

    assertThat(price(villager, 22, 0)).isEqualTo(-DiscoveryVillagerAtt.heroDiscount(22, 4));
    assertThat(price(villager, 22, 0)).isLessThan(-DiscoveryVillagerAtt.heroDiscount(22, 2));
  }

  @Test
  void aPriceNeverDropsBelowOneEmeraldWithCureDiscounts() {
    learn(3);
    built();
    FakeLiving villager = villager();

    open(villager);

    assertThat(3 + price(villager, 3, -2)).isEqualTo(1);
  }

  @Test
  void aVillagerWithABedYouDidNotPlaceKeepsVanillaPrices() {
    learn(3);
    rig.block(6, Y, 3, "white_bed");
    rig.place(4, Y, 3, "lectern");
    FakeLiving villager = villager();

    open(villager);

    assertThat(price(villager, 22, -4)).isEqualTo(-4);
  }

  @Test
  void anExtraRestockResetsOffersAtTheJobSiteInWorkHours() {
    VillageFounder founder = learn(1);
    built();
    FakeLiving villager = villager();
    open(villager);
    trade(villager);

    tick(founder);

    assertThat(merchants.restocked).containsExactly(villager);
  }

  @Test
  void noExtraRestockAtNight() {
    VillageFounder founder = learn(3);
    built();
    FakeLiving villager = villager();
    open(villager);
    trade(villager);
    rig.bench.world.fullTime(NIGHT);

    tick(founder);

    assertThat(merchants.restocked).isEmpty();
  }

  @Test
  void restocksStopAtTheDailyCap() {
    VillageFounder founder = learn(1);
    built();
    FakeLiving villager = villager();
    open(villager);
    trade(villager);
    tick(founder);

    clock.advance(GAP);
    open(villager);
    trade(villager);
    tick(founder);

    assertThat(merchants.restocked).hasSize(1);
    assertThat(founder.restocksToday(villager)).isEqualTo(1);
  }

  @Test
  void theTopLevelRestocksTwiceExtraADay() {
    VillageFounder founder = learn(3);
    built();
    FakeLiving villager = villager();
    open(villager);
    trade(villager);
    tick(founder);

    clock.advance(GAP);
    open(villager);
    trade(villager);
    tick(founder);

    assertThat(merchants.restocked).hasSize(2);
  }

  @Test
  void noRestockWithoutTradingFirst() {
    VillageFounder founder = learn(3);
    built();
    FakeLiving villager = villager();
    open(villager);

    tick(founder);

    assertThat(merchants.restocked).isEmpty();
  }

  /** A merchant port that records the hooks and restocks it is given. */
  private static final class Merchants implements MerchantPort {
    final List<PriceHook> hooks = new ArrayList<>();
    final List<EntityRef> restocked = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Subscription onPrices(PriceHook hook) {
      hooks.add(hook);
      return () -> hooks.remove(hook);
    }

    @Override
    public boolean restock(EntityRef merchant) {
      restocked.add(merchant);
      return true;
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
