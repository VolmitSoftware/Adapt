package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Pickaxe, third ability: a cleave that catches two or more creatures adds a Stone Skin stack. Two stacks
 * make a tier of Resistance, so the top level holds Resistance II.
 */
public final class QuarrySwing extends PairAbility<QuarrySwing.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final PickaxeHardening hardening = new PickaxeHardening(this,
      new ConcurrentHashMap<UUID, PickaxeHardening.StackState>());

  public QuarrySwing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null && AxesKit.cleaveTargets(arc, hit.attacker(), hit.target()).size() + 1 >= getConfig().creaturesNeeded) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int stacks = byLevel(getConfig().capByLevel, use.level());
    int perTier = Math.max(1, getConfig().stacksPerTier);
    PickaxeHardening.Step step = hardening.harden(use.player(), Math.max(1, (stacks + perTier - 1) / perTier), perTier,
        getConfig().stackMillis, getConfig().effectTicks);
    if (step.gained()) {
      AxesKit.cue(this, use.player(), AxesDeclarations.CUE_STONE_PLATE, FxArgs.EMPTY, FxPriority.COMBAT, use.player(),
          () -> {
      });
    }
    return step.gained() ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A cleave that catches two or more creatures adds a Stone Skin stack of damage resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Stone Skin stacks cleaves can build at levels 1, 2 and 3.", impact = "Higher values harden you more in a crowd.")
    int[] capByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stacks per tier of Resistance, as Stone Skin counts them.", impact = "Lower values reach stronger Resistance sooner; 2 keeps the top at Resistance II.")
    int stacksPerTier = 2;
    @ConfigDoc(value = "Creatures one swing must catch, the main target included.", impact = "Lower values set it off with smaller groups.")
    int creaturesNeeded = 2;
    @ConfigDoc(value = "Milliseconds a stack lasts after the last cleave that added one.", impact = "Higher values keep the skin between fights.")
    long stackMillis = 8_000L;
    @ConfigDoc(value = "Ticks the resistance lasts after each stack.", impact = "Higher values keep the resistance longer.")
    int effectTicks = 160;
  }
}
