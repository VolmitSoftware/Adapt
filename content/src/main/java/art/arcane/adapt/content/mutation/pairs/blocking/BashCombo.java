package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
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
 * Blocking leading Unarmed, second ability: a Bulwark Bash with an empty main hand opens a Combo Chain on the struck
 * creature, so the punches after it start strong.
 */
public final class BashCombo extends ShieldAbility<BashCombo.Config> {
  private final Map<UUID, Chain> chains = playerState();

  public BashCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().openingStacksByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().damagePerStack, 1), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (striker.inventory().mainHand().isEmpty()) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int stacks = byLevel(getConfig().openingStacksByLevel, use.level());
    chains.put(use.player().uuid(), new Chain(target.uuid(), stacks, System.currentTimeMillis() + getConfig().windowMillis));
    UnarmedComboChain.feedback(this, use.player(), target.location(), stacks, getConfig().maxStacks);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void punched(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || AbilityDamage.dealing() || AbilityDamage.fixed(e)) {
      return;
    }
    Chain chain = chains.get(p.uuid());
    if (chain == null || !chain.target().equals(e.entity().uuid())) {
      return;
    }
    long now = System.currentTimeMillis();
    if (now > chain.until() || ItemKinds.isMelee(p.inventory().mainHand()) || getActiveLevel(p) <= 0 || !usable()) {
      chains.remove(p.uuid());
      return;
    }
    e.setDamage(e.damage() + (chain.stacks() * getConfig().damagePerStack));
    int next = Math.min(getConfig().maxStacks, chain.stacks() + 1);
    chains.put(p.uuid(), new Chain(chain.target(), next, now + getConfig().windowMillis));
    UnarmedComboChain.feedback(this, p, e.entity().location(), next, getConfig().maxStacks);
  }

  private record Chain(UUID target, int stacks, long until) {
  }

  @ConfigDescription("A Bulwark Bash with an empty main hand opens a combo on the struck creature for your punches.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo stacks the chain opens with at levels 1, 2 and 3.", impact = "Higher values make the first punches hit harder.")
    int[] openingStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Extra punch damage per combo stack, as Combo Chain adds at its middle level.", impact = "Higher values make the chain hit harder.")
    double damagePerStack = 0.6D;
    @ConfigDoc(value = "Most combo stacks the chain reaches.", impact = "Higher values let long chains hit harder.")
    int maxStacks = 10;
    @ConfigDoc(value = "Time to land the next punch before the chain breaks, in milliseconds.", impact = "Higher values keep the chain going longer.")
    long windowMillis = 2_000L;
  }
}
