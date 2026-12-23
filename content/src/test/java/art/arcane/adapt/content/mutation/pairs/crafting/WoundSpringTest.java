package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Agility, third ability: Wound Spring gives an extra dash, one iron nugget each, once charges run out. */
class WoundSpringTest {
  private static final Id NUGGET = Id.minecraft("iron_nugget");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        craft.bench.world.set(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSpringFiresOnceTheLastChargeIsSpentAndBurnsANugget() {
    learn(1);
    nuggets(5);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.WOUND_SPRING);

    takeOff();
    assertThat(dash()).isGreaterThan(0D);
    assertThat(craft.bench.count(NUGGET)).isEqualTo(5);
    assertThat(dash()).isGreaterThan(0D);
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
    assertThat(dash()).isGreaterThan(0D);

    assertThat(dash()).isZero();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
    assertThat(cues).hasSize(1);
    Vec3 behind = new Vec3(0.5D, Y + 1.9D, 0D);
    assertThat(cues.getFirst().args().vector("contact", Vec3.ZERO).distance(behind)).isLessThan(1.0E-6D);
  }

  @Test
  void theTopLevelWindsThreeSpringsAndNoMore() {
    learn(3);
    nuggets(10);

    takeOff();
    int dashes = 0;
    while (dash() > 0D && dashes < 10) {
      dashes++;
    }

    assertThat(dashes).isEqualTo(charges() + 3);
    assertThat(craft.bench.count(NUGGET)).isEqualTo(7);
  }

  @Test
  void noNuggetMeansNoSpring() {
    learn(3);

    takeOff();
    int dashes = 0;
    while (dash() > 0D && dashes < 10) {
      dashes++;
    }

    assertThat(dashes).isEqualTo(charges());
  }

  @Test
  void aSpringThrowsAtTheLevelsShareOfTheDash() {
    learn(1);
    nuggets(5);

    takeOff();
    double full = dash();
    dash();
    double sprung = dash();

    assertThat(sprung / full).isCloseTo(0.7D, within(1.0E-6D));
  }

  @Test
  void theTopLevelSpringThrowsAtFullStrength() {
    learn(3);
    nuggets(5);

    takeOff();
    double full = dash();
    dash();
    double sprung = dash();

    assertThat(sprung / full).isCloseTo(1.0D, within(1.0E-6D));
  }

  @Test
  void landingOnStoneAfterFourTicksWindsTheSpringsBack() {
    learn(1);
    nuggets(5);

    takeOff();
    dash();
    dash();
    dash();
    airborne(5);
    land(new Loc(craft.bench.world, 0.5D, Y, 0.5D, 180F, 0F));

    takeOff();
    dash();
    dash();
    assertThat(dash()).isGreaterThan(0D);
    assertThat(craft.bench.count(NUGGET)).isEqualTo(3);
  }

  @Test
  void aTouchOfGroundUnderFourTicksWindsNothingBack() {
    learn(1);
    nuggets(5);

    takeOff();
    dash();
    dash();
    dash();
    land(new Loc(craft.bench.world, 0.5D, Y, 0.5D, 180F, 0F));

    takeOff();
    dash();
    dash();
    assertThat(dash()).isZero();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
  }

  @Test
  void aSpringWoundButNotUsedGivesItsNuggetBackOnLanding() {
    learn(1);
    nuggets(5);

    takeOff();
    dash();
    dash();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
    land(new Loc(craft.bench.world, 0.5D, Y, 0.5D, 180F, 0F));

    assertThat(craft.bench.count(NUGGET)).isEqualTo(5);
  }

  @Test
  void landingOnACatwalkBlockWindsNothingBack() {
    learn(1);
    craft.bench.kit.learn("crafting", "agility", AbilitySlot.SECOND, 1);
    nuggets(5);
    ItemRef boots = FakeItem.tool("iron_boots", 195);
    Forging.stamp(boots, craft.bench.player);
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
    for (int x = -2; x <= 2; x++) {
      for (int z = -40; z <= -3; z++) {
        craft.bench.world.set(x, Y - 30, z, "stone");
      }
      craft.bench.world.set(x, Y - 1, -1, "air");
      craft.bench.world.set(x, Y - 1, -2, "air");
    }

    takeOff(new Loc(craft.bench.world, 0.5D, Y + 1D, -1.5D, 180F, 0F));
    dash();
    assertThat(craft.bench.world.blockAt(0, Y, -2).type()).isEqualTo(Id.minecraft("oak_planks"));
    dash();
    dash();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
    airborne(5);
    land(new Loc(craft.bench.world, 0.5D, Y + 1D, -1.5D, 180F, 0F));

    takeOff(new Loc(craft.bench.world, 0.5D, Y + 2D, -1.5D, 180F, 0F));
    craft.bench.advance(1);
    assertThat(dash()).isZero();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(4);
  }

  @Test
  void theStatsAreTheSpringsAndTheirStrength() {
    WoundSpring spring = learn(1);
    StatLines stats = new StatLines();

    spring.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(2);
  }

  private WoundSpring learn(int level) {
    WoundSpring spring = craft.ability(AbilitySlot.THIRD, level, WoundSpring.class);
    craft.learn("agility", "agility/air_dash", 3, AgilityAirDash.class);
    return spring;
  }

  private void nuggets(int amount) {
    ItemRef stack = FakeItem.of("iron_nugget");
    stack.setAmount(amount);
    craft.bench.player.inventory().setItem(9, stack);
  }

  /** Skyrunner's mid-air charges at the level the bench learns. */
  private int charges() {
    return 2;
  }

  private void takeOff() {
    takeOff(new Loc(craft.bench.world, 0.5D, Y + 1D, -0.5D, 180F, 0F));
  }

  /** A sprint jump from the ground to {@code air}. */
  private void takeOff(Loc air) {
    craft.bench.player.setSprinting(true);
    craft.bench.player.setOnGround(true);
    move(craft.bench.player.location());
    craft.bench.player.setOnGround(false);
    move(air);
  }

  /** The Air Dash input in the air; returns the horizontal speed it threw the player at, 0 when nothing fired. */
  private double dash() {
    craft.bench.player.setVelocity(Vec3.ZERO);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    craft.bench.advance(1);
    return craft.bench.player.velocity().withY(0D).length();
  }

  private void airborne(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      move(craft.bench.player.location());
      craft.bench.advance(1);
    }
  }

  private void land(Loc at) {
    craft.bench.player.setOnGround(true);
    move(at);
    craft.bench.advance(1);
  }

  private void move(Loc to) {
    Loc from = craft.bench.player.location();
    craft.bench.player.moveTo(to);
    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, from, to));
  }
}
