package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Super Jump's charge follows its binding for a keyed client and sneak for everyone else. */
class AgilityBindingRoutingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @AfterEach
  void stop() {
    if (bench != null) {
      bench.close();
    }
  }

  @Test
  void aVanillaClientChargesTheSuperJumpBySneaking() {
    start(null);
    double base = jump();

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);

    assertThat(jump()).isGreaterThan(base);
  }

  @Test
  void aKeyedClientWhoseChargeFollowsSneakStillChargesBySneaking() {
    start(new Keys());
    double base = jump();

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);

    assertThat(jump()).isGreaterThan(base);
  }

  @Test
  void aChargeBoundToItsOwnKeyChargesOnThatKey() {
    Keys keys = new Keys();
    keys.rebind(AgilityDeclarations.SUPER_JUMP);
    start(keys);
    double base = jump();

    keys.edge(bench.player, AgilityDeclarations.SUPER_JUMP, KeyEdge.PRESS);
    bench.advance(1);
    assertThat(jump()).isGreaterThan(base);

    keys.edge(bench.player, AgilityDeclarations.SUPER_JUMP, KeyEdge.RELEASE);
    bench.advance(1);
    assertThat(jump()).isEqualTo(base);
  }

  @Test
  void aChargeBoundToItsOwnKeyNoLongerChargesOnSneak() {
    Keys keys = new Keys();
    keys.rebind(AgilityDeclarations.SUPER_JUMP);
    start(keys);
    double base = jump();

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);

    assertThat(jump()).isEqualTo(base);
  }

  private void start(Keys keys) {
    if (keys != null) {
      AdaptPorts.install(BindingPort.class, keys);
      AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
        @Override
        public boolean renders(PlayerRef viewer, ClientFeature feature) {
          return feature == ClientFeature.BINDINGS;
        }
      });
    }
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (adaptation instanceof AgilitySuperJump) {
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, 4);
      }
    }
    bench.advance(1);
  }

  private double jump() {
    return bench.player.attributeValue(Attributes.JUMP_STRENGTH);
  }

  /** Binding edges a test presses by hand, as a client with the Adapt mod would send them. */
  private static final class Keys implements BindingPort {
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();
    private final Set<Id> held = ConcurrentHashMap.newKeySet();
    private final Set<Id> rebound = ConcurrentHashMap.newKeySet();

    void rebind(Binding binding) {
      rebound.add(binding.id());
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
      return !rebound.contains(binding.id());
    }

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean down(PlayerRef player, Binding binding) {
      return held.contains(binding.id());
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
      List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id added) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    void edge(PlayerRef player, Binding binding, KeyEdge edge) {
      if (edge == KeyEdge.PRESS) {
        held.add(binding.id());
      } else {
        held.remove(binding.id());
      }
      for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
        listener.key(player, edge);
      }
    }
  }
}
