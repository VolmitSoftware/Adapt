package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Taming, third ability: pets escape in squid ink and cats bring a catch of their own. */
public final class ShipsCat extends PairAbility<ShipsCat.Config> {
  private static final Id CAT = Id.minecraft("cat");

  private static final Id BLIND = Id.minecraft("blindness");
  private static final Id SPEED = Id.minecraft("speed");
  private final Map<UUID, Map<UUID, Long>> rescues = playerState();
  private final Map<UUID, Map<UUID, Long>> ink = playerState();
  private final Map<UUID, Long> gifts = playerState();

  public ShipsCat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().radius, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50L), 2);
    statLore(v, Format.pc(byLevel(getConfig().packBonusByLevel, level), 0), 3);
    statLore(v, Format.duration(byLevel(getConfig().rescueMillisByLevel, level)), 4);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0
        || gifts.getOrDefault(player.uuid(), 0L) > AdaptApi.clock().millis()) {
      return;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().radius)) {
      if (CAT.equals(nearby.type()) && player.uuid().equals(nearby.tameOwner())) {
        fire(player, null, nearby.location(), false, nearby);
        return;
      }
    }
  }

  private static final Id CARRIED = LayerLook.declare(Id.adapt("seaborne/carried_catch"), LayerLook.item(LayerLook.Anchor.MOUTH));
  private static final int CARRY_TICKS = 32;

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof MobRef victim) || AbilityDamage.dealing()) {
      return;
    }
    UUID attackerOwner = e.damager().tameOwner();
    if (attackerOwner != null && marked(attackerOwner, victim.uuid())) {
      PlayerRef owner = AdaptApi.platform().host().player(attackerOwner);
      int level = owner == null || !owner.isOnline() ? 0 : getActiveLevel(owner);
      if (level > 0 && victim.hasEffect(BLIND) && SeaborneKit.strikeable(owner, victim) && canPVE(owner, victim)) {
        e.setDamage(e.damage() * (1D + byLevel(getConfig().packBonusByLevel, level)));
      }
      return;
    }
    UUID id = victim.tameOwner();
    if (id == null || !(e.causingEntity() instanceof MobRef attacker) || !enemy(attacker)
        || e.finalDamage() <= 0D || victim.health() - e.finalDamage() > victim.maxHealth() * getConfig().threshold) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(id);
    if (owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0
        || !victim.location().sameWorld(owner.location())
        || victim.location().distanceSquared(owner.location()) > getConfig().leash * getConfig().leash
        || !SeaborneKit.strikeable(owner, attacker) || !canPVE(owner, attacker)) {
      return;
    }
    Map<UUID, Long> pack = rescues.computeIfAbsent(id, ignored -> new ConcurrentHashMap<>());
    long now = AdaptApi.clock().millis();
    pack.values().removeIf(until -> until <= now);
    if (!pack.containsKey(victim.uuid())) {
      fire(owner, null, victim.location(), false, new Rescue(victim, e));
    }
  }

  private static boolean enemy(MobRef mob) {
    return mob.tameOwner() == null && (mob.has(EntityTrait.MONSTER) || mob.has(EntityTrait.ENEMY));
  }

  private boolean marked(UUID owner, UUID foe) {
    Map<UUID, Long> marked = ink.get(owner);
    return marked != null && marked.getOrDefault(foe, 0L) > AdaptApi.clock().millis();
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityTargetEvent e) {
    UUID owner = e.target() == null ? null : e.target().tameOwner();
    if (owner != null && marked(owner, e.entity().uuid())) {
      e.setCancelled(true);
    }
  }

  private Outcome escape(BlockUse use, Rescue rescue) {
    PlayerRef owner = use.player();
    MobRef pet = rescue.pet();
    Config c = getConfig();
    int ticks = byLevel(c.blindTicksByLevel, use.level());
    long now = AdaptApi.clock().millis();
    rescues.get(owner.uuid()).put(pet.uuid(), now + byLevel(c.rescueMillisByLevel, use.level()));
    Map<UUID, Long> marked = ink.computeIfAbsent(owner.uuid(), ignored -> new ConcurrentHashMap<>());
    marked.values().removeIf(until -> until <= now);
    rescue.hit().setCancelled(true);
    double range = byLevel(c.radiusByLevel, use.level()) + (pet.isInWater() ? 1D : 0D);
    for (LivingRef nearby : SeaborneKit.around(owner, pet.location(), range)) {
      if (nearby instanceof MobRef foe && enemy(foe) && SeaborneKit.strikeable(owner, foe) && canPVE(owner, foe)) {
        marked.put(foe.uuid(), now + ticks * 50L);
        AdaptApi.scheduler().runEntity(foe, () -> {
          foe.addEffect(EffectInstance.of(BLIND, ticks, 0));
          if (foe.target() != null && owner.uuid().equals(foe.target().tameOwner())) {
            LoseTarget.dropOwned(foe);
          }
        });
      }
    }
    pet.addEffect(EffectInstance.of(SPEED, ticks, 1));
    pet.setTarget(null);
    pet.pathTo(owner.location(), 1.5D);
    fx(pet.location().add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
        .particle(Particles.SQUID_INK, 12, 0D, 0D, 0D, 0.55D, 0.03D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.45F, 0.8F);
    return Outcome.INSTANT;
  }

  private record Rescue(MobRef pet, EntityDamageByEntityEvent hit) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Rescue rescue = context(Rescue.class);
    if (rescue != null) {
      return escape(use, rescue);
    }
    LivingRef cat = context(LivingRef.class);
    if (cat == null) {
      return Outcome.MISSED;
    }
    gifts.put(use.player().uuid(), AdaptApi.clock().millis() + byLevel(getConfig().giftMillisByLevel, use.level()));
    Id fish = ThreadLocalRandom.current().nextDouble() < 0.6D ? Id.minecraft("cod") : Id.minecraft("salmon");
    if (LayerPort.current().available() && cat instanceof MobRef walker) {
      ItemRef carried = SeaborneKit.item(fish, 1);
      LayerPort.current().show(cat, LayerSpec.of(CARRIED).item(carried).forTicks(CARRY_TICKS));
      walker.pathTo(use.player().location(), 1.1D);
      AdaptApi.scheduler().runEntity(cat, () -> {
        LayerPort.current().hide(cat, CARRIED);
        cat.world().dropItemNaturally(cat.location().position(), carried);
      }, CARRY_TICKS);
      return Outcome.INSTANT;
    }
    cat.world().dropItemNaturally(cat.location().position(), SeaborneKit.item(fish, 1));
    cue(cat.location().add(0D, 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.CAT_GIFT, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 2, 0D, 0.3D, 0D, 0.3D, 0D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.5F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Pets escape a dangerous hit in squid ink. Your pack deals extra damage to blinded foes and fishing cats bring an extra catch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your cat must be while you fish, in blocks.", impact = "Higher values let cats help from farther.")
    double radius = 8D;

    @ConfigDoc(value = "Minimum time between gifts from a fishing cat at each level.", impact = "Lower values give more fish.")
    long[] giftMillisByLevel = {60_000L, 45_000L, 30_000L};
    @ConfigDoc(value = "Health fraction after an incoming hit that triggers a rescue.", impact = "Higher values save pets earlier.")
    double threshold = 0.4D;
    @ConfigDoc(value = "Farthest distance from the owner for an ink rescue.", impact = "Higher values protect more distant pets.")
    double leash = 24D;
    @ConfigDoc(value = "Radius of an ink burst at each level, plus one block in water.", impact = "Higher values blind more attackers.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Ticks the ink protects the pack.", impact = "Higher values give pets more time to retreat.")
    int[] blindTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Extra pet damage against enemies caught in the ink.", impact = "Higher values strengthen the counterattack.")
    double[] packBonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Minimum milliseconds between rescues of the same pet.", impact = "Lower values save pets more often.")
    long[] rescueMillisByLevel = {30_000L, 24_000L, 18_000L};
  }
}
