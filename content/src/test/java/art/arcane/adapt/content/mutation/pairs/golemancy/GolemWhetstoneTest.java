package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GolemWhetstoneTest extends GolemAbilityTest {
  private static final DataKey<Long> SHARP_UNTIL = DataKey.adapt("golem-whetstone", DataCodecs.LONG);

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSwords.class;
  }

  @Override
  String partner() {
    return "swords";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aCopperGolemAtAGrindstoneSharpensTheSwordInYourHandWithNoHomeChest() {
    learn(1);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_sword"));

    whetstone.pulse(bench.player);
    FakeLiving zombie = mob("zombie", 1.5D, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void withoutAGrindstoneNothingIsSharpened() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    bench.player.holding(FakeItem.of("iron_sword"));

    whetstone.pulse(bench.player);
    FakeLiving zombie = mob("zombie", 1.5D, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void anOwnerSixBlocksFromTheGolemGetsNothing() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 6.5D, 0.5D);
    bench.world.set(7, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_sword"));

    whetstone.pulse(bench.player);

    assertThat(bench.player.inventory().mainHand().data().get(SHARP_UNTIL)).isNull();
  }

  @Test
  void anIronGolemAtTheGrindstoneDoesNotSharpen() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_sword"));

    whetstone.pulse(bench.player);

    assertThat(bench.player.inventory().mainHand().data().get(SHARP_UNTIL)).isNull();
  }

  @Test
  void holdingAnAxeSpendsNothingAndTheSwordIsSharpenedAfter() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_axe"));

    whetstone.pulse(bench.player);
    ItemRef axe = bench.player.inventory().mainHand();
    bench.player.holding(FakeItem.of("iron_sword"));
    whetstone.pulse(bench.player);

    assertThat(axe.data().get(SHARP_UNTIL)).isNull();
    assertThat(bench.player.inventory().mainHand().data().get(SHARP_UNTIL)).isNotNull();
  }

  @Test
  void aSharpSwordIsNotRestampedAndSpendsNoGolem() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 1.5D);
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_sword"));
    whetstone.pulse(bench.player);
    ItemRef sharp = bench.player.inventory().mainHand();
    Long until = sharp.data().get(SHARP_UNTIL);

    whetstone.pulse(bench.player);
    Long after = bench.player.inventory().mainHand().data().get(SHARP_UNTIL);
    bench.player.holding(FakeItem.of("diamond_sword"));
    whetstone.pulse(bench.player);

    assertThat(until).isNotNull();
    assertThat(after).isEqualTo(until);
    assertThat(bench.player.inventory().mainHand().data().get(SHARP_UNTIL)).as("the second golem was not spent").isNotNull();
  }

  @Test
  void eachGolemSharpensOneSwordPerWait() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");
    bench.player.holding(FakeItem.of("iron_sword"));
    whetstone.pulse(bench.player);

    bench.player.holding(FakeItem.of("diamond_sword"));
    whetstone.pulse(bench.player);

    assertThat(bench.player.inventory().mainHand().data().get(SHARP_UNTIL)).isNull();
  }

  @Test
  void aSwordInTheHomeChestIsNoLongerTouched() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 5, 1);
    chest.setItem(0, FakeItem.of("iron_sword"));
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");

    whetstone.pulse(bench.player);

    assertThat(chest.item(0).data().get(SHARP_UNTIL)).isNull();
  }
}
