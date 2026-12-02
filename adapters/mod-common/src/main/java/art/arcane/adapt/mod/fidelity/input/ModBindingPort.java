package art.arcane.adapt.mod.fidelity.input;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Key edges of declared bindings, from the motion channel. */
public final class ModBindingPort implements BindingPort {
    private final Map<UUID, Set<Id>> held = new ConcurrentHashMap<>();
    private final Map<UUID, Set<Id>> rebound = new ConcurrentHashMap<>();
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();

    public ModBindingPort() {
        FidelityChannels.receive(MotionFrame.KeyAct.class, this::key);
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean down(PlayerRef player, Binding binding) {
        Set<Id> keys = held.get(player.uuid());
        return keys != null && keys.contains(binding.id());
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
        Set<Id> keys = rebound.get(player.uuid());
        return binding.follows() != null && (keys == null || !keys.contains(binding.id()));
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
        List<KeyListener> heard = listeners.computeIfAbsent(Objects.requireNonNull(binding, "binding").id(),
            (Id added) -> new CopyOnWriteArrayList<>());
        heard.add(Objects.requireNonNull(listener, "listener"));
        return () -> heard.remove(listener);
    }

    private void key(UUID uuid, MotionFrame.KeyAct frame) {
        PlayerRef player = player(uuid);
        if (player == null) {
            held.remove(uuid);
            rebound.remove(uuid);
            return;
        }
        Set<Id> own = rebound.computeIfAbsent(uuid, (UUID added) -> ConcurrentHashMap.newKeySet());
        if (frame.following()) {
            own.remove(frame.binding());
        } else {
            own.add(frame.binding());
        }
        Set<Id> keys = held.computeIfAbsent(uuid, (UUID added) -> ConcurrentHashMap.newKeySet());
        boolean changed = frame.press() ? keys.add(frame.binding()) : keys.remove(frame.binding());
        if (!changed) {
            return;
        }
        List<KeyListener> heard = listeners.get(frame.binding());
        if (heard == null) {
            return;
        }
        KeyEdge edge = frame.press() ? KeyEdge.PRESS : KeyEdge.RELEASE;
        for (KeyListener listener : heard) {
            listener.key(player, edge);
        }
    }

    private static PlayerRef player(UUID uuid) {
        AdaptCore core = AdaptCore.current();
        if (core == null) {
            return null;
        }
        PlayerRef player = core.getPlatform().host().player(uuid);
        return player == null || !player.isOnline() ? null : player;
    }
}
