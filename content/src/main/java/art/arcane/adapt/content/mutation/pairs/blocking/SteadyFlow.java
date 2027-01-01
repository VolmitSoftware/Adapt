package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.SwordFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Swords, third ability: a Blade Flow of your own that sword hits and blocked hits both build, and
 * that only an unblocked hit breaks.
 */
public final class SteadyFlow extends ShieldAbility<SteadyFlow.Config> {
  private final SwordFlow flow = new SwordFlow(this, playerState(), playerState());
  private final Map<UUID, Integer> blocks = playerState();

  public SteadyFlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerStackByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().cutPerStack, level), 1), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (!ItemKinds.isSword(defender.inventory().mainHand())) {
      return;
    }
    int counted = blocks.merge(defender.uuid(), 1, Integer::sum);
    if (counted >= byLevel(getConfig().blocksPerStackByLevel, getActiveLevel(defender))) {
      blocks.remove(defender.uuid());
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    SwordFlow.Step step = flow.build(p, getConfig().stackCap, getConfig().windowMillis, System.currentTimeMillis());
    if (step.stacks() <= step.previous()) {
      return Outcome.MISSED;
    }
    float pitch = 0.9F + (0.12F * step.stacks());
    GuardFx.cue(this, p.location().add(0, 1D, 0), BlockingDeclarations.CUE_SHIELD_FLOW,
        FxArgs.builder().number("stacks", step.stacks()).number("pitch", pitch).vector("dir", p.location().direction()).build(),
        FxPriority.AMBIENT, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, pitch));
    return Outcome.INSTANT;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void swung(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef && !AbilityDamage.dealing()
        && !AbilityDamage.fixed(e) && ItemKinds.isSword(p.inventory().mainHand()) && getActiveLevel(p) > 0 && usable()) {
      flow.build(p, getConfig().stackCap, getConfig().windowMillis, System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void hurt(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && e.finalDamage() > 0D && flow.holds(p.uuid())
        && !(e instanceof EntityDamageByEntityEvent byEntity && BlockingShields.blocker(this, byEntity) != null)) {
      flow.clear(p);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void cut(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !ItemKinds.isSword(player.inventory().mainHand()) || AbilityDamage.fixed(e) || AbilityDamage.dealing()) {
      return;
    }
    int stacks = flow.stacks(player.uuid(), System.currentTimeMillis());
    int level = getActiveDamageLevel(player, target);
    if (level > 0 && stacks > 0 && !Mutations.farmed(player, target) && TargetRules.harmable(this, player, target)) {
      e.setDamage(e.damage() * (1D + stacks * byLevel(getConfig().cutPerStack, level)));
    }
  }

  @ConfigDescription("Sword hits and blocked hits build your Blade Flow, and blocked hits never break it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked hits with a sword in hand that build one flow stack at levels 1, 2 and 3.", impact = "Lower values build flow faster behind the shield.")
    int[] blocksPerStackByLevel = {3, 2, 1};
    @ConfigDoc(value = "Most flow stacks, each giving ten percent attack speed.", impact = "Higher values let the flow grow faster.")
    int stackCap = 5;
    @ConfigDoc(value = "How long the flow lasts after the last hit that built it, in milliseconds.", impact = "Higher values keep the flow between fights.")
    long windowMillis = 4_000L;
    @ConfigDoc(value = "Extra sword damage per active flow stack.", impact = "Higher values reward maintaining a chain.")
    double[] cutPerStack = {0.05D, 0.075D, 0.1D};
  }
}
