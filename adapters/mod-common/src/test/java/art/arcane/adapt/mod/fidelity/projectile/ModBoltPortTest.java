package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModBoltPortTest {
    @Test
    void aThrownTridentIsNeverTurnedIntoABolt() {
        assertTrue(ModBoltPort.refuses(projectile(Id.minecraft("trident"))));
    }

    @Test
    void arrowsMayStillBecomeBolts() {
        assertFalse(ModBoltPort.refuses(projectile(Id.minecraft("arrow"))));
    }

    private static ProjectileRef projectile(Id type) {
        return (ProjectileRef) Proxy.newProxyInstance(ProjectileRef.class.getClassLoader(), new Class<?>[]{ProjectileRef.class},
                (Object proxy, Method method, Object[] args) -> switch (method.getName()) {
                    case "type" -> type;
                    case "isValid" -> true;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> null;
                });
    }
}
