package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Crafting, second ability: Thrifty Steep can keep a brew's ingredient. */
class ThriftySteepTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillCrafting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef stand(UUID owner) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, owner);
    return stand;
  }

  @Test
  void aLuckyBrewPutsTheIngredientBack() {
    bench.ability("brewing", "crafting", AbilitySlot.SECOND, 1);
    ThriftySteep ability = bench.handler("brewing", "crafting", AbilitySlot.SECOND, ThriftySteep.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef stand = stand(bench.player.uuid());

    brew(stand);
    bench.advance(2);

    assertThat(bench.world.brewingStand(stand.pos()).ingredient().type()).isEqualTo(Id.minecraft("sugar"));
  }

  @Test
  void anUnluckyBrewUsesItUp() {
    bench.ability("brewing", "crafting", AbilitySlot.SECOND, 3);
    ThriftySteep ability = bench.handler("brewing", "crafting", AbilitySlot.SECOND, ThriftySteep.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 0D, 0D};
    BlockRef stand = stand(bench.player.uuid());

    brew(stand);
    bench.advance(2);

    assertThat(bench.world.brewingStand(stand.pos()).ingredient().isEmpty()).isTrue();
  }

  @Test
  void someoneElsesStandKeepsNothing() {
    bench.ability("brewing", "crafting", AbilitySlot.SECOND, 3);
    ThriftySteep ability = bench.handler("brewing", "crafting", AbilitySlot.SECOND, ThriftySteep.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef stand = stand(UUID.randomUUID());

    brew(stand);
    bench.advance(2);

    assertThat(bench.world.brewingStand(stand.pos()).ingredient().isEmpty()).isTrue();
  }

  private void brew(BlockRef stand) {
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));
    bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));
  }
}
