package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Excavation, first ability: a shovel you crafted digs stone like a pickaxe of its tier. */
class StonebiterTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
    craft.bench.world.drops(Id.minecraft("stone"), List.of(new FakeItem(COBBLESTONE, 1)));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  private Stonebiter learn(int level) {
    return craft.ability(AbilitySlot.FIRST, level, Stonebiter.class);
  }

  private ItemRef marked() {
    FakeItem shovel = FakeItem.tool("iron_shovel", 250);
    Forging.stamp(shovel, craft.bench.player);
    craft.bench.player.holding(shovel);
    return shovel;
  }

  private AttributeMod speed(Stonebiter ability) {
    return craft.bench.player.modifier(Attributes.BLOCK_BREAK_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "stonebiter"));
  }

  private void startDigging(String type) {
    BlockRef block = craft.bench.world.set(0, 61, 3, type).blockAt(0, 61, 3);
    craft.bench.adapt.post(new BlockDamageEvent(craft.bench.player, block, craft.bench.player.inventory().mainHand(),
        false));
  }

  private int digStone() {
    int before = craft.bench.count(COBBLESTONE);
    BlockRef block = craft.bench.world.set(0, 61, 3, "stone").blockAt(0, 61, 3);
    craft.bench.platform.protection().attemptBreak(craft.bench.player, block);
    craft.bench.advance(2);
    return craft.bench.count(COBBLESTONE) - before;
  }

  @Test
  void anUnmarkedShovelStaysVanilla() {
    Stonebiter ability = learn(3);
    craft.bench.player.holding(FakeItem.tool("iron_shovel", 250));

    startDigging("stone");

    assertThat(speed(ability)).isNull();
    assertThat(digStone()).as("only the game's own drop").isEqualTo(1);
  }

  @Test
  void atLevelOneAMarkedShovelDigsStoneAtIronPickaxeSpeedWithItsDrop() {
    Stonebiter ability = learn(1);
    marked();

    startDigging("stone");

    assertThat(speed(ability)).isNotNull();
    assertThat(speed(ability).amount()).isCloseTo((6D * 100D / 30D) - 1D, within(1.0E-6D));
    assertThat(digStone()).as("the game's drop and the pickaxe drop").isEqualTo(2);
  }

  @Test
  void deepslateJoinsAtLevelTwo() {
    Stonebiter ability = learn(1);
    marked();
    startDigging("deepslate");
    assertThat(speed(ability)).isNull();

    craft.bench.kit.learn("crafting", "excavation", AbilitySlot.FIRST, 2);
    startDigging("deepslate");

    assertThat(speed(ability)).isNotNull();
  }

  @Test
  void theSpeedEndsWhenTheShovelTurnsToDirt() {
    Stonebiter ability = learn(1);
    marked();
    startDigging("stone");

    startDigging("dirt");

    assertThat(speed(ability)).isNull();
  }

  @Test
  void landshapersFaceTakesStoneButNeverOresOrPlacedStone() {
    learn(1);
    craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    marked();
    craft.bench.world.set(1, 61, 3, "stone");
    craft.bench.world.set(-1, 61, 3, "iron_ore");
    craft.bench.world.set(0, 60, 3, "stone");
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(craft.bench.world.set(0, 62, 3, "stone").blockAt(0, 62, 3), craft.bench.player);
      craft.bench.platform.protection().attemptBreak(craft.bench.player, craft.bench.world.set(0, 61, 3, "dirt")
          .blockAt(0, 61, 3));
      craft.bench.advance(10);
    } finally {
      marks.uninstall();
    }

    assertThat(craft.bench.world.blockAt(1, 61, 3).isAir()).as("natural stone carved").isTrue();
    assertThat(craft.bench.world.blockAt(0, 60, 3).isAir()).as("natural stone carved").isTrue();
    assertThat(craft.bench.world.blockAt(-1, 61, 3).type().path()).isEqualTo("iron_ore");
    assertThat(craft.bench.world.blockAt(0, 62, 3).type().path()).isEqualTo("stone");
  }

  /**
   * The bench has no tool tags, so it pays its shovel's stone digs as if the shovel served stone; the ability must add
   * nothing to what the mutated player is paid without it.
   */
  @Test
  void stoneDugThisWayPaysNoMoreExcavationXpThanWithoutTheAbility() {
    learn(3);
    marked();
    double with = excavationXp();
    craft.close();
    craft = new CraftingBench(data.resolve("plain"), SkillExcavation.class, "excavation");
    craft.bench.world.drops(Id.minecraft("stone"), List.of(new FakeItem(COBBLESTONE, 1)));
    craft.mutateOnly();
    marked();

    assertThat(with).isCloseTo(excavationXp(), within(1.0E-6D));
  }

  private double excavationXp() {
    double before = craft.bench.profile.getData().getSkillLine("excavation").getXp();
    digStone();
    craft.bench.profile.getData().getSkillLine("excavation").flushXpPool(null);
    return craft.bench.profile.getData().getSkillLine("excavation").getXp() - before;
  }

  @Test
  void aBreakAnotherPluginCancelledDropsNothing() {
    learn(3);
    marked();
    BlockRef block = craft.bench.world.set(0, 61, 3, "stone").blockAt(0, 61, 3);
    BlockBreakEvent refused = new BlockBreakEvent(craft.bench.player, block, true, 0);
    refused.setCancelled(true);

    craft.bench.adapt.post(refused);
    craft.bench.world.set(0, 61, 3, "air");
    craft.bench.advance(2);

    assertThat(craft.bench.count(COBBLESTONE)).isZero();
  }

  @Test
  void theSneakShaftSinksThroughStoneOnlyAtLevelThree() {
    assertThat(shaftThroughStone(1)).isFalse();
  }

  @Test
  void atLevelThreeTheSneakShaftSinksThroughStoneAndPaysItsDrops() {
    assertThat(shaftThroughStone(3)).isTrue();
    assertThat(craft.bench.count(COBBLESTONE)).isPositive();
  }

  private boolean shaftThroughStone(int level) {
    learn(level);
    Adaptation<?> landshaper = craft.learn("excavation", "excavation/tunneler", 1, ExcavationTunneler.class);
    configure(craft.bench.registry.getAdaptation(Id.adapt("excavation/upgrade/landshaper")), "durabilityCostPerBlock", 0);
    configure(craft.bench.registry.getAdaptation(Id.adapt("excavation/upgrade/landshaper")), "shaftCooldownMillis", 0D);
    assertThat(landshaper).isNotNull();
    marked();
    for (int y = 50; y <= 59; y++) {
      craft.bench.world.set(0, y, 0, "stone");
    }
    craft.bench.player.setSneaking(true);
    craft.bench.platform.protection().attemptBreak(craft.bench.player, craft.bench.world.set(0, 60, 0, "dirt")
        .blockAt(0, 60, 0));
    craft.bench.advance(60);
    return craft.bench.world.blockAt(0, 59, 0).isAir();
  }

  private static void configure(Adaptation<?> adaptation, String field, Object value) {
    try {
      Object config = adaptation.getConfig();
      Class<?> type = config.getClass();
      while (type != null) {
        try {
          Field found = type.getDeclaredField(field);
          found.setAccessible(true);
          found.set(config, value);
          return;
        } catch (NoSuchFieldException missing) {
          type = type.getSuperclass();
        }
      }
      throw new AssertionError("No config field " + field);
    } catch (IllegalAccessException error) {
      throw new AssertionError(error);
    }
  }
}
