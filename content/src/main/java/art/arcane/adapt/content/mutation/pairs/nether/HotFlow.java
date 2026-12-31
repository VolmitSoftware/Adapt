package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.sword.SwordFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Swords, third ability: sword hits while you burn build Blade Flow stacks that fire damage does not
 * clear, each worth more attack speed than Blade Flow's own. Mutating Swords hands Blade Flow over to Tempest Flow, so
 * the ability keeps its own flow with Blade Flow's code.
 */
public final class HotFlow extends PairAbility<HotFlow.Config> {
  private static final String SLOT = "hot-flow";
  private static final double BLADE_FLOW_PER_STACK = 0.10D;
  private final SwordFlow flow = new SwordFlow(this, playerState(), playerState());

  public HotFlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().attackSpeedPerStackByLevel, level), 0), 1);
    statLore(v, getConfig().stackCap, 2);
  }

  /** Flow stacks the player holds now. */
  int stacks(PlayerRef player) {
    return flow.stacks(player.uuid(), System.currentTimeMillis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.finalDamage() <= 0D || NetherBlazeLeech.isFireDamage(e)
        || !flow.holds(player.uuid())) {
      return;
    }
    flow.clear(player);
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSword);
    if (hit == null || !NetherKit.burning(hit.attacker())) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    SwordFlow.Step step = flow.build(player, getConfig().stackCap, getConfig().windowMillis, System.currentTimeMillis());
    double extra = byLevel(getConfig().attackSpeedPerStackByLevel, use.level()) - BLADE_FLOW_PER_STACK;
    if (extra > 0D) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED, step.stacks() * extra,
          AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().windowMillis / 50L);
    }
    if (step.stacks() > step.previous()) {
      AxeFidelity.cue(this, player, NetherDeclarations.Cues.BLADE_FLAME,
          FxArgs.builder().integer("stacks", step.stacks()).build(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, player,
          () -> fx(player.location().add(0D, 1D, 0D), FxPriority.AMBIENT, FxKind.FUNCTIONAL,
          player).burst(Particles.FLAME, step.stacks() + 1, 0.25D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword hits while burning build a flow that fire cannot break.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Attack speed each stack gives, at levels 1, 2 and 3.", impact = "Higher values swing faster.")
    double[] attackSpeedPerStackByLevel = {0.12D, 0.14D, 0.16D};
    @ConfigDoc(value = "Most stacks, as Blade Flow allows at its top level.", impact = "Higher values let the flow build further.")
    int stackCap = 6;
    @ConfigDoc(value = "How long stacks last after the last hit, in milliseconds.", impact = "Higher values keep the flow through pauses.")
    long windowMillis = 4000L;
  }
}
