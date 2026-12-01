package art.arcane.adapt.client.items.jei;

import art.arcane.adapt.client.items.ItemIndex;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** JEI 15 changed both APIs within the Minecraft 1.20.1 version line. */
final class JeiSubtypeAccess {
    private static final Method REGISTER = registrationMethod();
    private static final Method UID = uidMethod();
    private static final Object IDENTITY = Proxy.newProxyInstance(REGISTER.getParameterTypes()[1].getClassLoader(),
        new Class<?>[]{REGISTER.getParameterTypes()[1]}, JeiSubtypeAccess::interpret);

    private JeiSubtypeAccess() {}

    private static Method registrationMethod() {
        String namespace = "mezz.jei.api.ingredients.subtypes.";
        ClassLoader loader = ISubtypeRegistration.class.getClassLoader();
        for (String type : new String[]{"ISubtypeInterpreter", "IIngredientSubtypeInterpreter"}) {
            try {
                return ISubtypeRegistration.class.getMethod("registerSubtypeInterpreter", Item.class,
                    Class.forName(namespace + type, false, loader));
            } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
                // The other JEI 15 API may be installed.
            }
        }
        throw new IllegalStateException("No compatible JEI item subtype registration");
    }

    private static Method uidMethod() {
        for (String name : new String[]{"getUid", "getUniqueId"}) {
            try {
                return IIngredientHelper.class.getMethod(name, Object.class, UidContext.class);
            } catch (NoSuchMethodException unavailable) {
                // The other JEI 15 API may be installed.
            }
        }
        throw new IllegalStateException("No compatible JEI item UID method");
    }

    private static Object interpret(Object proxy, Method method, Object[] args) throws Throwable {
        return switch (method.getName()) {
            case "getSubtypeData" -> ItemIndex.identityKey((ItemStack) args[0]);
            case "apply", "getLegacyStringSubtypeInfo" -> {
                Object key = ItemIndex.identityKey((ItemStack) args[0]);
                yield key == null ? "" : key.toString();
            }
            case "toString" -> "Adapt item subtype interpreter";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> InvocationHandler.invokeDefault(proxy, method, args);
        };
    }

    static void register(ISubtypeRegistration registry, Item item) {
        invoke(REGISTER, registry, item, IDENTITY);
    }

    static Object uid(IIngredientHelper<ItemStack> helper, ItemStack stack, UidContext context) {
        return invoke(UID, helper, stack, context);
    }

    private static Object invoke(Method method, Object receiver, Object... args) {
        try {
            return method.invoke(receiver, args);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Adapt could not call " + method, error);
        }
    }
}
