package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.engine.xp.MobOrigin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Brewing, second ability: Laced Steel coats a weapon with a harmful potion and spends it per hit. */
class LacedSteelTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBrewing.class, "brewing");
    craft.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    craft.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    craft.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    craft.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    craft.bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void craftingTheWeaponWithAHarmfulPotionCoatsItForThirtyTwoHits() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.LACED_STEEL);

    ItemRef coated = craft.take(CraftingBench.item("iron_sword"), LacedSteel.RECIPE, FakeItem.tool("iron_axe", 250),
        Potions.of("slowness", 1800));

    assertThat(coated.type()).isEqualTo(Id.minecraft("iron_axe"));
    assertThat(String.join("|", coated.lore())).contains("32");
    assertThat(cues).hasSize(1);
  }

  @Test
  void theCraftWorksWhenTheTableMatchedInfusedGearsRecipe() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    ItemRef shown = CraftingBench.item("chainmail_chestplate");

    CraftItemEvent taken = craft.craft(shown, Id.adapt("brewing-infused-gear-one"), FakeItem.tool("iron_axe", 250),
        Potions.of("poison", 1800));

    assertThat(taken.isCancelled()).isFalse();
    assertThat(taken.currentItem().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void eachHitGivesTheEffectsAtThirtyPercentOfTheLengthAndSpendsOneHit() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("slowness", 1800, 1));

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    EffectInstance slow = zombie.effect(SLOWNESS);
    assertThat(slow.durationTicks()).isEqualTo(540);
    assertThat(slow.amplifier()).isEqualTo(1);
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore())).contains("31");
  }

  @Test
  void theTopLevelLastsSixtyFourHitsAtHalfTheLength() {
    craft.ability(AbilitySlot.SECOND, 3, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("slowness", 1800, 0));

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(900);
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore())).contains("63");
  }

  @Test
  void aSecondHitRefreshesTheEffectInsteadOfStackingItsLevel() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("slowness", 1800, 1));

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);
    zombie.setEffectDuration(SLOWNESS, 100);
    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(540);
  }

  @Test
  void aPlayerTakesHalfTheLengthAndWitherIsCappedAtThreeSeconds() {
    craft.ability(AbilitySlot.SECOND, 3, LacedSteel.class);
    FakePlayer victim = craft.bench.platform.player("Victim", 0.5D, 61D, 1.5D);
    hold(coat("slowness", 1800, 0));
    craft.bench.kit.hit(craft.bench.player, victim, 10D, false);
    hold(coat("wither", 1800, 0));
    craft.bench.kit.hit(craft.bench.player, victim, 10D, false);

    assertThat(victim.effect(SLOWNESS).durationTicks()).isEqualTo(450);
    assertThat(victim.effect(WITHER).durationTicks()).isEqualTo(60);
  }

  @Test
  void anInstantHarmingCoatAddsMagicDamageOncePerHalfSecond() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("instant_damage", 1, 0));

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);
    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.health()).isEqualTo(18D);
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore())).contains("30");
  }

  @Test
  void aFarmedMobTakesNoCoatingAndSpendsNoHit() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    hold(coat("slowness", 1800, 0));

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.effect(SLOWNESS)).isNull();
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore())).contains("32");
  }

  @Test
  void anArmorStandTakesNoCoatingAndSpendsNoHit() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving stand = craft.bench.world.add(new FakeLiving(Id.minecraft("armor_stand"), new Loc(craft.bench.world, 0.5D, 61D, 1.5D)));
    hold(coat("slowness", 1800, 0));

    craft.bench.kit.hit(craft.bench.player, stand, 10D, false);

    assertThat(stand.effect(SLOWNESS)).isNull();
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore())).contains("32");
  }

  @Test
  void recoatingReplacesTheOldCoating() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    ItemRef slow = coat("slowness", 1800, 0);
    ItemRef recoated = craft.prepare(CraftingBench.item("iron_sword"), LacedSteel.RECIPE, slow, Potions.of("poison", 1800)).result();
    FakeLiving zombie = zombie();
    hold(recoated);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.effect(POISON)).isNotNull();
    assertThat(zombie.effect(SLOWNESS)).isNull();
    assertThat(String.join("|", craft.bench.player.inventory().mainHand().lore()).split("Laced").length).isEqualTo(2);
  }

  @Test
  void aBeneficialPotionDoesNotCoat() {
    craft.ability(AbilitySlot.SECOND, 3, LacedSteel.class);

    assertThat(craft.prepare(CraftingBench.item("iron_sword"), LacedSteel.RECIPE, FakeItem.tool("iron_sword", 250),
        Potions.of("speed", 1800)).result().isEmpty()).isTrue();
  }

  @Test
  void aWeaponHeldWithoutTheMutationGivesNothing() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("slowness", 1800, 0));
    craft.bench.kit.learn("crafting", "brewing", AbilitySlot.SECOND, 0);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.effect(SLOWNESS)).isNull();
  }

  @Test
  void aHitPlaysItsOwnCue() {
    craft.ability(AbilitySlot.SECOND, 1, LacedSteel.class);
    FakeLiving zombie = zombie();
    hold(coat("slowness", 1800, 0));
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.LACED_STEEL);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(cues).hasSize(1);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 1.5D);
    zombie.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return zombie;
  }

  private void hold(ItemRef weapon) {
    craft.bench.player.holding(weapon);
  }

  private ItemRef coat(String effect, int ticks, int amplifier) {
    return craft.prepare(CraftingBench.item("iron_sword"), LacedSteel.RECIPE, FakeItem.tool("iron_axe", 250),
        Potions.of(effect, ticks, amplifier)).result();
  }
}
