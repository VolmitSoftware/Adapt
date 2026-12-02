package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Stand Fletching bound to its own key: the press tips arrows, the sneak-click no longer does. */
class StandFletchingBindingTest {
  @TempDir
  Path data;

  private final Keys keys = new Keys();
  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    AdaptPorts.install(BindingPort.class, keys);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS;
      }
    });
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRanged.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void theBindingTipsArrowsAtTheStandYouLookAt() {
    bench.ability("brewing", "ranged", AbilitySlot.FIRST, 1);
    stand();
    bench.player.holding(new FakeItem(Id.minecraft("arrow"), 20));
    bench.player.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0.0F, 20.5F), null);

    keys.press(BrewingDeclarations.BIND_STAND_FLETCHING);
    bench.advance(2);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(8);
  }

  @Test
  void theSneakClickLeavesTheArrowsAlone() {
    bench.ability("brewing", "ranged", AbilitySlot.FIRST, 1);
    BlockRef stand = stand();
    ItemRef held = new FakeItem(Id.minecraft("arrow"), 20);
    bench.player.holding(held);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        held, stand, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isZero();
  }

  private BlockRef stand() {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    bench.world.brewingStand(stand.pos()).setBottle(0, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR,
        "swiftness"));
    return stand;
  }

  private final class Keys implements BindingPort {
    private final Map<Binding, KeyListener> listeners = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
      return false;
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
      listeners.put(binding, listener);
      return () -> listeners.remove(binding, listener);
    }

    void press(Binding binding) {
      KeyListener listener = listeners.get(binding);
      assertThat(listener).isNotNull();
      listener.key(bench.player, KeyEdge.PRESS);
    }
  }
}
