package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor.Interception;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Blocking, first ability: a shot a pet takes for you flies back at the shooter as your own projectile,
 * harder than it came. Shots from natural mobs and players also put durability back on your shield, and a shooter hit
 * twice by returned shots in a short while is pinned with Slowness.
 */
public final class LivingShields extends InterceptAbility<LivingShields.Config> {
  private static final Id SPARK = Id.minecraft("glowstone_dust");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  /** Returned shots in flight, by projectile id. */
  private final Map<UUID, Returned> returned = new ConcurrentHashMap<>();
  /** Owner, then struck creature, then when a returned shot of the owner last hit it. */
  private final Map<UUID, Map<UUID, Long>> struckAt = playerState();

  public LivingShields(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(BloodBond.ID, MirrorGuard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().repairByLevel, level), 2);
    statLore(v, Format.duration(getConfig().pinTicks * 50D, 1), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    returned.clear();
    struckAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOW)
  public void scale(EntityDamageByEntityEvent e) {
    Returned back = returned.get(e.damager().uuid());
    if (back != null && !e.isCancelled()) {
      e.setDamage(e.damage() * back.factor());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    Returned back = returned.get(e.damager().uuid());
    if (back == null || e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    returned.remove(e.damager().uuid());
    long now = AdaptApi.clock().millis();
    Map<UUID, Long> hits = struckAt.computeIfAbsent(back.owner(), (UUID owner) -> new ConcurrentHashMap<>());
    hits.values().removeIf((Long at) -> now - at > getConfig().pinWindowMillis);
    if (hits.remove(victim.uuid()) == null) {
      hits.put(victim.uuid(), now);
      return;
    }
    victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
    cue(victim.location().add(0D, victim.height() * 0.5D, 0D), new FxCue(TamingDeclarations.CUE_LIVING_SHIELDS,
            FxArgs.builder().text("kind", "pin").build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        AdaptApi.platform().host().player(back.owner()),
        (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_SHIELD_BLOCK, 0.4F, 0.8F));
  }

  @Override
  protected Outcome defend(BlockUse use, Interception hit) {
    LivingRef pet = hit.pet();
    PlayerRef player = use.player();
    ProjectileRef shot = hit.shot();
    if (shot == null || returned.containsKey(shot.uuid())) {
      return Outcome.MISSED;
    }
    double factor = byLevel(getConfig().damageByLevel, use.level());
    EntityRef source = shot.shooter();
    boolean sent;
    boolean repairs = false;
    if (source instanceof LivingRef shooter && !shooter.uuid().equals(player.uuid())) {
      sent = ProjectileReturn.reverse(this, shot, player, shooter, 1D);
      repairs = sent && !Mutations.farmed(player, shooter);
    } else {
      sent = turnBack(shot, player);
    }
    if (!sent) {
      return Outcome.MISSED;
    }
    hit.reflect();
    returned.put(shot.uuid(), new Returned(player.uuid(), factor));
    if (repairs && mend(player, byLevel(getConfig().repairByLevel, use.level()))) {
      GuardFx.flyIn(AdaptApi.platform().host().items().create(SPARK, 1), pet.location().add(0, 1, 0), player);
    }
    Vec3 flight = shot.velocity();
    cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_LIVING_SHIELDS,
            FxArgs.builder().text("kind", "return").vector("direction", flight).flag("repair", repairs).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.chord(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.1F, Sounds.ENTITY_ARROW_SHOOT, 0.5F, 1.2F));
    return Outcome.QUIET;
  }

  /** A shot with no living shooter, such as a dispenser's, goes straight back the way it came. */
  private boolean turnBack(ProjectileRef shot, PlayerRef player) {
    if (!shot.isValid() || shot.isDead() || shot.isInBlock() || returned.containsKey(shot.uuid())) {
      return false;
    }
    Vec3 back = shot.velocity().multiply(-1D);
    if (back.lengthSquared() < 1.0E-6D) {
      return false;
    }
    RangedProjectiles.redirect(shot, player);
    shot.setVelocity(back.normalize().multiply(Math.max(ProjectileReturn.MIN_SPEED, back.length())));
    return true;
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

  private record Returned(UUID owner, double factor) {
  }

  @ConfigDescription("A shot a pet takes for you flies back at the shooter harder than it came and mends your shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of the returned shot as a share of its own, at levels 1, 2 and 3.", impact = "Higher values make returned shots hit harder.")
    double[] damageByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Shield durability put back per shot from a natural mob or player, at levels 1, 2 and 3.", impact = "Higher values mend your shield more.")
    int[] repairByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks a pinned shooter is slowed.", impact = "Higher values hold the shooter longer.")
    int pinTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of the pin. 2 is Slowness III.", impact = "Higher values slow the shooter more.")
    int pinAmplifier = 2;
    @ConfigDoc(value = "Time within which a second returned shot on the same creature pins it, in milliseconds.", impact = "Higher values make the pin easier to earn.")
    long pinWindowMillis = 5_000L;
  }
}
