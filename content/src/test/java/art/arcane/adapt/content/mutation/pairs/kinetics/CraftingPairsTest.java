package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Crafting: Scrap Smash, Sweep Lunge and Forged Footing. */
class CraftingPairsTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void scrapSmashBreaksAWornPieceIntoPartOfItsMaterials() {
    ScrapSmash ability = k.learn(AbilitySlot.FIRST, 1, ScrapSmash.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.bench.upgrade("crafting", Unmaker.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(CHESTPLATE, 1));

    k.smash(zombie, 4F);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
  }

  @Test
  void scrapSmashNeedsBreachwright() {
    ScrapSmash ability = k.learn(AbilitySlot.FIRST, 1, ScrapSmash.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    k.bench.upgrade("crafting", Unmaker.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(CHESTPLATE, 1));

    k.smash(zombie, 4F);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void sweepLungeScoopsUpDropsBesideYou() {
    k.learn(AbilitySlot.SECOND, 1, SweepLunge.class);
    k.holdSpear();
    k.bench.world.dropItem(new Vec3(1D, SignatureBench.Y, 0.5D), FakeItem.of("iron_ingot").copyWithAmount(3));

    k.lunge();

    assertThat(k.bench.player.inventory().contents())
        .anyMatch((ItemRef item) -> item != null && item.type().equals(INGOT) && item.amount() == 3);
  }

  @Test
  void sweepLungeLeavesDropsThePlayerMayNotTake() {
    k.learn(AbilitySlot.SECOND, 1, SweepLunge.class);
    k.holdSpear();
    ItemEntityRef owned = k.bench.world.dropItem(new Vec3(1D, SignatureBench.Y, 0.5D), FakeItem.of("iron_ingot"));
    owned.setOwner(UUID.randomUUID());
    ItemEntityRef locked = k.bench.world.dropItem(new Vec3(1D, SignatureBench.Y, 0.5D), FakeItem.of("iron_ingot"));
    locked.setPickupDelay(Short.MAX_VALUE);

    k.lunge();

    assertThat(owned.isValid()).isTrue();
    assertThat(locked.isValid()).isTrue();
    assertThat(k.bench.player.inventory().contents()).noneMatch((ItemRef item) -> item != null && item.type().equals(INGOT));
  }

  @Test
  void sweepLungeLeavesDropsOutOfReach() {
    k.learn(AbilitySlot.SECOND, 1, SweepLunge.class);
    k.holdSpear();
    k.bench.world.dropItem(new Vec3(4D, SignatureBench.Y, 0.5D), FakeItem.of("iron_ingot").copyWithAmount(3));

    k.lunge();

    assertThat(k.bench.player.inventory().contents()).noneMatch((ItemRef item) -> item != null && item.type().equals(INGOT));
  }

  @Test
  void forgedFootingSteadiesYouInArmorYouCrafted() {
    ForgedFooting ability = k.learn(AbilitySlot.THIRD, 1, ForgedFooting.class);
    k.holdMace();
    CraftItemEvent craft = k.bench.adapt.post(new CraftItemEvent(k.bench.player, InventoryKind.WORKBENCH, 0, 0,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, new FakeItem(CHESTPLATE, 1), FakeItem.empty(), CHESTPLATE,
        CraftItemEvent.RecipeKind.SHAPED, List.of()));
    k.bench.adapt.post(new ItemCraftedEvent(k.bench.player, new FakeItem(CHESTPLATE, 1), CHESTPLATE));
    k.bench.player.inventory().setArmor(EquipmentSlot.CHEST, craft.currentItem());

    move();

    assertThat(k.bench.player.modifier(Attributes.KNOCKBACK_RESISTANCE,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "forged-footing")).amount()).isEqualTo(0.04D);
  }

  @Test
  void forgedFootingIgnoresArmorSomeoneElseMade() {
    ForgedFooting ability = k.learn(AbilitySlot.THIRD, 1, ForgedFooting.class);
    k.holdMace();
    k.bench.player.inventory().setArmor(EquipmentSlot.CHEST, new FakeItem(CHESTPLATE, 1));

    move();

    assertThat(k.bench.player.modifier(Attributes.KNOCKBACK_RESISTANCE,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "forged-footing"))).isNull();
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.2D, 0D, 0D)));
  }
}
