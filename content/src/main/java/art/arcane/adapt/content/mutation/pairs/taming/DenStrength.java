package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Taming leading Pickaxe, third ability: a kill one of your pets lands below ground gives you a Stone Skin stack;
 * every two stacks are a Resistance tier.
 */
public final class DenStrength extends PairAbility<DenStrength.Config> {
  private final PickaxeHardening hardening = new PickaxeHardening(this, playerState());

  public DenStrength(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(PickaxeStoneSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.entity().location().y() >= getConfig().belowY) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(PickaxeStoneSkin.ID, owner) > 0) {
      fire(owner, pet, owner.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int perTier = Math.max(1, getConfig().stacksPerTier);
    int tierCap = Math.max(1, byLevel(getConfig().maxStacksByLevel, use.level()) / perTier);
    PickaxeHardening.Step step = hardening.harden(player, tierCap, perTier, getConfig().stackMillis, getConfig().effectTicks);
    if (!step.gained() && step.tier() <= 0) {
      return Outcome.MISSED;
    }
    Loc from = use.target() == null ? player.location().add(0, 1, 0) : use.target().location().add(0, 0.6D, 0);
    GuardFx.cue(this, from, TamingDeclarations.CUE_STONE_FLECKS, PetFx.span(from, player.location().add(0, 1, 0)),
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> Looks.shellRig(this, player.location(), 1.2D, true, 16, Rgb.of(0x96928A), FxKind.FUNCTIONAL,
            player));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Pet kills below ground build Stone Skin stacks on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Stone Skin stacks pet kills build at levels 1, 2 and 3.", impact = "Higher values allow a higher Resistance tier.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stacks that make one Resistance tier.", impact = "Lower values reach Resistance sooner.")
    int stacksPerTier = 2;
    @ConfigDoc(value = "How long stacks last without another pet kill, in milliseconds.", impact = "Higher values keep stacks between fights.")
    long stackMillis = 8_000L;
    @ConfigDoc(value = "Ticks the Resistance lasts after each pet kill.", impact = "Higher values keep the Resistance longer.")
    int effectTicks = 100;
    @ConfigDoc(value = "Height below which a kill counts as below ground.", impact = "Higher values count shallower kills.")
    double belowY = 50D;
  }
}
