package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.TamingHealthRegeneration;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Taming, first ability: Fitted Tack heals pets in Masterwork tack more. */
class FittedTackTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aHurtPetInMasterworkArmorHealsExtra() {
    craft.ability(AbilitySlot.FIRST, 3, FittedTack.class);
    craft.learn("taming", "tame/health_regeneration", 1, TamingHealthRegeneration.class);

    FakeLiving wolf = hurtWolf(Forging.mark(FakeItem.tool("wolf_armor", 64), 10));

    assertThat(wolf.health()).isGreaterThan(10D);
  }

  @Test
  void aPetInPlainArmorGetsNothingExtra() {
    craft.ability(AbilitySlot.FIRST, 3, FittedTack.class);
    craft.learn("taming", "tame/health_regeneration", 1, TamingHealthRegeneration.class);

    assertThat(hurtWolf(FakeItem.tool("wolf_armor", 64)).health()).isEqualTo(10D);
  }

  @Test
  void withoutTameRegenerationNothingExtraHeals() {
    craft.ability(AbilitySlot.FIRST, 3, FittedTack.class);

    assertThat(hurtWolf(Forging.mark(FakeItem.tool("wolf_armor", 64), 10)).health()).isEqualTo(10D);
  }

  @Test
  void eachPieceOfTackPlaysItsOwnEquipSound() {
    assertThat(FittedTack.tackSound(Id.minecraft("iron_horse_armor"), Id.minecraft("horse"))).isEqualTo(Id.minecraft("entity.horse.armor"));
    assertThat(FittedTack.tackSound(Id.minecraft("wolf_armor"), Id.minecraft("wolf"))).isEqualTo(Id.minecraft("item.armor.equip_wolf"));
    assertThat(FittedTack.tackSound(Id.minecraft("saddle"), Id.minecraft("camel"))).isEqualTo(Id.minecraft("entity.camel.saddle"));
    assertThat(FittedTack.tackSound(null, Id.minecraft("donkey"))).isEqualTo(Id.minecraft("entity.horse.saddle"));
  }

  private FakeLiving hurtWolf(ItemRef armor) {
    FakeLiving wolf = craft.bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(craft.bench.world, 3D, 61D, 3D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setTameOwner(craft.bench.player.uuid());
    wolf.setEquipment(EquipmentSlot.BODY, armor);
    wolf.setHealth(10D);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 4D, 61D, 4D);
    craft.bench.adapt.post(new EntityDamageByEntityEvent(wolf, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    craft.bench.advance(1);
    return wolf;
  }
}
