package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Rift, third ability: an ender pearl that hits a mob lands you behind it, facing it, with no pearl
 * damage, and your next hit on it within a short window multiplies your weapon's damage enchantments. A pearl that hits a
 * player lands as usual and arms a smaller opener.
 */
public final class PearlStrike extends PairAbility<PearlStrike.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  private final Map<UUID, Opener> openers = playerState();
  private final Map<UUID, Long> struckAt = new ConcurrentHashMap<>();

  public PearlStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 2);
    statLore(v, onOff(level >= getConfig().critAtLevel), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (e.isCancelled() || !pearl.isValid() || !ENDER_PEARL.equals(pearl.type()) || !(e.hitEntity() instanceof LivingRef target)
        || !(pearl.shooter() instanceof PlayerRef player) || target.uuid().equals(player.uuid())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, pearl.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent hit = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (hit == null || !(hit.hitEntity() instanceof LivingRef target) || !strikable(player, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double multiplier = byLevel(getConfig().multiplierByLevel, level);
    if (target instanceof PlayerRef) {
      arm(player, target, Math.min(multiplier, getConfig().playerMultiplier), false);
      return Outcome.QUIET;
    }
    Loc spot = behind(player, target);
    if (spot == null) {
      return Outcome.MISSED;
    }
    hit.setCancelled(true);
    hit.projectile().remove();
    arm(player, target, multiplier, level >= getConfig().critAtLevel);
    AdaptApi.scheduler().runEntity(player, () -> {
      player.teleport(spot, TeleportCause.ENDER_PEARL);
      player.setFallDistance(0F);
    });
    arrivalFx(player, target);
    return Outcome.QUIET;
  }

  private boolean strikable(PlayerRef player, LivingRef target) {
    Long last = struckAt.get(target.uuid());
    return !(last != null && AdaptApi.clock().millis() - last < getConfig().perTargetMillis) && target.isValid()
        && !target.isDead() && TargetRules.harmable(this, player, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  /** The spot behind the creature, facing it, that Rift admits and that has room to stand; null lands the pearl as vanilla. */
  private @Nullable Loc behind(PlayerRef player, LivingRef target) {
    Loc at = target.location();
    Vec3 facing = at.direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      facing = at.position().subtract(player.location().position()).withY(0D);
    }
    if (facing.lengthSquared() < 1.0E-6D) {
      return null;
    }
    facing = facing.normalize();
    Vec3 spot = at.position().subtract(facing.multiply(getConfig().behindBlocks));
    float yaw = (float) Math.toDegrees(Math.atan2(-facing.x(), facing.z()));
    Loc arrival = Loc.of(at.world(), spot).withRotation(yaw, 0F);
    if (!RiftBlinkPath.isSafeDestination(arrival, player.height())) {
      return null;
    }
    Loc admitted = RiftBlink.admitPredicted(this, player, player.location(), arrival);
    return admitted != null && admitted.sameWorld(arrival) ? admitted.withRotation(yaw, 0F) : null;
  }

  private void arm(PlayerRef player, LivingRef target, double multiplier, boolean crit) {
    long now = AdaptApi.clock().millis();
    if (struckAt.size() > getConfig().maxTracked) {
      struckAt.values().removeIf((Long at) -> now - at > getConfig().perTargetMillis);
    }
    struckAt.put(target.uuid(), now);
    openers.put(player.uuid(), new Opener(target.uuid(), now + getConfig().windowMillis, multiplier, crit));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.entity() instanceof LivingRef target) || AbilityDamage.fixed(e) || AbilityDamage.dealing()) {
      return;
    }
    Opener opener = openers.get(player.uuid());
    if (opener == null) {
      return;
    }
    if (AdaptApi.clock().millis() > opener.expires()) {
      openers.remove(player.uuid());
      return;
    }
    if (!opener.target().equals(target.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    openers.remove(player.uuid());
    ItemRef weapon = player.inventory().mainHand();
    double damage = e.damage() + (opener.multiplier() - 1D) * EnchantBoost.damageBonus(weapon, target);
    if (opener.crit() && !CritMarks.isCritical(e)) {
      damage *= getConfig().critMultiplier;
      CritMarks.mark(e);
    }
    e.setDamage(damage);
    hitFx(player, target, opener.crit());
  }

  private void arrivalFx(PlayerRef player, LivingRef target) {
    Vec3 toward = target.location().position().subtract(player.location().position()).withY(0D);
    EnchantingCues.play(this, player, EnchantingDeclarations.CUE_PEARL_STRIKE,
        FxArgs.builder().vector("toward", toward.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : toward.normalize())
            .integer("ticks", (int) (getConfig().windowMillis / 50L)).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.PORTAL, 16, 0D, 1D, 0D, 0.5D, 0.4D)
            .particle(Particles.ENCHANT, 8, 0D, 1D, 0D, 0.5D, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
  }

  private void hitFx(PlayerRef player, LivingRef target, boolean crit) {
    Loc contact = FxAnchors.contact(target, player.location());
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_PEARL_STRIKE_HIT, FxArgs.builder().flag("crit", crit).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.2D, 0.3D)
            .particle(Particles.ENCHANT, 6, 0D, 0.2D, 0D, 0.2D, 0.2D)
            .sound(Sounds.ITEM_TRIDENT_HIT, 0.7F, 1.1F));
  }

  @Override
  public void unregister() {
    struckAt.clear();
    super.unregister();
  }

  private record Opener(UUID target, long expires, double multiplier, boolean crit) {
  }

  @ConfigDescription("An ender pearl that hits a creature lands you behind it, and your next hit multiplies your weapon's enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times the weapon's damage enchantment bonus the opening hit deals at levels 1, 2 and 3.", impact = "Higher values make the opener hit harder.")
    double[] multiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Most the opener multiplies the bonus against a player.", impact = "Higher values make the opener stronger in PvP.")
    double playerMultiplier = 1.5D;
    @ConfigDoc(value = "Milliseconds after the pearl in which the opening hit counts.", impact = "Higher values give more time to strike.")
    long windowMillis = 2000L;
    @ConfigDoc(value = "Milliseconds before the same creature can be struck this way again.", impact = "Lower values let one creature be opened more often.")
    long perTargetMillis = 4000L;
    @ConfigDoc(value = "Blocks behind the creature you land.", impact = "Higher values land you farther back.")
    double behindBlocks = 1.5D;
    @ConfigDoc(value = "Lowest level at which the opening hit is also a critical.", impact = "Lower values bring the critical earlier.")
    int critAtLevel = 3;
    @ConfigDoc(value = "Damage multiplier of the critical.", impact = "Higher values make the critical hit harder.")
    double critMultiplier = 1.5D;
    @ConfigDoc(value = "Most creatures remembered as recently struck before the oldest are dropped.", impact = "Higher values remember more creatures.")
    int maxTracked = 1024;
  }
}
