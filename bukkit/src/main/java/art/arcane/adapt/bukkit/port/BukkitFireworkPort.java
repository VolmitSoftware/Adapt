package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/** Firework rockets through {@link FireworkMeta} and {@link Firework} entities. */
public final class BukkitFireworkPort implements FireworkPort {
  @Override
  public boolean available() {
    return true;
  }

  @Override
  public ItemRef rocket(int flight, List<Burst> bursts) {
    ItemStack rocket = new ItemStack(Material.FIREWORK_ROCKET);
    FireworkMeta meta = (FireworkMeta) rocket.getItemMeta();
    meta.setPower(Math.max(0, Math.min(3, flight)));
    for (Burst burst : bursts == null ? List.<Burst>of() : bursts) {
      meta.addEffect(effect(burst));
    }
    rocket.setItemMeta(meta);
    return BukkitRefs.item(rocket);
  }

  @Override
  public ProjectileRef launch(Loc at, Vec3 velocity, ItemRef rocket, EntityRef shooter) {
    Location location = at == null ? null : BukkitRefs.location(at);
    World world = location == null ? null : location.getWorld();
    if (world == null || rocket == null || !(BukkitRefs.item(rocket).getItemMeta() instanceof FireworkMeta meta)
        || velocity == null || !velocity.isFinite()) {
      return null;
    }
    Entity owner = shooter == null ? null : BukkitRefs.entity(shooter);
    Firework firework = world.spawn(location, Firework.class, (Firework fresh) -> {
      fresh.setFireworkMeta(meta);
      fresh.setShotAtAngle(true);
      fresh.setVelocity(new Vector(velocity.x(), velocity.y(), velocity.z()));
      if (owner instanceof ProjectileSource source) {
        fresh.setShooter(source);
      }
    });
    return firework == null || !firework.isValid() ? null : BukkitRefs.projectile(firework);
  }

  private static FireworkEffect effect(Burst burst) {
    return FireworkEffect.builder()
        .with(type(burst.shape()))
        .withColor(colors(burst.colors().isEmpty() ? List.of(new Rgb(255, 255, 255)) : burst.colors()))
        .withFade(colors(burst.fades()))
        .trail(burst.trail())
        .flicker(burst.twinkle())
        .build();
  }

  private static FireworkEffect.Type type(Shape shape) {
    return switch (shape) {
      case SMALL_BALL -> FireworkEffect.Type.BALL;
      case LARGE_BALL -> FireworkEffect.Type.BALL_LARGE;
      case STAR -> FireworkEffect.Type.STAR;
      case BURST -> FireworkEffect.Type.BURST;
      case CREEPER -> FireworkEffect.Type.CREEPER;
    };
  }

  private static List<Color> colors(List<Rgb> colors) {
    List<Color> out = new ArrayList<>(colors.size());
    for (Rgb color : colors) {
      out.add(Color.fromRGB(color.red(), color.green(), color.blue()));
    }
    return out;
  }
}
