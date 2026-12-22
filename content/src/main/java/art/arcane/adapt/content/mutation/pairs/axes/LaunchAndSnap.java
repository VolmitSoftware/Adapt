package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Taming, second ability: creatures your Ground Smash launches are fair game. Your pets in reach leap and
 * bite them in the air, with Tame Damage's boost on the bite.
 */
public final class LaunchAndSnap extends PairAbility<LaunchAndSnap.Config> {
  private final Map<UUID, Integer> snapping = new ConcurrentHashMap<>();
  private final Map<UUID, Pin> pins = new ConcurrentHashMap<>();

  private record Pin(UUID owner, long ends, long ready) {
  }

  private final SmashLanding landing = new SmashLanding(this, this::launched);

  public LaunchAndSnap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    pins.clear();
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petRangeByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().biteByLevel, level), 2), 2);
    statLore(v, Format.duration(byLevel(getConfig().pinTicks, level) * 50L, 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void exploitPin(EntityDamageByEntityEvent hit) {
    if (pins.isEmpty() || hit.isCancelled() || AbilityDamage.dealing() || hit.cause() != DamageCause.ENTITY_ATTACK
        || !(hit.entity() instanceof LivingRef target) || target instanceof PlayerRef) {
      return;
    }
    Pin pin = pins.get(target.uuid());
    if (pin == null || pin.ends() <= AdaptApi.clock().tick()) {
      return;
    }
    PlayerRef owner = hit.damager() instanceof PlayerRef player ? player : Pets.biteOwner(hit);
    if (owner != null && pin.owner().equals(owner.uuid()) && eligible(owner, target)) {
      hit.setDamage(hit.damage() * (1D + getConfig().damageShare));
    }
  }

  private boolean eligible(PlayerRef owner, LivingRef target) {
    return getActiveLevel(owner) > 0 && getActiveDamageLevel(owner, target) > 0
        && (target instanceof PlayerRef || !TargetRules.claimed(target) && !TargetRules.isBoss(target, 100D))
        && TargetRules.harmable(this, owner, target) && !Mutations.farmed(owner, target);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void pin(EntityDamageByEntityEvent hit) {
    PlayerRef owner = Pets.biteOwner(hit);
    if (owner == null || !(hit.entity() instanceof LivingRef target) || hit.finalDamage() <= 0D
        || !eligible(owner, target)) {
      return;
    }
    SunderingCleave cleave = AxesKit.sunderingCleave(owner);
    long now = AdaptApi.clock().tick();
    Pin held = pins.get(target.uuid());
    if (cleave == null || cleave.stacks(owner, target) == 0 || held != null && held.ready() > now) {
      return;
    }
    boolean player = target instanceof PlayerRef;
    int ticks = player ? 20 : byLevel(getConfig().pinTicks, getActiveLevel(owner));
    int delay = Math.max(ticks, getConfig().lockoutTicks);
    Pin pin = new Pin(owner.uuid(), now + ticks, now + delay);
    UUID id = target.uuid();
    pins.put(id, pin);
    if (!AdaptApi.scheduler().runEntity(target, () -> pins.remove(id, pin), delay, () -> pins.remove(id, pin))) {
      pins.remove(id, pin);
      return;
    }
    target.addEffect(EffectInstance.of(Id.minecraft("slowness"), ticks, player ? 1 : 6));
    if (!player && target.hasAttribute(Attributes.JUMP_STRENGTH)) {
      AdaptAttributeService.get().applyTimed(target, getId().toString(), "pin", Attributes.JUMP_STRENGTH, -1D,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    boolean pets = !Pets.near(player, player.location(), byLevel(getConfig().petRangeByLevel, getActiveLevel(player))).isEmpty();
    if (!pets || !fire(player, null, player.location(), false, smash)) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
    snapping.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    snapping.put(use.player().uuid(), use.level());
    landing.smash(use.player(), use.center(), smash);
    return Outcome.INSTANT;
  }

  private void launched(PlayerRef player, List<LivingRef> hits) {
    Integer level = snapping.remove(player.uuid());
    if (level == null) {
      return;
    }
    Set<UUID> used = new HashSet<>();
    double multiplier = byLevel(getConfig().biteByLevel, level);
    for (LivingRef pet : Pets.near(player, player.location(), byLevel(getConfig().petRangeByLevel, level))) {
      LivingRef prey = hits.stream().filter((LivingRef hit) -> !used.contains(hit.uuid()) && hit.isValid() && !hit.isDead())
          .findFirst().orElse(null);
      if (prey == null) {
        break;
      }
      used.add(prey.uuid());
      Vec3 leap = prey.location().position().subtract(pet.location().position());
      if (leap.lengthSquared() > 1.0E-6D) {
        pet.setVelocity(leap.normalize().multiply(getConfig().leapSpeed).add(0D, getConfig().leapLift, 0D));
      }
      double bite = (pet.hasAttribute(Attributes.ATTACK_DAMAGE) ? pet.attributeValue(Attributes.ATTACK_DAMAGE)
          : getConfig().biteDamage) * multiplier;
      AdaptApi.scheduler().runEntity(prey, () -> AbilityDamage.deal(prey, bite, player), getConfig().biteDelayTicks);
    }
  }

  @ConfigDescription("Your pets leap at and bite the creatures your Ground Smash launches, with Tame Damage's boost.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you pets join from at levels 1, 2 and 3.", impact = "Higher values bring in pets from farther.")
    double[] petRangeByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Multiplier on each pet's bite at levels 1, 2 and 3.", impact = "Higher values make the bites hurt more.")
    double[] biteByLevel = {1.2D, 1.35D, 1.5D};
    @ConfigDoc(value = "Bite damage for a pet without an attack damage attribute.", impact = "Higher values make such bites hurt more.")
    double biteDamage = 3D;
    @ConfigDoc(value = "Leap speed toward the prey, in blocks per tick.", impact = "Higher values close the gap faster.")
    double leapSpeed = 0.9D;
    @ConfigDoc(value = "Upward speed of the leap.", impact = "Higher values reach higher prey.")
    double leapLift = 0.45D;
    @ConfigDoc(value = "Ticks between the leap and the bite.", impact = "Raise it if bites land before the pet arrives.")
    long biteDelayTicks = 4L;
    @ConfigDoc(value = "Ticks held down after a bite on a shredded mob at each level.", impact = "Higher values extend the opening.")
    int[] pinTicks = {30, 40, 50};
    @ConfigDoc(value = "Extra damage share for the owner and pack while the mob is pinned.", impact = "Higher values reward focus fire.")
    double damageShare = 0.25D;
    @ConfigDoc(value = "Ticks before the same target can be held again.", impact = "Higher values give the victim more time to escape.")
    int lockoutTicks = 160;
  }
}
