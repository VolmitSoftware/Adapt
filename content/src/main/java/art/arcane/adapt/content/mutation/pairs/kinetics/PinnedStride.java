package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kinetics leading Swords, third ability: a target hit by Impale Pin is hamstrung and cannot sprint for a while. */
public final class PinnedStride extends PairAbility<PinnedStride.Config> {
  private static final Id CUE_DRAG = Id.adapt("kinetics/pinned_stride");
  private static final String SLOT = "pinned-stride";
  private static final int MAX_TRACKED = 64;
  private final Map<UUID, Long> hamstrung = new ConcurrentHashMap<>();

  public PinnedStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
    requires(KineticsImpalePin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 0), 1);
  }

  @Override
  public void unregister() {
    hamstrung.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && KineticsKit.pins(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSprintEvent e) {
    Long until = e.isSprinting() && !hamstrung.isEmpty() ? hamstrung.get(e.player().uuid()) : null;
    if (until == null) {
      return;
    }
    if (System.currentTimeMillis() > until) {
      hamstrung.remove(e.player().uuid());
    } else {
      e.setCancelled(true);
      e.player().setSprinting(false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    if (target instanceof PlayerRef runner) {
      if (hamstrung.size() < MAX_TRACKED) {
        hamstrung.put(runner.uuid(), System.currentTimeMillis() + (ticks * 50L));
      }
      runner.setSprinting(false);
    } else if (target.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      AdaptAttributeService.get().applyTimed(target, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
          -getConfig().mobSlow, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    }
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(KineticsMotionIds.LAYER_PIN).forTicks(ticks));
    }
    cue(target.location().add(0D, 0.2D, 0D), KineticsKit.cue(CUE_DRAG, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> { });
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A target hit by Impale Pin is hamstrung: a player cannot sprint for a while and a mob loses its running pace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hamstring length at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the target hobbled longer.")
    int[] ticksByLevel = {60, 90, 120};
    @ConfigDoc(value = "Speed a hamstrung mob loses, as a share, since mobs do not sprint.", impact = "Higher values slow pinned mobs more.")
    double mobSlow = 0.3D;
  }
}
