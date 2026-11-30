package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Swords, third ability: an Hourglass Guard save arms a riposte at once, and that riposte also
 * carries Executioner's Edge's bonus.
 */
public final class LastSecondParry extends GuardSave<LastSecondParry.Config> {
  private final Map<UUID, Long> armedUntil = new ConcurrentHashMap<>();

  public LastSecondParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(getConfig().riposteBonus + getConfig().executionBonus, 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    armedUntil.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().windowMillisByLevel, use.level()));
    fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player)
        .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.6F);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Long until = armedUntil.get(attacker.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      armedUntil.remove(attacker.uuid(), until);
      return;
    }
    if (!ItemKinds.isSword(attacker.inventory().mainHand())) {
      return;
    }
    armedUntil.remove(attacker.uuid(), until);
    e.setDamage(e.damage() * (1D + getConfig().riposteBonus + getConfig().executionBonus));
    fx(e.entity().location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, attacker)
        .particle(Particles.CRIT, 12, 0D, 0D, 0D, 0.3D, 0.1D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 0.8F);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    armedUntil.remove(e.player().uuid());
  }

  @ConfigDescription("An Hourglass Guard save arms a riposte that also carries Executioner's Edge's bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the riposte stays armed after a save at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to strike back.")
    long[] windowMillisByLevel = {1000L, 1500L, 2000L};
    @ConfigDoc(value = "Extra damage share of the riposte, as Riposte Window gives.", impact = "Higher values make the riposte hit harder.")
    double riposteBonus = 0.4D;
    @ConfigDoc(value = "Further damage share of the riposte, as Executioner's Edge gives.", impact = "Higher values make the riposte hit harder.")
    double executionBonus = 0.35D;
  }
}
