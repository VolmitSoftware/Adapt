package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Crafting, third ability: Apex Predator's ramp, which stands in for Predator Focus, climbs past its
 * cap with a Masterwork weapon in hand, one step for each block of Masterwork durability it carries.
 */
public final class HonedFocus extends PairAbility<HonedFocus.Config> {
  private final Map<UUID, Honed> honed = playerState();

  public HonedFocus(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().durabilityPerStepByLevel, level), 1);
    statLore(v, getConfig().maxSteps, 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && attack.target() instanceof LivingRef target && HunterKit.apex(attack.attacker()) != null
        && CraftingMasterwork.bonus(attack.mainHand()) != null) {
      fire(attack.attacker(), target, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    LivingRef target = use.target();
    if (e == null || apex == null || target == null) {
      return Outcome.MISSED;
    }
    int level = apex.getActiveLevel(player);
    int cap = apex.getRampCap(level);
    int stacks = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    Honed previous = honed.get(player.uuid());
    if (stacks < cap) {
      honed.remove(player.uuid());
      return Outcome.MISSED;
    }
    int steps = Math.min(steps(player.inventory().mainHand(), use.level()),
        previous != null && previous.target().equals(target.uuid()) ? previous.steps() + 1 : 1);
    if (steps <= 0) {
      return Outcome.MISSED;
    }
    honed.put(player.uuid(), new Honed(target.uuid(), steps));
    double per = apex.getPerStackBonus(level);
    e.setDamage(e.damage() * (1D + ((cap - 1 + steps) * per)) / (1D + ((cap - 1) * per)));
    cue(target, new FxCue(HunterPairCues.HONED_FOCUS, FxArgs.builder().integer("steps", steps).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  private int steps(ItemRef weapon, int level) {
    CraftingMasterwork.Bonus bonus = CraftingMasterwork.bonus(weapon);
    if (bonus == null) {
      return 0;
    }
    double durability = bonus.durabilityShare() * AdaptApi.platform().host().items().maxDurability(weapon.type());
    return Math.min(getConfig().maxSteps, (int) Math.floor(durability / byLevel(getConfig().durabilityPerStepByLevel, level)));
  }

  private record Honed(UUID target, int steps) {
  }

  @ConfigDescription("Apex Predator's ramp climbs past its cap with a Masterwork weapon, by its Masterwork durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Masterwork durability per extra ramp step at levels 1, 2 and 3.", impact = "Lower values give more steps from the same weapon.")
    int[] durabilityPerStepByLevel = {100, 75, 50};
    @ConfigDoc(value = "Most extra ramp steps.", impact = "Higher values let a Masterwork weapon ramp further.")
    int maxSteps = 3;
  }
}
