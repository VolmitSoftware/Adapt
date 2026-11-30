package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Agility, second ability: Hurdle Rails carry vaults over your own fences farther. */
class HurdleRailsTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void vaultingYourFenceCarriesYouForward() {
    craft.ability(AbilitySlot.SECOND, 1, HurdleRails.class);
    craft.learn("agility", "agility/vault", 1, AgilityVault.class);
    place(craft.prepare(CraftingBench.item("oak_fence", 3), Id.minecraft("oak_fence")).result());

    assertThat(jump()).isPositive();
  }

  @Test
  void aFenceSomeoneElseMadeIsNoHurdle() {
    craft.ability(AbilitySlot.SECOND, 3, HurdleRails.class);
    craft.learn("agility", "agility/vault", 1, AgilityVault.class);
    place(CraftingBench.item("oak_fence"));

    assertThat(jump()).isZero();
  }

  @Test
  void aStandingJumpIsNoVault() {
    craft.ability(AbilitySlot.SECOND, 3, HurdleRails.class);
    craft.learn("agility", "agility/vault", 1, AgilityVault.class);
    place(craft.prepare(CraftingBench.item("oak_fence", 3), Id.minecraft("oak_fence")).result());
    craft.bench.player.setSprinting(false);
    craft.bench.player.setVelocity(Vec3.ZERO);

    craft.bench.adapt.post(new PlayerJumpEvent(craft.bench.player, craft.bench.player.location()));

    assertThat(craft.bench.player.velocity().length()).isZero();
  }

  private void place(ItemRef fence) {
    craft.bench.world.set(0, 61, 1, "oak_fence");
    craft.bench.adapt.post(new BlockPlaceEvent(craft.bench.player, craft.bench.world.blockAt(0, 61, 1),
        FakeBlockState.of("air"), craft.bench.world.blockAt(0, 60, 1), fence, Hand.MAIN_HAND));
  }

  private double jump() {
    craft.bench.player.setSprinting(true);
    craft.bench.player.setVelocity(Vec3.ZERO);
    craft.bench.adapt.post(new PlayerJumpEvent(craft.bench.player, craft.bench.player.location()));
    return craft.bench.player.velocity().length();
  }
}
