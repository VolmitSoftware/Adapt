package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Hunter, first ability: Trophy Forging makes weapons from trophies hit that species harder. */
class TrophyForgingTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aTrophySwordHitsItsSpeciesTwentyPercentHarder() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);

    assertThat(hitZombieWith(forge(trophy()))).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aSwordFromPlainMaterialsHitsAsUsual() {
    craft.ability(AbilitySlot.FIRST, 3, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);

    assertThat(hitZombieWith(forge(CraftingBench.item("iron_ingot")))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void withoutTrophySkinnerDropsRememberNothing() {
    craft.ability(AbilitySlot.FIRST, 3, TrophyForging.class);

    assertThat(hitZombieWith(forge(trophy()))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void anArrowFromATrophyBowHitsItsSpeciesHarder() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);
    ItemRef bow = craft.prepare(FakeItem.tool("bow", 384), Id.minecraft("bow"), trophy(), CraftingBench.item("stick"))
        .result();
    craft.bench.player.holding(bow);
    FakeProjectile arrow = projectile("arrow");
    craft.bench.adapt.post(new EntityShootBowEvent(craft.bench.player, bow, new FakeItem(Id.minecraft("arrow"), 1), arrow,
        Hand.MAIN_HAND, 1F, true));
    craft.bench.player.holding(FakeItem.empty());

    assertThat(strikeZombie(arrow)).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aThrownTrophyTridentHitsItsSpeciesHarder() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);
    FakeProjectile trident = projectile("trident");
    trident.setItem(craft.prepare(FakeItem.tool("trident", 250), Id.minecraft("trident"), trophy()).result());

    assertThat(strikeZombie(trident)).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void anArrowFromAPlainBowHitsAsUsual() {
    craft.ability(AbilitySlot.FIRST, 3, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);
    ItemRef bow = FakeItem.tool("bow", 384);
    craft.bench.player.holding(bow);
    FakeProjectile arrow = projectile("arrow");
    craft.bench.adapt.post(new EntityShootBowEvent(craft.bench.player, bow, new FakeItem(Id.minecraft("arrow"), 1), arrow,
        Hand.MAIN_HAND, 1F, true));

    assertThat(strikeZombie(arrow)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aBaneHitNicksTheTargetOnItsNearSide() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);
    List<AdaptEffectEvent> nicks = craft.cues(CraftingPairCues.TROPHY_FORGED);

    hitZombieWith(forge(trophy()));

    assertThat(nicks).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().id("material", null)).isEqualTo(Id.adapt("flesh"));
      assertThat(event.location().z()).isLessThan(2D);
      assertThat(event.args().vector("direction", Vec3.ZERO).z()).isPositive();
    });
  }

  @Test
  void anArrowNickMarksWhereTheArrowStruck() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);
    ItemRef bow = craft.prepare(FakeItem.tool("bow", 384), Id.minecraft("bow"), trophy(), CraftingBench.item("stick"))
        .result();
    craft.bench.player.holding(bow);
    FakeProjectile arrow = projectile("arrow");
    craft.bench.adapt.post(new EntityShootBowEvent(craft.bench.player, bow, new FakeItem(Id.minecraft("arrow"), 1), arrow,
        Hand.MAIN_HAND, 1F, true));
    craft.bench.player.holding(FakeItem.empty());
    List<AdaptEffectEvent> nicks = craft.cues(CraftingPairCues.TROPHY_FORGED);

    strikeZombie(arrow);

    assertThat(nicks).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.location().position()).isEqualTo(arrow.location().position()));
  }

  @Test
  void eachSpeciesNicksInItsOwnMaterial() {
    assertThat(TrophyForging.material(Id.minecraft("skeleton"))).isEqualTo("bone");
    assertThat(TrophyForging.material(Id.minecraft("blaze"))).isEqualTo("hard");
    assertThat(TrophyForging.material(Id.minecraft("spider"))).isEqualTo("flesh");
  }

  private FakeProjectile projectile(String type) {
    FakeProjectile projectile = craft.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(craft.bench.world, 0.5D, 62.5D, 0.5D)));
    projectile.setShooter(craft.bench.player);
    return projectile;
  }

  private double strikeZombie(FakeProjectile projectile) {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(zombie, projectile, craft.bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  private ItemRef trophy() {
    EntityDeathEvent death = craft.bench.adapt.post(new EntityDeathEvent(MutationKit.zombie(craft.bench.world, 2D, 61D, 2D),
        craft.bench.player, craft.bench.player, craft.bench.player, DamageCause.ENTITY_ATTACK,
        List.of(CraftingBench.item("iron_ingot")), 0));
    return Drops.of(craft, death, Id.minecraft("iron_ingot"));
  }

  private ItemRef forge(ItemRef material) {
    return craft.prepare(FakeItem.tool("iron_sword", 250), Id.minecraft("iron_sword"), material, material,
        CraftingBench.item("stick")).result();
  }

  private double hitZombieWith(ItemRef sword) {
    craft.bench.player.holding(sword);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    return craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage();
  }
}
