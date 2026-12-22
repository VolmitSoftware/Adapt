package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeClouds;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Enchanting, third ability: Charmed Flask enchants brewed splash potions at the anvil. */
class CharmedFlaskTest {
  private static final double Z = 6.5D;
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private FakeClouds clouds;
  private CharmedFlask flask;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
    bench.platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    bench.platform.host().potion(Id.minecraft("harming"), EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0));
    clouds = FakeClouds.install();
  }

  @AfterEach
  void stop() {
    clouds.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "enchanting", AbilitySlot.THIRD, level);
    } else {
      bench.ability("brewing", "enchanting", AbilitySlot.THIRD, level);
      mutated = true;
    }
    flask = bench.handler("brewing", "enchanting", AbilitySlot.THIRD, CharmedFlask.class);
  }

  private static ItemRef book(String enchantment) {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), 1);
    return book;
  }

  private PrepareAnvilEvent anvil(ItemRef potion, ItemRef book) {
    return bench.adapt.post(new PrepareAnvilEvent(bench.player, InventoryKind.ANVIL, List.of(potion, book), null, "", 0));
  }

  private ItemRef charmed(Potions.Type type, String potion, String enchantment) {
    ItemRef result = anvil(BrewTestKit.brewed(bench.player, type, potion), book(enchantment)).result();
    assertThat(result).isNotNull();
    return result;
  }

  private Loc at(double x) {
    return new Loc(bench.world, x, SignatureBench.Y, Z);
  }

  private PotionSplashEvent splash(ItemRef potion, LivingRef... hit) {
    return BrewTestKit.splash(bench, potion, at(0.5D), hit);
  }

  private FakeLiving pig(double x) {
    return bench.world.add(new FakeLiving(Id.minecraft("pig"), at(x)));
  }

  @Test
  void theAnvilAcceptsAFlameBookOnABrewedSplashAtLevelOne() {
    learn(1);

    PrepareAnvilEvent e = anvil(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), book("flame"));

    assertThat(CharmedFlask.charms(e.result())).containsExactly(CharmedFlask.Charm.FLAME);
    assertThat(e.repairCost()).isBetween(1, 5);
    assertThat(e.result().hasGlint()).isTrue();
    assertThat(e.result().amount()).isEqualTo(1);
  }

  @Test
  void multishotIsRefusedBelowLevelThree() {
    learn(2);
    assertThat(anvil(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), book("multishot")).result()).isNull();

    learn(3);
    PrepareAnvilEvent e = anvil(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), book("multishot"));
    assertThat(CharmedFlask.charms(e.result())).containsExactly(CharmedFlask.Charm.MULTISHOT);
    assertThat(e.repairCost()).isGreaterThan(5);
  }

  @Test
  void anUnstampedPotionIsRefused() {
    learn(3);

    PrepareAnvilEvent e = anvil(Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")), book("flame"));

    assertThat(e.result()).isNull();
  }

  @Test
  void theBookIsSpentOnOneBottleAndAStackIsRefused() {
    learn(1);
    ItemRef stack = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
    stack.setAmount(3);

    assertThat(anvil(stack, book("flame")).result()).isNull();
    assertThat(anvil(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), FakeItem.of("book")).result()).isNull();
  }

  @Test
  void onlyTheTopLevelTakesASecondCharm() {
    learn(2);
    ItemRef once = charmed(Potions.Type.SPLASH, "poison", "flame");
    assertThat(anvil(once, book("punch")).result()).isNull();

    learn(3);
    assertThat(CharmedFlask.charms(anvil(once, book("punch")).result()))
        .containsExactly(CharmedFlask.Charm.FLAME, CharmedFlask.Charm.PUNCH);
  }

  @Test
  void powerRaisesHealing() {
    learn(2);
    ItemRef potion = charmed(Potions.Type.SPLASH, "healing", "power");
    FakeLiving pig = pig(1D);
    pig.setHealth(5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.CHARMED_FLASK);

    splash(potion, pig);

    assertThat(pig.health()).isCloseTo(9D, within(EPS));
    assertThat(cues).hasSize(1);
  }

  @Test
  void powerNeverRaisesHarming() {
    learn(2);
    List<EffectInstance> raised = flask.raised(List.of(EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0),
        EffectInstance.of(BrewTestKit.POISON, 900, 0)));

    assertThat(raised.get(0).amplifier()).isZero();
    assertThat(raised.get(1).amplifier()).isEqualTo(1);
    ItemRef harming = charmed(Potions.Type.SPLASH, "harming", "power");
    FakeLiving zombie = MutationKit.zombie(bench.world, 1D, SignatureBench.Y, Z);
    double before = zombie.health();
    splash(harming, zombie);
    assertThat(zombie.health()).isCloseTo(before, within(EPS));
  }

  @Test
  void powerStopsAtLevelThree() {
    learn(2);

    List<EffectInstance> raised = flask.raised(List.of(EffectInstance.of(BrewTestKit.POISON, 900, 2)));

    assertThat(raised.getFirst().amplifier()).isEqualTo(2);
  }

  @Test
  void multishotBreaksIntoThreeBurstsAtSeventyPercent() {
    learn(3);
    ItemRef potion = charmed(Potions.Type.SPLASH, "harming", "multishot");
    FakeLiving centre = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, Z);
    FakeLiving side = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, Z);
    FakeLiving far = MutationKit.zombie(bench.world, 12.5D, SignatureBench.Y, Z);
    double full = centre.health();

    PotionSplashEvent e = splash(potion, centre);

    assertThat(e.isCancelled()).isTrue();
    assertThat(full - centre.health()).isCloseTo(6D * 0.7D, within(EPS));
    assertThat(full - side.health()).isCloseTo(6D * 0.7D, within(EPS));
    assertThat(far.health()).isCloseTo(full, within(EPS));
  }

  @Test
  void flameSetsReachedCreaturesAlightButNotTheThrower() {
    learn(1);
    ItemRef potion = charmed(Potions.Type.SPLASH, "poison", "flame");
    FakeLiving zombie = MutationKit.zombie(bench.world, 1D, SignatureBench.Y, Z);

    splash(potion, zombie, bench.player);

    assertThat(zombie.fireTicks()).isEqualTo(80);
    assertThat(bench.player.fireTicks()).isZero();
  }

  @Test
  void aCharmedBottleThrownBySomeoneElseIsPlain() {
    learn(1);
    ItemRef potion = charmed(Potions.Type.SPLASH, "poison", "flame");
    FakeLiving zombie = MutationKit.zombie(bench.world, 1D, SignatureBench.Y, Z);
    FakeProjectile thrown = new FakeProjectile(potion.type(), at(0.5D));
    thrown.setShooter(new FakePlayer("Other", at(2D)));
    thrown.setItem(potion);

    bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), Map.of(zombie, 1D)));

    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void infinityKeepsTheCloudFromShrinkingAndDoublesItsLife() {
    learn(2);
    ItemRef potion = charmed(Potions.Type.LINGERING, "regeneration", "infinity");
    FakeProjectile thrown = new FakeProjectile(potion.type(), at(0.5D));
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    FakeEntity cloud = bench.world.add(new FakeEntity(FakeClouds.CLOUD, at(0.5D)));
    clouds.setRadiusPerTick(cloud, -0.005D);

    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));

    assertThat(clouds.radiusPerTick(cloud)).isZero();
    assertThat(clouds.durationTicks(cloud)).isEqualTo(1200);
  }

  @Test
  void infinityIsRefusedOnASplashPotion() {
    learn(3);

    assertThat(anvil(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "regeneration"), book("infinity")).result())
        .isNull();
  }
}
