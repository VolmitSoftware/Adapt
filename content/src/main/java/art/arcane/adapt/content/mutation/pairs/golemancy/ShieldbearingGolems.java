package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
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
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Blocking, first ability: a Guardian golem near you with a shield in its home chest catches shots
 * meant for you and sends them back at the shooter, as Mirror Block does; each one wears the shield.
 */
public final class ShieldbearingGolems extends PairAbility<ShieldbearingGolems.Config> {
  /** The shot flies back on its next tick: the server deflects a refused arrow hit right after the damage event. */
  private static final long RETURN_DELAY_TICKS = 1L;
  private static final Id SHIELD = Id.minecraft("shield");
  private static final DataKey<Byte> RETURNED = DataKey.adapt("shieldbearer-returned", DataCodecs.BYTE);

  public ShieldbearingGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef owner) || !(e.damager() instanceof ProjectileRef shot)
        || !(shot.shooter() instanceof LivingRef shooter) || shooter.uuid().equals(owner.uuid()) || shot.data().hasAny(RETURNED.id())) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0 || ThreadLocalRandom.current().nextDouble() >= (shooter instanceof PlayerRef ? getConfig().playerShotChance : byLevel(getConfig().chanceByLevel, level))
        || bearer(owner, level) == null) {
      return;
    }
    fire(owner, shooter, owner.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef owner = use.player();
    LivingRef shooter = use.target();
    GolemHandle bearer = bearer(owner, use.level());
    if (e == null || shooter == null || bearer == null || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    InventoryRef chest = Golems.homeChest(bearer);
    if (chest == null || !wear(chest)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    shot.data().set(RETURNED, (byte) 1);
    Loc eye = owner.eyeLocation();
    Vec3 back = shooter.eyeLocation().position().subtract(eye.position());
    if (back.length() < 1.0E-3D) {
      return Outcome.INSTANT;
    }
    Vec3 heading = back.normalize();
    Vec3 velocity = heading.multiply(Math.max(getConfig().returnSpeed, shot.velocity().length()));
    shot.teleport(eye.add(heading.multiply(0.8D)), TeleportCause.PLUGIN).whenComplete((Boolean moved, Throwable failure) -> {
      if (failure == null && Boolean.TRUE.equals(moved)) {
        AdaptApi.scheduler().runEntity(shot, () -> {
          RangedProjectiles.redirect(shot, owner);
          shot.setVelocity(velocity);
          RangedProjectiles.resend(shot, owner);
          BoltPort.current().adopt(shot, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).trail(AdaptParticles.ARROW_WAKE.type()).build());
        }, RETURN_DELAY_TICKS);
      }
    });
    cue(bearer.entity().location().add(0, 1.2D, 0), new FxCue(GolemancyDeclarations.CUE_SHIELD_TOSS, FxArgs.builder()
            .vector("direction", bearer.entity().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        owner, (FxEmitter fx) -> fx.burst(Particles.CRIT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** The nearest Guardian within reach that keeps a shield in its home chest, or null. */
  private @Nullable GolemHandle bearer(PlayerRef owner, int level) {
    GolemHandle best = Golems.nearest(Golems.near(owner, byLevel(getConfig().radiusByLevel, level),
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN)), owner.location());
    if (best == null) {
      return null;
    }
    InventoryRef chest = Golems.homeChest(best);
    return chest != null && chest.first(SHIELD) >= 0 ? best : null;
  }

  /** Wears the first shield in the chest by one point; a shield worn out breaks. */
  private boolean wear(InventoryRef chest) {
    int slot = chest.first(SHIELD);
    if (slot < 0) {
      return false;
    }
    ItemRef shield = chest.item(slot);
    int damage = shield.damage() + getConfig().wearPerShot;
    if (shield.maxDamage() > 0 && damage >= shield.maxDamage()) {
      chest.clear(slot);
    } else {
      shield.setDamage(damage);
      chest.setItem(slot, shield);
    }
    return true;
  }

  @ConfigDescription("Guardian golems with a shield in their home chest catch shots meant for you and send them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a shield-bearing Guardian covers you at levels 1, 2 and 3.", impact = "Higher values cover you from farther Guardians.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Chance a shot at you is caught and sent back at levels 1, 2 and 3. 1 is every shot.", impact = "Higher values return more shots.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
    @ConfigDoc(value = "Chance a shot from another player is caught and sent back, at every level.", impact = "Higher values leave player archers fewer windows.")
    double playerShotChance = 1D / 3D;
    @ConfigDoc(value = "Durability a shield loses for each shot it returns.", impact = "Higher values wear shields out faster.")
    int wearPerShot = 1;
    @ConfigDoc(value = "Smallest speed a returned shot flies back at.", impact = "Higher values send shots back faster.")
    double returnSpeed = 1.2D;
  }
}
