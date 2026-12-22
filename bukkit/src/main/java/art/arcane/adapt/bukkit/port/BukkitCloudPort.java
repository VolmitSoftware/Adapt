package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.bukkit.platform.BukkitResolve;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.ArrayList;
import java.util.List;

/** Area effect clouds through Bukkit's {@link AreaEffectCloud}. */
public final class BukkitCloudPort implements CloudPort {
  @Override
  public boolean available() {
    return true;
  }

  @Override
  public double radius(EntityRef cloud) {
    AreaEffectCloud handle = cloud(cloud);
    return handle == null ? 0.0D : handle.getRadius();
  }

  @Override
  public void setRadius(EntityRef cloud, double radius) {
    AreaEffectCloud handle = cloud(cloud);
    if (handle != null && Double.isFinite(radius)) {
      handle.setRadius((float) Math.max(0.0D, radius));
    }
  }

  @Override
  public void setRadiusPerTick(EntityRef cloud, double perTick) {
    AreaEffectCloud handle = cloud(cloud);
    if (handle != null && Double.isFinite(perTick)) {
      handle.setRadiusPerTick((float) perTick);
    }
  }

  @Override
  public int durationTicks(EntityRef cloud) {
    AreaEffectCloud handle = cloud(cloud);
    return handle == null ? 0 : handle.getDuration();
  }

  @Override
  public void setDurationTicks(EntityRef cloud, int ticks) {
    AreaEffectCloud handle = cloud(cloud);
    if (handle != null) {
      handle.setDuration(Math.max(0, ticks));
    }
  }

  @Override
  public PotionContents contents(EntityRef cloud) {
    AreaEffectCloud handle = cloud(cloud);
    if (handle == null) {
      return PotionContents.EMPTY;
    }
    List<EffectInstance> effects = new ArrayList<>();
    for (PotionEffect effect : handle.getCustomEffects()) {
      effects.add(EffectInstance.of(BukkitResolve.id(effect.getType()),
              effect.isInfinite() ? EffectInstance.INFINITE : effect.getDuration(), effect.getAmplifier())
          .withAmbient(effect.isAmbient()).withParticles(effect.hasParticles()).withIcon(effect.hasIcon()));
    }
    PotionType base = handle.getBasePotionType();
    Color color = handle.getColor();
    PotionContents contents = PotionContents.of(base == null ? null : BukkitResolve.id(base)).withCustomEffects(effects);
    return color == null ? contents : contents.withColor(new Rgb(color.getRed(), color.getGreen(), color.getBlue()));
  }

  @Override
  public EntityRef spawnCloud(Loc at, PotionContents contents, double radius, int durationTicks, EntityRef source) {
    Location location = at == null ? null : BukkitRefs.location(at);
    World world = location == null ? null : location.getWorld();
    if (world == null || contents == null || durationTicks <= 0 || !Double.isFinite(radius) || radius <= 0.0D) {
      return null;
    }
    Entity thrower = source == null ? null : BukkitRefs.entity(source);
    AreaEffectCloud cloud = world.spawn(location, AreaEffectCloud.class, (AreaEffectCloud fresh) -> {
      fresh.setRadius((float) radius);
      fresh.setDuration(durationTicks);
      fresh.setRadiusPerTick((float) (-radius / durationTicks));
      fresh.setWaitTime(0);
      if (contents.potion() != null) {
        fresh.setBasePotionType(BukkitResolve.potion(contents.potion()));
      }
      for (EffectInstance effect : contents.customEffects()) {
        PotionEffectType type = BukkitResolve.effect(effect.type());
        if (type != null) {
          int duration = effect.isInfinite() ? PotionEffect.INFINITE_DURATION : effect.durationTicks();
          fresh.addCustomEffect(new PotionEffect(type, duration, effect.amplifier(), effect.ambient(), effect.particles(),
              effect.icon()), true);
        }
      }
      Rgb color = contents.color();
      if (color != null) {
        fresh.setColor(Color.fromRGB(color.red(), color.green(), color.blue()));
      }
      if (thrower instanceof ProjectileSource projectileSource) {
        fresh.setSource(projectileSource);
      }
    });
    return cloud == null || !cloud.isValid() ? null : BukkitRefs.entity(cloud);
  }

  private static AreaEffectCloud cloud(EntityRef cloud) {
    return cloud != null && BukkitRefs.entity(cloud) instanceof AreaEffectCloud handle ? handle : null;
  }
}
