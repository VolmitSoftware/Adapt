package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthPockets;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Kinetics, second ability: a mob held by your Impale Pin can have its pockets picked as Cutpurse does,
 * even if it has seen you. Each mob can be robbed once.
 */
public final class PinnedPockets extends PairAbility<PinnedPockets.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final StealthPockets pockets = new StealthPockets((PlayerRef thief, Loc from) ->
      cue(from.add(0, 1, 0), new FxCue(StealthDeclarations.cue("pin_pick"), StealthFx.toward(from.add(0, 1, 0),
              thief.eyeLocation()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, thief,
          (FxEmitter fx) -> fx.only(thief).sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.22F, 1.2F)));

  public PinnedPockets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().rollShareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || !pinned(mob) || StealthPockets.picked(mob)
        || !StealthExecution.isExecutable(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (!(target instanceof MobRef mob)
        || ThreadLocalRandom.current().nextDouble() >= getConfig().cutpurseChance * byLevel(getConfig().rollShareByLevel, use.level())) {
      return Outcome.MISSED;
    }
    return pockets.steal(use.player(), mob, (float) getConfig().lootQuality, getConfig().lootStacks)
        ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Impale Pin's hold: the ambient Slowness it pins a mob with. */
  static boolean pinned(LivingRef mob) {
    if (mob.hasEffect(AdaptIds.Effects.PINNED)) {
      return true;
    }
    EffectInstance slow = mob.effect(SLOWNESS);
    return slow != null && slow.ambient();
  }

  @ConfigDescription("A mob held by your Impale Pin can be robbed as Cutpurse does, even if it saw you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Cutpurse's steal chance you roll at levels 1, 2 and 3.", impact = "Higher values rob pinned mobs more often.")
    double[] rollShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Cutpurse's steal chance the roll is a share of.", impact = "Higher values rob more often at every level.")
    double cutpurseChance = 0.65D;
    @ConfigDoc(value = "Loot stacks taken from a robbed mob.", impact = "Higher values steal more at once.")
    int lootStacks = 2;
    @ConfigDoc(value = "Loot luck used when rolling stolen loot.", impact = "Higher values bias steals toward rarer drops.")
    double lootQuality = 1D;
  }
}
