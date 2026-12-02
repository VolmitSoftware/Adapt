package art.arcane.adapt.mod.fidelity.input;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ModBindingPortTest {
    private static final Binding GRAPPLE = Binding.builder(Id.adapt("unarmed/grapple_test"), VanillaAction.USE).build();
    private static final PlayerRef PLAYER = player(new UUID(0L, 7L));

    @Test
    void aPressForAKeyAlreadyDownStartsAFreshHold() {
        ModBindingPort port = new ModBindingPort();
        List<KeyEdge> heard = new ArrayList<>();
        port.onKey(GRAPPLE, (PlayerRef player, KeyEdge edge) -> heard.add(edge));

        port.key(PLAYER, new MotionFrame.KeyAct(GRAPPLE.id(), true, false));
        port.key(PLAYER, new MotionFrame.KeyAct(GRAPPLE.id(), true, false));

        assertEquals(List.of(KeyEdge.PRESS, KeyEdge.RELEASE, KeyEdge.PRESS), heard);
    }

    @Test
    void aPlayerWhoLeftHoldsNothing() {
        ModBindingPort port = new ModBindingPort();
        port.key(PLAYER, new MotionFrame.KeyAct(GRAPPLE.id(), true, false));

        port.forget(PLAYER.uuid());

        assertFalse(port.down(PLAYER, GRAPPLE));
    }

    private static PlayerRef player(UUID uuid) {
        return (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[]{PlayerRef.class},
                (Object proxy, java.lang.reflect.Method method, Object[] args) -> switch (method.getName()) {
                    case "uuid" -> uuid;
                    case "hashCode" -> uuid.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "player " + uuid;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
