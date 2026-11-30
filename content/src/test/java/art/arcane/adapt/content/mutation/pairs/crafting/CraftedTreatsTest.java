package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingProvisioner;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Taming, second ability: Crafted Treats feed pets, healing and speeding them. */
class CraftedTreatsTest {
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
  void aTreatHealsAndSpeedsYourPet() {
    craft.ability(AbilitySlot.SECOND, 1, CraftedTreats.class);
    craft.learn("crafting", "crafting/provisioner", 1, CraftingProvisioner.class);
    FakeLiving wolf = pet(craft.bench.player.uuid());

    feed(wolf, treat());

    assertThat(wolf.health()).isEqualTo(13D);
    assertThat(wolf.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(100);
  }

  @Test
  void someoneElsesPetIsNotFed() {
    craft.ability(AbilitySlot.SECOND, 3, CraftedTreats.class);
    craft.learn("crafting", "crafting/provisioner", 1, CraftingProvisioner.class);
    FakeLiving wolf = pet(UUID.randomUUID());

    feed(wolf, treat());

    assertThat(wolf.health()).isEqualTo(5D);
  }

  @Test
  void bakeryBreadIsNoTreat() {
    craft.ability(AbilitySlot.SECOND, 3, CraftedTreats.class);
    FakeLiving wolf = pet(craft.bench.player.uuid());

    feed(wolf, CraftingBench.item("bread"));

    assertThat(wolf.health()).isEqualTo(5D);
  }

  private ItemRef treat() {
    return craft.prepare(CraftingBench.item("bread"), Id.minecraft("bread"), CraftingBench.item("wheat")).result();
  }

  private FakeLiving pet(UUID owner) {
    FakeLiving wolf = craft.bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(craft.bench.world, 1D, 61D, 2D)));
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setTameOwner(owner);
    wolf.setHealth(5D);
    return wolf;
  }

  private void feed(FakeLiving wolf, ItemRef treat) {
    craft.bench.player.holding(treat);
    craft.bench.adapt.post(new PlayerInteractEntityEvent(craft.bench.player, wolf, Hand.MAIN_HAND, wolf.location().position()));
  }
}
