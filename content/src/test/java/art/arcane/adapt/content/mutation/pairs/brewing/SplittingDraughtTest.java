package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Axes, first ability: Splitting Draught makes Cleave hit its wider arc for a full share and add Sunder. */
class SplittingDraughtTest {
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  /** A mutated Axes line cleaves through Sundering Cleave at level 1: 55 degrees half arc, 60 percent share. */
  private void learn(int draught) {
    bench.ability("brewing", "axes", AbilitySlot.FIRST, draught);
    bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private void drink(ItemRef potion) {
    BrewTestKit.drink(bench, potion);
    for (EffectInstance effect : Brews.effects(potion)) {
      bench.player.addEffect(effect);
    }
    bench.advance(1);
  }

  private void brewedStrength() {
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "strength"));
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return zombie;
  }

  /** A zombie {@code distance} blocks from the player, {@code degrees} off the facing. */
  private FakeLiving zombieAt(double degrees, double distance) {
    double radians = Math.toRadians(degrees);
    return zombie(0.5D + Math.sin(radians) * distance, 0.5D + Math.cos(radians) * distance);
  }

  private void swing(FakeLiving primary) {
    bench.kit.hit(bench.player, primary, HIT, false);
    bench.advance(4);
  }

  @Test
  void secondaryTargetsTakeTheLevelShareOfTheHit() {
    learn(2);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);

    swing(primary);

    assertThat(beside.damageTaken()).isCloseTo(HIT * 0.8D, within(1.0E-9D));
  }

  @Test
  void aTopLevelDraughtGivesTheWholeBlowToEveryTarget() {
    learn(3);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving left = zombieAt(-12D, 2D);
    FakeLiving right = zombieAt(12D, 2D);

    swing(primary);

    assertThat(left.damageTaken()).isCloseTo(HIT, within(1.0E-9D));
    assertThat(right.damageTaken()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void aFirstLevelDraughtNeverGivesLessThanCleavesOwnShare() {
    learn(1);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);

    swing(primary);

    assertThat(beside.damageTaken()).isCloseTo(HIT * 0.6D, within(1.0E-9D));
  }

  @Test
  void theArcIsWiderByTheLevelShareAndNoWiderThanThat() {
    learn(1);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving inside = zombieAt(62D, 2D);
    FakeLiving outside = zombieAt(76D, 2D);

    swing(primary);

    assertThat(inside.damageTaken()).isGreaterThan(0D);
    assertThat(outside.damageTaken()).isZero();
  }

  @Test
  void aTopLevelArcIsHalfAgainAsWide() {
    learn(3);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving wide = zombieAt(80D, 2D);

    swing(primary);

    assertThat(wide.damageTaken()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void aBrewedHasteWorksToo() {
    learn(2);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.HASTE, 3600, 0)));
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);

    swing(primary);

    assertThat(beside.damageTaken()).isCloseTo(HIT * 0.8D, within(1.0E-9D));
  }

  @Test
  void aPlayerInTheArcTakesAtMostTheCap() {
    learn(3);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakePlayer rival = bench.platform.player("Rival", 0.5D + Math.sin(Math.toRadians(10D)) * 2D, SignatureBench.Y,
        0.5D + Math.cos(Math.toRadians(10D)) * 2D);

    swing(primary);

    assertThat(rival.damageTaken()).isCloseTo(HIT * 0.6D, within(1.0E-9D));
  }

  @Test
  void everyCreatureTheArcHitsGainsTheExtraSunderStacks() {
    learn(1);
    brewedStrength();
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);

    swing(primary);

    assertThat(AxesKit.sunderStacks(bench.player, beside)).isEqualTo(2);
  }

  @Test
  void aStrengthPotionYouDidNotBrewDoesNothing() {
    learn(3);
    drink(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("strength")));
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);
    FakeLiving wide = zombieAt(70D, 2D);

    swing(primary);

    assertThat(beside.damageTaken()).isCloseTo(HIT * 0.6D, within(1.0E-9D));
    assertThat(wide.damageTaken()).isZero();
    assertThat(AxesKit.sunderStacks(bench.player, beside)).isEqualTo(1);
  }

  @Test
  void anotherBrewedPotionDoesNothing() {
    learn(3);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving beside = zombieAt(10D, 2D);

    swing(primary);

    assertThat(beside.damageTaken()).isCloseTo(HIT * 0.6D, within(1.0E-9D));
  }

  @Test
  void aSwordSwingIsLeftAlone() {
    learn(3);
    brewedStrength();
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving primary = zombieAt(0D, 2D);
    FakeLiving wide = zombieAt(70D, 2D);

    swing(primary);

    assertThat(wide.damageTaken()).isZero();
  }

  @Test
  void aSwingSpeaksOnceNoMatterHowManyTargets() {
    learn(1);
    brewedStrength();
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.SPLITTING_DRAUGHT);
    FakeLiving primary = zombieAt(0D, 2D);
    zombieAt(10D, 2D);
    zombieAt(-10D, 2D);

    swing(primary);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("half", 0D)).isGreaterThan(55D);
  }
}
