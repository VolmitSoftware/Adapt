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
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Herbalism, second ability: Tonic Rain ripens crops under a Healing or Regeneration brew. */
class TonicRainTest {
  private static final int Y = SignatureBench.Y;
  private static final int TEN_MINUTES = 12_000;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, level);
  }

  private BlockRef crop(int x, int z) {
    return crop("wheat", x, Y, z, 1);
  }

  private BlockRef crop(String type, int x, int y, int z, int age) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type).with("age", Integer.toString(age)));
    return bench.world.blockAt(x, y, z);
  }

  private void splashAt(BlockRef block, String potion) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, potion), block.center());
  }

  @Test
  void aHealingSplashGrowsTheWheatInReachTwoStagesAtLevelOne() {
    learn(1);
    BlockRef near = crop(3, 3);
    BlockRef far = crop(3, 8);

    splashAt(near, "healing");
    bench.advance(2);

    assertThat(near.state().age()).isEqualTo(3);
    assertThat(far.state().age()).isEqualTo(1);
  }

  @Test
  void theTopLevelReachesFurtherAndGrowsFourStages() {
    learn(3);
    BlockRef centre = crop(3, 3);
    BlockRef far = crop(3, 8);

    splashAt(centre, "regeneration");
    bench.advance(2);

    assertThat(centre.state().age()).isEqualTo(5);
    assertThat(far.state().age()).isEqualTo(5);
  }

  @Test
  void cropsGrowOverThreeLayersAndNoMore() {
    learn(1);
    BlockRef centre = crop(3, 3);
    BlockRef above = crop("wheat", 3, Y + 1, 3, 1);
    BlockRef twoAbove = crop("wheat", 3, Y + 2, 3, 1);

    splashAt(centre, "healing");
    bench.advance(2);

    assertThat(above.state().age()).isEqualTo(3);
    assertThat(twoAbove.state().age()).isEqualTo(1);
  }

  @Test
  void netherWartAndCocoaGrowToo() {
    learn(1);
    BlockRef centre = crop(3, 3);
    BlockRef wart = crop("nether_wart", 4, Y, 3, 0);
    BlockRef cocoa = crop("cocoa", 2, Y, 3, 0);

    splashAt(centre, "healing");
    bench.advance(2);

    assertThat(wart.state().age()).isEqualTo(2);
    assertThat(cocoa.state().age()).isEqualTo(2);
  }

  @Test
  void aRipeCropIsLeftAloneAndCostsNoCooldown() {
    learn(1);
    BlockRef ripe = crop("wheat", 3, Y, 3, 7);
    splashAt(ripe, "healing");
    BlockRef young = crop(4, 4);

    splashAt(young, "healing");
    bench.advance(2);

    assertThat(ripe.state().age()).isEqualTo(7);
    assertThat(young.state().age()).isEqualTo(3);
  }

  @Test
  void aPoisonSplashGrowsNothing() {
    learn(3);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, "poison");
    bench.advance(2);

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  @Test
  void theSameHealingSplashFromAnotherBrewerDoesNotGrowCrops() {
    learn(3);
    BlockRef wheat = crop(3, 3);
    PlayerRef other = bench.platform.player("OtherBrewer", 6.5D, Y, 6.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(other, Potions.Type.SPLASH, "healing"), wheat.center());
    bench.advance(2);

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  @Test
  void aCancelledHealingSplashDoesNotGrowCrops() {
    learn(3);
    BlockRef wheat = crop(3, 3);
    bench.adapt.bus().register(this, PotionSplashEvent.class, EventPriority.HIGHEST, event -> event.setCancelled(true));

    splashAt(wheat, "healing");
    bench.advance(2);

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  @Test
  void aCooldownBlocksASecondThrow() {
    learn(1);
    TonicRain rain = bench.handler("brewing", "herbalism", AbilitySlot.SECOND, TonicRain.class);
    BlockRef first = crop(3, 3);
    BlockRef second = crop(-3, -3);
    splashAt(first, "healing");
    assertThat(bench.ready(rain)).isFalse();
    assertThat(rain.cooldownMillis(1)).isEqualTo(30_000L);

    splashAt(second, "healing");
    bench.advance(2);
    assertThat(second.state().age()).isEqualTo(1);

    readyAgain();
    splashAt(second, "healing");
    bench.advance(2);
    assertThat(second.state().age()).isEqualTo(3);
  }

  @Test
  void theSameSpotIsNotGrownAgainForTenMinutes() {
    learn(1);
    BlockRef wheat = crop(3, 3);
    splashAt(wheat, "healing");
    bench.advance(2);
    assertThat(wheat.state().age()).isEqualTo(3);

    readyAgain();
    bench.advance(TEN_MINUTES / 2);
    splashAt(wheat, "healing");
    bench.advance(2);
    assertThat(wheat.state().age()).isEqualTo(3);

    readyAgain();
    bench.advance(TEN_MINUTES / 2 + 10);
    splashAt(wheat, "healing");
    bench.advance(2);
    assertThat(wheat.state().age()).isEqualTo(5);
  }

  @Test
  void grownCropsAreStampedSoTheirHarvestPaysNoXp() {
    learn(1);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, "healing");
    bench.advance(2);

    assertThat(XpProvenance.isBonemealed(wheat)).isTrue();
  }

  @Test
  void claimedCropsAreSkipped() {
    learn(1);
    Protector claim = new Claim(5D);
    AdaptApi.protection().register(claim);
    try {
      BlockRef mine = crop(3, 3);
      BlockRef claimed = crop(7, 3);

      splashAt(mine, "healing");
      bench.advance(2);

      assertThat(mine.state().age()).isEqualTo(3);
      assertThat(claimed.state().age()).isEqualTo(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aLingeringCloudKeepsGrowingTheRowsOneStageEveryFourSecondsForItsLife() {
    learn(1);
    BlockRef wheat = crop(3, 3);
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "regeneration");
    FakeProjectile thrown = new FakeProjectile(potion.type(), wheat.center());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), wheat.center()));

    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    bench.advance(2);
    assertThat(wheat.state().age()).isEqualTo(3);

    bench.advance(80);
    assertThat(wheat.state().age()).isEqualTo(4);
    bench.advance(80);
    assertThat(wheat.state().age()).isEqualTo(5);

    bench.advance(700);
    assertThat(wheat.state().age()).isEqualTo(7);
    wheat.setState(wheat.state().with("age", "2"), false);
    bench.advance(200);
    assertThat(wheat.state().age()).isEqualTo(2);
  }

  @Test
  void theWaveCueCarriesTheRadius() {
    learn(2);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GROWTH_PULSE);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, "healing");

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("radius", 0D)).isCloseTo(5D, within(1.0E-9D));
  }

  /** Clears the engine's cooldowns, as if the cooldown had run out. */
  private void readyAgain() {
    try {
      MutationEngine engine = bench.registry.getMutationEngine();
      Field field = MutationEngine.class.getDeclaredField("readyAt");
      field.setAccessible(true);
      ((Map<?, ?>) field.get(engine)).clear();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Refuses building east of a line. */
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
      return (check != ProtectionCheck.BLOCK_PLACE && check != ProtectionCheck.INTERACT) || location == null || location.x() <= x;
    }
  }
}
