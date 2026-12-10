package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.engine.item.GiveCatalog;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ChiselStandTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Player", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void armorStandsRefuseGivenChiselsAndAcceptPlainFlint() {
    var registry = adapt.core().getAdaptServer().getSkillRegistry();
    ItemRef given = GiveCatalog.select(GiveCatalog.items(registry), "mutated/crafting/adapt/pickaxe/chisel")
        .getFirst().create();

    assertThat(clickStand(given).isCancelled()).isTrue();
    assertThat(CraftingDeclarations.CHISEL.read(given)).isPresent();
    assertThat(clickStand(FakeItem.of("flint")).isCancelled()).isFalse();
  }

  @Test
  void armorStandsRefuseChiselsMadeBeforeTheyCarriedTheCustomItemId() {
    ItemRef legacy = FakeItem.of("flint");
    legacy.data().set(DataKey.adapt("chisel_uses", DataCodecs.INT), 7);

    assertThat(clickStand(legacy).isCancelled()).isTrue();
  }

  private PlayerInteractEntityEvent clickStand(ItemRef held) {
    var stand = new FakeLiving(Id.minecraft("armor_stand"), player.location().add(0, 0, 2));
    player.holding(held);
    return adapt.post(new PlayerInteractEntityEvent(player, stand, Hand.MAIN_HAND, new Vec3(0, 1.2, 0)));
  }
}
