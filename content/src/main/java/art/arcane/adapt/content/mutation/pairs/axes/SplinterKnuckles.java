package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeShred;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Axes leading Unarmed, third ability: bare hand hits drive your axe's splinters deeper, more for each Sunder stack. */
public final class SplinterKnuckles extends PairAbility<SplinterKnuckles.Config> {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  public SplinterKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_jungle_wood"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 2), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null) {
      return;
    }
    ItemRef hand = hit.attacker().inventory().mainHand();
    if ((hand == null || hand.isEmpty()) && !AbilityDamage.dealing()
        && TargetRules.harmable(this, hit.attacker(), hit.target()) && !Mutations.farmed(hit.attacker(), hit.target())) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    int stacks = target == null ? 0 : AxesKit.sunderStacks(use.player(), target);
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + stacks * byLevel(getConfig().damagePerStackByLevel, use.level()));
    SunderingCleave cleave = AxesKit.sunderingCleave(use.player());
    if (cleave == null) {
      return Outcome.MISSED;
    }
    if (AxesKit.inFlight(use.player())) {
      int level = cleave.getActiveLevel(use.player());
      cleave.cleave(use.player(), target, e.damage(), level, cleave.getDamageShare(level), cleave.getMaxTargets());
    } else {
      AxesKit.addSunder(use.player(), target, 1);
    }
    if (stacks == 0) {
      return Outcome.INSTANT;
    }
    Vec3 from = use.player().location().position();
    Loc contact = AxeShred.struck(target, from);
    Fx.cue(this, contact, new FxCue(AxesDeclarations.CUE_SPLINTER_DRIVE, FxArgs.builder().vector("from", from).integer("stacks", stacks)
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0.05D)
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), 3, 0D, 0D, 0D, 0.15D, 0.05D)
        .sound(WOOD_HIT, 0.5F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each of your Sunder stacks on the target adds damage to your bare hand hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare hand damage added per Sunder stack on the target at levels 1, 2 and 3.", impact = "Higher values make punches on sundered targets hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
  }
}
