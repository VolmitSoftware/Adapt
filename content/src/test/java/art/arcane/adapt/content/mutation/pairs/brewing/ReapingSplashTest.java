package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Herbalism, third ability: Reaping Splash harvests and replants the ripe crops a Harming brew bursts over. */
class ReapingSplashTest {
  private static final int Y = SignatureBench.Y;
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
    bench.platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    bench.world.drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(SEEDS, 2)));
    bench.player.holding(FakeItem.empty());
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "herbalism", AbilitySlot.THIRD, level);
  }

  private BlockRef crop(int x, int z, int age) {
    return crop(x, Y, z, age);
  }

  private BlockRef crop(int x, int y, int z, int age) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
    return bench.world.blockAt(x, y, z);
  }

  private ItemRef harming() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0));
  }

  private void splashAt(BlockRef block) {
    BrewTestKit.splash(bench, harming(), block.center());
  }

  private int pocketed() {
    int total = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(WHEAT)) {
        total += item.amount();
      }
    }
    return total;
  }

  private double xp() {
    double total = 0D;
    for (String skill : List.of("herbalism", "brewing")) {
      total += bench.profile.getData().getSkillLine(skill).getXp() + bench.profile.getData().getSkillLine(skill).getPooledXp();
    }
    return total;
  }

  @Test
  void aHarmingSplashReapsEveryRipeCropInReachAndReplantsIt() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);
    BlockRef beside = crop(5, 3, 7);

    splashAt(centre);
    bench.advance(2);

    assertThat(centre.state().age()).isZero();
    assertThat(beside.state().age()).isZero();
    assertThat(centre.type()).isEqualTo(WHEAT);
  }

  @Test
  void theHarvestGoesStraightToTheInventory() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);
    crop(4, 3, 7);

    splashAt(centre);
    bench.advance(2);

    assertThat(pocketed()).isEqualTo(2);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void onlyRipeCropsAreReaped() {
    learn(3);
    BlockRef ripe = crop(3, 3, 7);
    BlockRef young = crop(4, 3, 4);

    splashAt(ripe);
    bench.advance(2);

    assertThat(ripe.state().age()).isZero();
    assertThat(young.state().age()).isEqualTo(4);
  }

  @Test
  void aLevelChangeWidensTheReachAndTheLayers() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);
    BlockRef far = crop(3, 10, 7);
    BlockRef high = crop(3, Y + 2, 3, 7);
    splashAt(centre);
    bench.advance(2);
    assertThat(far.state().age()).isEqualTo(7);

    centre.setState(centre.state().with("age", "7"), false);
    bench.kit.learn("brewing", "herbalism", AbilitySlot.THIRD, 3);
    bench.advance(40);
    splashAt(centre);
    bench.advance(2);

    assertThat(far.state().age()).isZero();
    assertThat(high.state().age()).isZero();
  }

  @Test
  void aCropThatReplantsFromItsOwnSeedsKeepsOneSeedBack() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);

    splashAt(centre);
    bench.advance(2);

    assertThat(bench.count(SEEDS)).isEqualTo(1);
    assertThat(centre.state().age()).isZero();
  }

  @Test
  void anAdaptGrownCropPaysLessXpThanANaturalOneButIsStillReaped() {
    learn(1);
    BlockRef natural = crop(3, 3, 7);
    double before = xp();
    splashAt(natural);
    bench.advance(2);
    double naturalPay = xp() - before;

    BlockRef grown = crop(3, 3, 7);
    XpProvenance.recordBonemeal(grown);
    before = xp();
    splashAt(grown);
    bench.advance(2);
    double grownPay = xp() - before;

    assertThat(grown.state().age()).isZero();
    assertThat(naturalPay).isGreaterThan(grownPay);
  }

  @Test
  void claimedCropsAreUntouched() {
    learn(1);
    Protector claim = new Claim(5D);
    AdaptApi.protection().register(claim);
    try {
      BlockRef mine = crop(3, 3, 7);
      BlockRef claimed = crop(7, 3, 7);

      splashAt(mine);
      bench.advance(2);

      assertThat(mine.state().age()).isZero();
      assertThat(claimed.state().age()).isEqualTo(7);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aSplashSomeoneElseBrewedReapsNothing() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);
    PlayerRef other = bench.platform.player("OtherBrewer", 6.5D, Y, 6.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(other, Potions.Type.SPLASH, EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0)),
        centre.center());
    bench.advance(2);

    assertThat(centre.state().age()).isEqualTo(7);
  }

  @Test
  void aHealingSplashReapsNothing() {
    learn(3);
    BlockRef centre = crop(3, 3, 7);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"), centre.center());
    bench.advance(2);

    assertThat(centre.state().age()).isEqualTo(7);
  }

  @Test
  void creaturesInTheBurstStillTakeTheHarming() {
    learn(1);
    BlockRef centre = crop(3, 3, 7);
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), centre.center()));

    BrewTestKit.splash(bench, harming(), centre.center(), zombie);
    bench.advance(2);

    assertThat(centre.state().age()).isZero();
  }

  @Test
  void theSweepCueCarriesTheRadius() {
    learn(2);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.REAPING_SPLASH);
    BlockRef centre = crop(3, 3, 7);

    splashAt(centre);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("radius", 0D)).isCloseTo(6D, within(1.0E-9D));
  }

  /** Refuses breaking and placing east of a line. */
  private record Claim(double x) implements Protector {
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
      return (check != ProtectionCheck.BLOCK_BREAK && check != ProtectionCheck.BLOCK_PLACE) || location == null || location.x() <= x;
    }
  }
}
