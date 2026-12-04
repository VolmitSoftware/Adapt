package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Blocking, second ability: wolves wearing wolf armor hold their ground like Bastion Stance; hits from
 * the front hurt them less and do not knock them back.
 */
public final class ShieldHound extends PairAbility<ShieldHound.Config> {
  private static final Id WOLF = Id.minecraft("wolf");
  private final Map<UUID, Long> braced = new ConcurrentHashMap<>();

  public ShieldHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_horse_armor"));
    requires(BlockingBastionStance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    braced.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !WOLF.equals(e.entity().type())) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    LivingRef wolf = (LivingRef) e.entity();
    if (owner == null || !armored(wolf) || !facing(wolf, e.damager()) || getActiveLevel(owner) <= 0
        || PetEvents.level(BlockingBastionStance.ID, owner) <= 0) {
      return;
    }
    fire(owner, null, wolf.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    Long at = braced.get(e.entity().uuid());
    if (at != null && System.currentTimeMillis() - at <= getConfig().braceMillis) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level())));
    long now = System.currentTimeMillis();
    braced.put(e.entity().uuid(), now);
    GuardFx.layer(e.entity(), LayerSpec.of(TamingDeclarations.LAYER_BRACED).forTicks((int) (getConfig().braceMillis / 50L)));
    if (braced.size() > 256) {
      braced.values().removeIf((Long at) -> now - at > getConfig().braceMillis);
    }
    cue(e.entity().location().add(0, 0.6D, 0), new FxCue(TamingDeclarations.CUE_HOUND_BRACE,
            FxArgs.builder().vector("direction",
                e.damager().location().position().subtract(e.entity().location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 4, 0.2D));
    return Outcome.INSTANT;
  }

  private static boolean armored(LivingRef wolf) {
    ItemRef body = wolf.equipment(EquipmentSlot.BODY);
    return body != null && !body.isEmpty();
  }

  private boolean facing(LivingRef wolf, EntityRef damager) {
    EntityRef source = damager instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : damager;
    Vec3 toward = source.location().position().subtract(wolf.location().position()).withY(0);
    Vec3 look = wolf.location().direction().withY(0);
    if (toward.lengthSquared() < 1.0E-4D || look.lengthSquared() < 1.0E-4D) {
      return false;
    }
    return toward.normalize().dot(look.normalize()) >= getConfig().frontCosine;
  }

  @ConfigDescription("Wolves in wolf armor take less damage from the front and are not knocked back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a frontal hit taken off at levels 1, 2 and 3.", impact = "Higher values make armored wolves tougher.")
    double[] reductionByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Cosine of the widest angle from the wolf's facing that counts as the front. 0.5 is 60 degrees.", impact = "Lower values widen the guarded front.")
    double frontCosine = 0.5D;
    @ConfigDoc(value = "How long after a guarded hit knockback is cancelled, in milliseconds.", impact = "Higher values cover late knockback.")
    long braceMillis = 250L;
  }
}
