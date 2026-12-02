package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Brewing, third ability: Steeped Lining gives a steeped piece's effect when hit. */
class SteepedLiningTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSteepedPieceGivesItsEffectWhenTheWearerIsHit() {
    SteepedLining lining = craft.ability(AbilitySlot.THIRD, 1, SteepedLining.class);
    lining.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, steep("regeneration"));

    hit();

    assertThat(craft.bench.player.effect(REGENERATION).durationTicks()).isEqualTo(100);
  }

  @Test
  void aPieceWaitsOutItsCooldown() {
    SteepedLining lining = craft.ability(AbilitySlot.THIRD, 1, SteepedLining.class);
    lining.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, steep("regeneration"));
    hit();
    craft.bench.player.removeEffect(REGENERATION);

    hit();

    assertThat(craft.bench.player.effect(REGENERATION)).isNull();
  }

  @Test
  void aPieceCooldownOutlastsTheQuitSweep() {
    SteepedLining lining = craft.ability(AbilitySlot.THIRD, 1, SteepedLining.class);
    lining.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, steep("regeneration"));
    hit();
    craft.bench.player.removeEffect(REGENERATION);

    PlayerStateRegistry.clearPlayer(craft.bench.player.uuid());
    hit();

    assertThat(craft.bench.player.effect(REGENERATION)).isNull();
  }

  @Test
  void aHarmfulPotionDoesNotSteep() {
    craft.ability(AbilitySlot.THIRD, 3, SteepedLining.class);

    assertThat(steep("poison").isEmpty()).isTrue();
  }

  private ItemRef steep(String effect) {
    return craft.prepare(FakeItem.tool("iron_chestplate", 240), SteepedLining.RECIPE, FakeItem.tool("iron_chestplate", 240),
        Potions.of(effect, 900)).result();
  }

  private void hit() {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }
}
