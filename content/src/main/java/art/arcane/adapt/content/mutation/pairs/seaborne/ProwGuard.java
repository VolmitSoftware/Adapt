package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Seaborne leading Blocking, third ability: a shield in the off hand blocks tridents and beams from ahead while you swim. */
public final class ProwGuard extends PairAbility<ProwGuard.Config> {
  private static final Set<Id> BEAMERS = Set.of(Id.minecraft("guardian"), Id.minecraft("elder_guardian"));

  public ProwGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arcByLevel, level), 0) + "°", 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isSwimming() || !BlockingShields.isShield(player.inventory().offHand())) {
      return;
    }
    int level = getActiveLevel(player);
    EntityRef source = source(e.damager());
    if (level <= 0 || source == null || !ahead(player, source, byLevel(getConfig().arcByLevel, level))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setCancelled(true);
    player.damageEquipment(EquipmentSlot.OFF_HAND, getConfig().durabilityPerBlock);
    Vec3 look = player.eyeLocation().direction().normalize();
    Loc face = player.eyeLocation().add(look.x() * 0.7D, look.y() * 0.7D - 0.2D, look.z() * 0.7D);
    EntityRef source = source(e.damager());
    Vec3 back = source == null ? look.multiply(3D)
        : source.location().position().subtract(face.position());
    double reach = Math.min(6D, Math.sqrt(back.lengthSquared()));
    Vec3 toward = back.lengthSquared() < 1.0E-6D ? look.multiply(reach) : back.normalize().multiply(reach);
    cue(face, new FxCue(SeaborneDeclarations.Cues.PROW_GUARD, FxArgs.builder()
            .number("dx", toward.x()).number("dy", toward.y()).number("dz", toward.z())
            .flag("beam", source != null && BEAMERS.contains(source.type())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.BUBBLE, 10, 0D, 0D, 0D, 0.4D, 0.05D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.1F));
    return Outcome.INSTANT;
  }

  private static EntityRef source(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof PlayerRef ? null : projectile;
    }
    return BEAMERS.contains(damager.type()) ? damager : null;
  }

  private static boolean ahead(PlayerRef player, EntityRef source, double arcDegrees) {
    Vec3 look = player.eyeLocation().direction().normalize();
    Vec3 toward = source.location().position().subtract(player.location().position()).normalize();
    return look.dot(toward) >= Math.cos(Math.toRadians(arcDegrees / 2D));
  }

  @ConfigDescription("While you swim with a shield in your off hand, tridents, other mob projectiles and guardian beams from ahead are blocked by it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the front arc that is guarded at levels 1, 2 and 3, in degrees.", impact = "Higher values block hits from wider angles.")
    double[] arcByLevel = {60D, 90D, 120D};
    @ConfigDoc(value = "Shield durability each block costs.", impact = "Higher values wear the shield faster.")
    int durabilityPerBlock = 2;
  }
}
