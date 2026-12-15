package art.arcane.adapt.bukkit.animation;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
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
    // The 26.1.2 dev bundle exposes swing fields. Newer servers keep a fresh description for each swing.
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
      return entity -> entity.swinging && entity.swingingArm == InteractionHand.MAIN_HAND
          && entity.getMainHandItem().getSwingAnimation().type() == SwingAnimationType.STAB
          ? entity.tickCount - entity.swingTime : null;
    } catch (IllegalAccessException failure) {
      throw new LinkageError("Could not access the current swing", failure);
    }
  }

  private interface Reader {
    Object current(LivingEntity entity);
  }
}
