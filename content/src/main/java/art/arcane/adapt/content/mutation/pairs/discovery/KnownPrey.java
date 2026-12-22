package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Discovery leading Hunter, third ability: Apex Predator's ramp (or Predator Focus's) starts higher on a studied species
 * and carries from one creature of that species to the next. Cap and decay stay the ramp's own.
 */
public final class KnownPrey extends PairAbility<KnownPrey.Config> {
  static final Id CUE = Id.adapt("discovery/known_prey");

  public KnownPrey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
    Hook hook = new Hook(this);
    ApexPredator.ramp(hook);
    HunterPredatorFocus.ramp(hook);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Integer.toString(startStacks(level)), 1);
    statLore(v, TextFormat.GRAY, "", "", 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  int start(PlayerRef player, LivingRef target, int stacks) {
    int level = active(player);
    return level > 0 && studied(player, target) ? Math.max(stacks, startStacks(level)) : stacks;
  }

  boolean carry(PlayerRef player, LivingRef from, LivingRef to) {
    if (active(player) <= 0 || !from.type().equals(to.type()) || !studied(player, to)) {
      return false;
    }
    return fire(player, to, from.location(), false);
  }

  private int active(PlayerRef player) {
    return isEnabled() ? getActiveLevel(player) : 0;
  }

  private static boolean studied(PlayerRef player, LivingRef target) {
    return !(target instanceof PlayerRef) && SpeciesBank.has(player, target.type());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef to = use.target();
    Loc from = use.at();
    if (to == null || from == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = to.location().add(0D, to.height(), 0D);
    Vec3 back = from.add(0D, to.height(), 0D).position().subtract(at.position());
    cue(at, new FxCue(CUE, FxArgs.builder().vector("from", back).entity("viewer", player.uuid()).build()),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> fx.only(player)
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), back.x(), back.y(), back.z(), 6)
            .dustBurst(SkillMaterial.DISCOVERY_BRASS, 2, 0.08D, 0.5F));
    addStat(player, "discovery.known-prey.carried", 1);
    return Outcome.QUIET;
  }

  int startStacks(int level) {
    return Math.max(1, byLevel(getConfig().startStacksByLevel, level));
  }

  private record Hook(KnownPrey owner) implements ApexPredator.RampHook {
    @Override
    public int start(PlayerRef p, LivingRef target, int stacks) {
      return owner.start(p, target, stacks);
    }

    @Override
    public boolean carry(PlayerRef p, LivingRef from, LivingRef to) {
      return owner.carry(p, from, to);
    }
  }

  @ConfigDescription("Your Apex Predator ramp starts higher on studied species and carries from one creature of that species to the next.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stacks the first hit on a studied species starts the ramp at, at levels 1, 2 and 3.", impact = "Higher values reach full ramp sooner.")
    int[] startStacksByLevel = {2, 3, 4};
  }
}
