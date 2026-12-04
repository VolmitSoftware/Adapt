package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/**
 * Taming leading Blocking, first ability: a pet that takes a shot for you sends it back at the shooter, as Mirror Guard
 * returns a shot, and each save puts durability back on your shield.
 */
public final class LivingShields extends PairAbility<LivingShields.Config> {
  private static final Id SPARK = Id.minecraft("glowstone_dust");
  public LivingShields(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(BloodBond.ID, BlockingMirrorBlock.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().durabilityByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!PetEvents.intercepted(e) || getActiveLevel((PlayerRef) e.entity()) <= 0 || PetEvents.level(BlockingMirrorBlock.ID, (PlayerRef) e.entity()) <= 0) {
      return;
    }
    LivingRef pet = PetEvents.interceptor((PlayerRef) e.entity());
    if (pet != null) {
      fire((PlayerRef) e.entity(), null, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = PetEvents.interceptor(use.player());
    PlayerRef player = use.player();
    if (e == null || pet == null || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    boolean landed = false;
    if (shot.shooter() instanceof LivingRef shooter && shooter != player && shot.isValid()
        && shooter.location().sameWorld(pet.location())) {
      Vec3 aim = shooter.location().add(0, shooter.height() * 0.6D, 0).position().subtract(pet.location().add(0, 1, 0).position());
      if (aim.lengthSquared() > 1.0E-4D) {
        Vec3 direction = aim.normalize();
        double speed = Math.max(0.5D, shot.velocity().length()) * byLevel(getConfig().speedShareByLevel, use.level());
        Loc from = pet.location().add(direction.x(), 1D, direction.z());
        RangedProjectiles.redirect(shot, player);
        Optional<Bolt> bolt = BoltPort.current().adopt(shot, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).build());
        if (bolt.isPresent()) {
          bolt.get().steer(direction.multiply(speed));
        } else {
          shot.teleport(from, TeleportCause.PLUGIN);
          shot.setVelocity(direction.multiply(speed));
        }
        landed = true;
      }
    }
    boolean mended = mend(player, byLevel(getConfig().durabilityByLevel, use.level()));
    if (mended) {
      GuardFx.flyIn(AdaptApi.platform().host().items().create(SPARK, 1), pet.location().add(0, 1, 0), player);
    }
    landed |= mended;
    if (landed) {
      cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_SHIELD_MEND, FxArgs.EMPTY),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean mend(PlayerRef player, int amount) {
    for (EquipmentSlot hand : new EquipmentSlot[]{EquipmentSlot.OFF_HAND, EquipmentSlot.MAIN_HAND}) {
      ItemRef shield = hand == EquipmentSlot.OFF_HAND ? player.inventory().offHand() : player.inventory().mainHand();
      if (BlockingShields.isShield(shield) && shield.damage() > 0) {
        shield.setDamage(Math.max(0, shield.damage() - amount));
        if (hand == EquipmentSlot.OFF_HAND) {
          player.inventory().setOffHand(shield);
        } else {
          player.inventory().setMainHand(shield);
        }
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("A pet taking a shot for you sends it back and mends your shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed of the returned shot as a share of its own, at levels 1, 2 and 3.", impact = "Higher values return shots harder.")
    double[] speedShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Shield durability put back per save at levels 1, 2 and 3.", impact = "Higher values mend your shield more.")
    int[] durabilityByLevel = {2, 3, 4};
  }
}
