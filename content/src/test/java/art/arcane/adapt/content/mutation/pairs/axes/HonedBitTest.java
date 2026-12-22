package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Crafting, third ability: Honed Bit spends a repair material for harder, wear-free, shredding swings. */
class HonedBitTest {
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSneakingRightClickSpendsOneMaterialAndHonesTheAxe() {
    ability(1);
    ingots(3);

    hone();

    assertThat(axes.bench.count(INGOT)).isEqualTo(2);
    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isTrue();
    assertThat(axes.bench.player.inventory().mainHand().lore()).anyMatch((String line) -> line.contains("32"));
  }

  @Test
  void aFreshHoneIsNotSpentOnAgain() {
    ability(1);
    ingots(3);

    hone();
    hone();

    assertThat(axes.bench.count(INGOT)).isEqualTo(2);
  }

  @Test
  void withoutSneakingNothingHappens() {
    ability(1);
    ingots(2);
    axes.bench.player.setSneaking(false);

    click();

    assertThat(axes.bench.count(INGOT)).isEqualTo(2);
    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isFalse();
  }

  @Test
  void withoutTheRepairMaterialNothingHappens() {
    ability(1);
    axes.bench.player.inventory().addItem(FakeItem.of("gold_ingot"));

    hone();

    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isFalse();
    assertThat(axes.bench.count(Id.minecraft("gold_ingot"))).isEqualTo(1);
  }

  @Test
  void aHonedSwingHitsHarderAndCostsNoWear() {
    ability(1);
    ingots(1);
    hone();

    EntityDamageByEntityEvent hit = axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);

    assertThat(hit.damage()).isEqualTo(7D);
    PlayerItemDamageEvent wear = wear();
    assertThat(wear.damage()).isZero();
  }

  @Test
  void theBonusAndTheFreeWearLastForTheConfiguredSwings() {
    ability(1);
    handler().getConfig().hitsByLevel = new int[]{2, 2, 2};
    ingots(1);
    hone();

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 4D, false).damage()).isEqualTo(7D);
    assertThat(wear().damage()).isZero();
    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 4D, false).damage()).isEqualTo(7D);
    assertThat(wear().damage()).isZero();

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
    assertThat(wear().damage()).isEqualTo(1);
    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isFalse();
  }

  @Test
  void eachHonedSwingAddsOneExtraSunderStack() {
    ability(1);
    FakeLiving plain = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 40.5D);
    axes.bench.kit.hit(axes.bench.player, plain, 4D, false);
    int single = AxesKit.sunderStacks(axes.bench.player, plain);
    ingots(1);
    hone();

    axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(single + 1);
  }

  @Test
  void theTopLevelHonesLongerAndHitsHarder() {
    ability(3);
    ingots(1);
    hone();

    assertThat(axes.bench.player.inventory().mainHand().lore()).anyMatch((String line) -> line.contains("64"));
    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 4D, false).damage()).isEqualTo(9D);
  }

  @Test
  void aNetheriteAxeTakesADiamond() {
    ability(1);
    axes.bench.player.holding(FakeItem.tool("netherite_axe", 250));
    axes.bench.player.inventory().addItem(FakeItem.of("iron_ingot"));
    hone();
    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isFalse();
    assertThat(axes.bench.count(INGOT)).isEqualTo(1);

    axes.bench.player.inventory().addItem(FakeItem.of("diamond"));
    hone();

    assertThat(axes.bench.player.inventory().mainHand().hasGlint()).isTrue();
    assertThat(axes.bench.count(Id.minecraft("diamond"))).isZero();
  }

  @Test
  void aHoneIsInertForAPlayerWithoutTheAbility() {
    ability(1);
    ingots(1);
    hone();
    axes.bench.kit.learn("axes", "crafting", AbilitySlot.THIRD, 0);

    EntityDamageByEntityEvent hit = axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);

    assertThat(hit.damage()).isEqualTo(4D);
    assertThat(wear().damage()).isEqualTo(1);
  }

  @Test
  void armorStandsAndFarmedMobsNeitherGainNorSpendTheHone() {
    ability(1);
    ingots(1);
    hone();
    FakeLiving stand = axes.bench.world.add(new FakeLiving(Id.minecraft("armor_stand"), new Loc(axes.bench.world, 2.5D, 61D, 2.5D)));
    FakeLiving farmed = MutationKit.zombie(axes.bench.world, -2.5D, 61D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    assertThat(axes.bench.kit.hit(axes.bench.player, stand, 4D, false).damage()).isEqualTo(4D);
    assertThat(axes.bench.kit.hit(axes.bench.player, farmed, 4D, false).damage()).isEqualTo(4D);

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 4D, false).damage()).isEqualTo(7D);
    assertThat(axes.bench.player.inventory().mainHand().lore()).anyMatch((String line) -> line.contains("31"));
  }

  @Test
  void honingAndEachHonedHitPlayTheirCue() {
    ability(1);
    ingots(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_HONED_EDGE);

    hone();
    axes.bench.kit.hit(axes.bench.player, zombie, 4D, false);

    assertThat(cues).hasSize(2);
    assertThat(cues.get(0).args().flag("apply")).isTrue();
    assertThat(cues.get(1).args().flag("apply")).isFalse();
  }

  private void ability(int level) {
    axes.bench.ability("axes", "crafting", AbilitySlot.THIRD, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private HonedBit handler() {
    return axes.bench.handler("axes", "crafting", AbilitySlot.THIRD, HonedBit.class);
  }

  private void ingots(int amount) {
    axes.bench.player.inventory().addItem(FakeItem.of("iron_ingot").copyWithAmount(amount));
  }

  private void hone() {
    axes.bench.player.setSneaking(true);
    click();
  }

  private void click() {
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        axes.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private PlayerItemDamageEvent wear() {
    ItemRef axe = axes.bench.player.inventory().mainHand();
    return axes.bench.adapt.post(new PlayerItemDamageEvent(axes.bench.player, axe, 1, 1));
  }
}
