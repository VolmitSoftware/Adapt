package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Crafting, third ability: Spare Plates pays part of a hit from the Reserve of armor the wearer made. */
class SparePlatesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CraftingMasterwork masterwork;
  private ItemRef[] set;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitWhileSprintingSpendsReserveAndNotDurability() {
    learn(1);
    int before = reserve();
    int worn = chest().damage();
    bench.player.setSprinting(true);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isCloseTo(3D - 0.9D, within(1.0E-9D));
    assertThat(before - reserve()).isEqualTo(9);
    assertThat(chest().damage()).isEqualTo(worn);
  }

  @Test
  void onlyTheCurrentReserveIsShownAfterEachHit() {
    learn(1);
    ItemRef piece = chest();
    int before = CraftingMasterwork.reserve(piece);
    int lines = piece.lore().size();
    assertThat(piece.lore()).anyMatch((String line) -> line.contains("Reserve") && line.endsWith(String.valueOf(before)));
    assertThat(CraftingMasterwork.spendReserve(piece, 1)).isTrue();
    assertThat(CraftingMasterwork.spendReserve(piece, before - 1)).isTrue();
    assertThat(CraftingMasterwork.spendReserve(piece, 1)).isFalse();
    assertThat(piece.lore()).hasSize(lines).filteredOn((String line) -> line.contains("Reserve"))
        .singleElement().asString().endsWith("0");
  }

  @Test
  void aHitWhileStandingStillIsUntouched() {
    learn(1);
    int before = reserve();

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isEqualTo(3D);
    assertThat(reserve()).isEqualTo(before);
  }

  @Test
  void aDashOpensTheWindowAfterTheSprintEnds() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.player.setSprinting(false);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isLessThan(3D);
  }

  @Test
  void aHitFromAPlayerUsesTheLowerShare() {
    learn(1);
    bench.player.setSprinting(true);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, rival);

    assertThat(hit.damage()).isCloseTo(3D - 0.6D, within(1.0E-9D));
  }

  @Test
  void aLevelChangeScalesTheShare() {
    learn(3);
    bench.player.setSprinting(true);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isCloseTo(3D - 1.8D, within(1.0E-9D));
  }

  @Test
  void repairsNeverRefillTheReserve() {
    learn(1);
    bench.player.setSprinting(true);
    AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));
    int spent = reserve();

    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      bench.player.inventory().armor(slot).setDamage(0);
    }

    assertThat(reserve()).isEqualTo(spent);
  }

  @Test
  void aGrandArtisanReforgeRefillsTheReserve() {
    learn(1);
    ItemRef crafted = art.arcane.adapt.testkit.FakeItem.tool(art.arcane.adapt.platform.value.Id.minecraft("iron_chestplate"), 240);
    boolean landed = false;
    for (int attempt = 0; attempt < 500 && !landed; attempt++) {
      landed = masterwork.rollCraft(bench.player, crafted);
    }
    assertThat(landed).isTrue();
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, crafted);
    bench.player.setSprinting(true);
    AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));
    int spent = CraftingMasterwork.reserve(chest());
    assertThat(spent).isLessThan(CraftingMasterwork.bonusDurability(chest()));

    ItemRef again = masterwork.reforge(bench.player, chest(), CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D);

    assertThat(again).isNotNull();
    assertThat(CraftingMasterwork.reserve(again)).isEqualTo(CraftingMasterwork.bonusDurability(again));
    assertThat(CraftingMasterwork.reserve(again)).isGreaterThan(spent);
  }

  @Test
  void aDodgedShotSpendsNothing() {
    learn(1);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);
    int before = reserve();

    AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 10.5D));

    assertThat(reserve()).isEqualTo(before);
  }

  @Test
  void armorSomeoneElseMadeHasNoReserveForYou() {
    learn(1);
    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      CraftingGear.madeBy(bench.player.inventory().armor(slot), java.util.UUID.randomUUID());
    }
    bench.player.setSprinting(true);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isEqualTo(3D);
  }

  @Test
  void aNearlyEmptyReserveCoversOnlyWhatIsLeft() {
    learn(1);
    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      ItemRef piece = bench.player.inventory().armor(slot);
      CraftingMasterwork.spendReserve(piece, CraftingMasterwork.reserve(piece));
    }
    assertThat(reserve()).isZero();
    bench.player.setSprinting(true);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3.5D));

    assertThat(hit.damage()).isEqualTo(3D);
  }

  private ItemRef chest() {
    return bench.player.inventory().armor(EquipmentSlot.CHEST);
  }

  private int reserve() {
    int total = 0;
    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      total += CraftingMasterwork.reserve(bench.player.inventory().armor(slot));
    }
    return total;
  }

  private void learn(int level) {
    if (masterwork == null) {
      bench.ability("agility", "crafting", AbilitySlot.THIRD, level);
      masterwork = CraftingGear.masterwork(bench);
      set = CraftingGear.wearSet(bench, masterwork, 4);
    } else {
      bench.kit.learn("agility", "crafting", AbilitySlot.THIRD, level);
    }
  }
}
