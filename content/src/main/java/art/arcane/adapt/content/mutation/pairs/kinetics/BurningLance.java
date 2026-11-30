package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Nether, second ability: a Charge Lance hit while you burn passes your flames on, with Magma Skin's bonus. */
public final class BurningLance extends PairAbility<BurningLance.Config> {
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public BurningLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.pc(getConfig().magmaBonus, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && combat.attacker().fireTicks() > 0 && KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) > 0
        && KineticsKit.speed(runs, combat.attacker()) >= getConfig().minSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    target.setFireTicks(Math.max(target.fireTicks(), byLevel(getConfig().burnTicksByLevel, use.level())));
    if (KineticsKit.learned(NetherMagmaSkin.ID, use.player()) > 0) {
      e.setDamage(e.damage() * (1D + getConfig().magmaBonus));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Charge Lance hit at speed while you are on fire passes your flames to the target, with Magma Skin's bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burn time on the target at levels 1, 2 and 3, in ticks.", impact = "Higher values burn the target longer.")
    int[] burnTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Extra damage with Magma Skin, as a share.", impact = "Higher values make burning charges hit harder.")
    double magmaBonus = 0.2D;
    @ConfigDoc(value = "Least run speed for the hit, in blocks per tick; as Charge Lance counts it.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;
  }
}
