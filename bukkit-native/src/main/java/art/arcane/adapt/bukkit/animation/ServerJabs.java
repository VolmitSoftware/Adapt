package art.arcane.adapt.bukkit.animation;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** A main-hand stab accepted by the server. All samples of one swing carry the same identity. */
public final class ServerJabs {
  private static final Reader READER = reader();

  private ServerJabs() {
  }

  public static Object current(Player player) {
    return player instanceof CraftPlayer craft ? READER.current(craft.getHandle()) : null;
  }

  private static Reader reader() {
    // Since 26.3 the server keeps a fresh description for each swing.
    try {
      var lookup = MethodHandles.publicLookup();
      var method = LivingEntity.class.getMethod("getCurrentSwing");
      var type = method.getReturnType();
      MethodHandle current = lookup.unreflect(method).asType(MethodType.methodType(Object.class, LivingEntity.class));
      MethodHandle hand = lookup.unreflect(type.getMethod("hand")).asType(MethodType.methodType(InteractionHand.class, Object.class));
      MethodHandle animation = lookup.unreflect(type.getMethod("animation")).asType(MethodType.methodType(SwingAnimation.class, Object.class));
      return entity -> {
        try {
          Object swing = current.invokeExact(entity);
          return swing != null && (InteractionHand) hand.invokeExact(swing) == InteractionHand.MAIN_HAND
              && ((SwingAnimation) animation.invokeExact(swing)).type() == SwingAnimationType.STAB ? swing : null;
        } catch (Throwable failure) {
          throw new LinkageError("Could not read the current swing", failure);
        }
      };
    } catch (NoSuchMethodException oldServer) {
      return legacyReader();
    } catch (IllegalAccessException failure) {
      throw new LinkageError("Could not access the current swing", failure);
    }
  }

  // 26.1.2 and 26.2 expose swing fields and a single item animation.
  private static Reader legacyReader() {
    try {
      var lookup = MethodHandles.publicLookup();
      MethodHandle swinging = lookup.findGetter(LivingEntity.class, "swinging", boolean.class);
      MethodHandle arm = lookup.findGetter(LivingEntity.class, "swingingArm", InteractionHand.class);
      MethodHandle time = lookup.findGetter(LivingEntity.class, "swingTime", int.class);
      MethodHandle animation = lookup.findVirtual(ItemStack.class, "getSwingAnimation", MethodType.methodType(SwingAnimation.class));
      return entity -> {
        try {
          return (boolean) swinging.invokeExact(entity) && (InteractionHand) arm.invokeExact(entity) == InteractionHand.MAIN_HAND
              && ((SwingAnimation) animation.invokeExact(entity.getMainHandItem())).type() == SwingAnimationType.STAB
              ? entity.tickCount - (int) time.invokeExact(entity) : null;
        } catch (Throwable failure) {
          throw new LinkageError("Could not read the swing fields", failure);
        }
      };
    } catch (ReflectiveOperationException failure) {
      throw new LinkageError("Could not access the swing fields", failure);
    }
  }

  private interface Reader {
    Object current(LivingEntity entity);
  }
}
