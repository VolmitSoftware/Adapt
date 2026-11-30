package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Blocking, first ability: sprinting with a shield in your off hand catches shots from behind on the
 * shield without raising it, sometimes sending them back at the shooter, for the wear a normal block costs.
 */
public final class KiteShield extends PairAbility<KiteShield.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id ARROW = Id.minecraft("arrow");

  public KiteShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arcDegreesByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().reflectByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || !player.isSprinting() || !SHIELD.equals(player.inventory().offHand().type())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0 && fromBehind(player, origin(shot), byLevel(getConfig().arcDegreesByLevel, level))) {
      fire(player, shot.shooter(), player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    ItemRef shield = player.inventory().offHand();
    player.damageEquipment(EquipmentSlot.OFF_HAND, 1 + (int) Math.floor(e.damage()));
    fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 6, 0.3D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.1F);
    EntityRef shooter = use.target();
    if (shooter != null && shooter.isValid() && !shield.isEmpty()
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().reflectByLevel, use.level())) {
      Vec3 toward = shooter.location().position().add(0D, shooter.height() / 2D, 0D)
          .subtract(player.eyeLocation().position());
      if (toward.lengthSquared() > 1.0E-4D) {
        Vec3 velocity = toward.normalize().multiply(getConfig().reflectSpeed);
        player.launchProjectile(ARROW, (ProjectileRef arrow) -> arrow.setVelocity(velocity));
      }
    }
    return Outcome.INSTANT;
  }

  private static Loc origin(ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    return shooter != null ? shooter.location() : shot.location().add(shot.velocity().multiply(-4D));
  }

  /** Whether {@code from} lies within the rear arc of {@code degrees} behind where the player faces. */
  private static boolean fromBehind(PlayerRef player, Loc from, double degrees) {
    Vec3 facing = player.location().direction().withY(0D);
    Vec3 toward = from.position().subtract(player.location().position()).withY(0D);
    if (facing.lengthSquared() <= 1.0E-4D || toward.lengthSquared() <= 1.0E-4D) {
      return false;
    }
    double cos = facing.normalize().dot(toward.normalize());
    return cos <= -Math.cos(Math.toRadians(degrees / 2D));
  }

  @ConfigDescription("Sprinting with a shield in the off hand blocks shots from behind and sometimes sends them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the rear arc the shield covers at levels 1, 2 and 3, in degrees.", impact = "Higher values catch more shots from the sides.")
    double[] arcDegreesByLevel = {90D, 120D, 150D};
    @ConfigDoc(value = "Chance a caught shot is sent back at levels 1, 2 and 3.", impact = "Higher values punish more archers.")
    double[] reflectByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Speed of a sent back arrow, in blocks per tick.", impact = "Higher values make returned arrows faster.")
    double reflectSpeed = 1.6D;
  }
}
