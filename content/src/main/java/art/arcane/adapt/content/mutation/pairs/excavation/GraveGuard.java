package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Blocking, second ability: the first swing a grave mob you dug up makes at you is always caught as
 * a Perfect Guard while your shield is in your off hand, slowing and throwing it back.
 */
public final class GraveGuard extends PairAbility<GraveGuard.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_TRACKED = 1024;
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();
  private final Set<UUID> parried = ConcurrentHashMap.newKeySet();

  public GraveGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      HudStatus.cooldown(player, this, getConfig().graveCooldownMillis);
      Graves.raise(this, player, e.block().location(), true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || !player.uuid().equals(Graves.digger(attacker)) || !BlockingShields.isShield(player.inventory().offHand())
        || parried.contains(attacker.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, attacker, attacker.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    if (parried.size() >= MAX_TRACKED) {
      parried.clear();
    }
    parried.add(attacker.uuid());
    e.setCancelled(true);
    PlayerRef player = use.player();
    attacker.addEffect(EffectInstance.of(SLOWNESS, byLevel(getConfig().slowTicksByLevel, use.level()), 2));
    if (BindingPort.current().available()) {
      BlockingPerfectGuard.push(attacker, player.location(), getConfig().knockback);
      BlockingPerfectGuard.parryFlash(this, player);
      return Outcome.INSTANT;
    }
    Vec3 away = attacker.location().position().subtract(player.location().position()).withY(0D);
    if (away.lengthSquared() > 0.01D) {
      attacker.setVelocity(away.normalize().multiply(getConfig().knockback).withY(0.3D));
    }
    fx(player.eyeLocation(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.ITEM_SHIELD_BLOCK, 1F, 1.6F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("The first swing of a grave mob you dug up is caught by your off hand shield as a perfect guard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more grave mobs.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Ticks the parried mob is slowed at levels 1, 2 and 3.", impact = "Higher values hold it off longer.")
    int[] slowTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Speed the parry throws the mob back with.", impact = "Higher values throw it farther.")
    double knockback = 0.8D;
  }
}
