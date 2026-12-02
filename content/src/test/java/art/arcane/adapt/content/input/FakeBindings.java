package art.arcane.adapt.content.input;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A modded client's key bindings for tests: every player reports bindings, and a binding follows its vanilla key until
 * {@link #rebind} gives it a key of its own. Install it before the engine starts; the engine clears it on close, or
 * {@link #uninstall} does.
 */
public final class FakeBindings implements BindingPort {
  private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();
  private final Set<Id> rebound = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Set<Id>> held = new ConcurrentHashMap<>();

  public static FakeBindings install() {
    FakeBindings bindings = new FakeBindings();
    AdaptPorts.install(BindingPort.class, bindings);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS;
      }
    });
    return bindings;
  }

  public static void uninstall() {
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
  }

  /** Moves {@code binding} to a key of its own, as a player rebinding it in the book or Controls. */
  public void rebind(Binding binding) {
    rebound.add(binding.id());
  }

  public void press(PlayerRef player, Binding binding) {
    held.computeIfAbsent(player.uuid(), (UUID added) -> ConcurrentHashMap.newKeySet()).add(binding.id());
    edge(player, binding, KeyEdge.PRESS);
  }

  public void release(PlayerRef player, Binding binding) {
    held.getOrDefault(player.uuid(), Set.of()).remove(binding.id());
    edge(player, binding, KeyEdge.RELEASE);
  }

  private void edge(PlayerRef player, Binding binding, KeyEdge edge) {
    for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
      listener.key(player, edge);
    }
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean down(PlayerRef player, Binding binding) {
    return held.getOrDefault(player.uuid(), Set.of()).contains(binding.id());
  }

  @Override
  public boolean following(PlayerRef player, Binding binding) {
    return binding.follows() != null && !rebound.contains(binding.id());
  }

  @Override
  public Subscription onKey(Binding binding, KeyListener listener) {
    List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id id) -> new CopyOnWriteArrayList<>());
    heard.add(listener);
    return () -> heard.remove(listener);
  }
}
