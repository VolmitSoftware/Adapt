package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Knuckle Script bound to its own key: the press inks the fists and the vanilla gesture no longer does. */
class KnuckleScriptBindingTest {
  @TempDir
  Path data;

  private final Keys keys = new Keys();
  private SignatureBench bench;

  @BeforeEach
  void start() {
    AdaptPorts.install(BindingPort.class, keys);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS;
      }
    });
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
  }

  @Test
  void theBindingInksTheFistsWithoutSneaking() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 1);
    bench.player.holding(Moves.book("sharpness", 3));
    bench.player.setSneaking(false);

    keys.press(bench.player, EnchantingDeclarations.KNUCKLE_SCRIPT);
    bench.advance(2);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void theSneakingRightClickNoLongerInks() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 1);
    FakeItem book = Moves.book("sharpness", 3);
    bench.player.holding(book);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, book, null,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  private static final class Keys implements BindingPort {
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();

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
      List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id added) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    void press(PlayerRef player, Binding binding) {
      for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
        listener.key(player, KeyEdge.PRESS);
      }
    }
  }
}
