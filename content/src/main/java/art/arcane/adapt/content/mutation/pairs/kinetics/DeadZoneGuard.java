package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingCounterGuard;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Blocking, third ability: each attacker Dead Zone shoves away counts as a blocked hit and adds a
 * guard stack, spent to throw back part of the next hit that gets through.
 */
public final class DeadZoneGuard extends PairAbility<DeadZoneGuard.Config> {
  private static final Id CUE_STACK = Id.adapt("kinetics/guard_stack");
  private final Map<UUID, Integer> stacks = playerState();
  private final Map<UUID, Long> lastShove = playerState();

  public DeadZoneGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
    requires(KineticsDeadZone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxStacksByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().reflectShare, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0) {
      return;
    }
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    int zoneLevel = KineticsKit.learned(KineticsDeadZone.ID, p);
    boolean shoved = zone != null && zoneLevel > 0 && ItemKinds.isSpear(p.inventory().mainHand())
        && p.location().distance(attacker.location()) <= zone.getDeadZoneRange(zoneLevel);
    if (shoved) {
      long now = System.currentTimeMillis();
      if (now - lastShove.getOrDefault(p.uuid(), 0L) < getConfig().shoveCooldownMillis) {
        return;
      }
      lastShove.put(p.uuid(), now);
      HudStatus.cooldown(p, this, getConfig().shoveCooldownMillis);
      int held = stacks.merge(p.uuid(), 1, (Integer a, Integer b) -> Math.min(byLevel(getConfig().maxStacksByLevel, getActiveLevel(p)), a + b));
      if (LayerPort.current().available()) {
        LayerPort.current().show(p, LayerSpec.of(KineticsMotionIds.LAYER_WARD_PLATES).value(held));
        cue(p, KineticsKit.cue(CUE_STACK, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      }
      return;
    }
    if (stacks.getOrDefault(p.uuid(), 0) > 0 && e.damage() > 0D) {
      fire(p, attacker, attacker.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    int held = stacks.getOrDefault(p.uuid(), 0);
    if (e == null || attacker == null || held <= 0 || !canDamageTarget(p, attacker)) {
      return Outcome.MISSED;
    }
    stacks.put(p.uuid(), held - 1);
    if (held - 1 > 0) {
      LayerPort.current().show(p, LayerSpec.of(KineticsMotionIds.LAYER_WARD_PLATES).value(held - 1));
    } else {
      LayerPort.current().hide(p, KineticsMotionIds.LAYER_WARD_PLATES);
    }
    double reflected = e.damage() * getConfig().reflectShare;
    e.setDamage(e.damage() - reflected);
    attacker.damage(reflected, p);
    BlockingCounterGuard.reflectDischarge(this, p, attacker.location());
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each attacker Dead Zone shoves away adds a guard stack, spent to throw back part of the next hit that gets through.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most guard stacks held at levels 1, 2 and 3.", impact = "Higher values store more counters.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the hit a stack throws back at the attacker.", impact = "Higher values hurt attackers more and you less.")
    double reflectShare = 0.3D;
    @ConfigDoc(value = "Least time between shoves that add a stack, in milliseconds; matches Dead Zone's shove cooldown.", impact = "Higher values build stacks slower.")
    long shoveCooldownMillis = 3000L;
  }
}
