package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Axes leading Kinetics, third ability: every Bark Hide stack you carry makes you harder to knock back. */
public final class BarkedFooting extends PairAbility<BarkedFooting.Config> {
  private static final String SLOT = "footing";

  public BarkedFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_wood"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!e.protectionProbe() && ItemKinds.isAxe(player.inventory().mainHand()) && ItemKinds.isLog(e.block().type())
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int stacks = AxesKit.barkStacks(player);
    if (stacks <= 0) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
      return Outcome.MISSED;
    }
    double resist = Math.min(byLevel(getConfig().capByLevel, use.level()),
        stacks * byLevel(getConfig().perStackByLevel, use.level()));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE, resist,
        AttributeOperation.ADD_VALUE, getConfig().holdTicks);
    AxesKit.cue(this, player.location(), AxesDeclarations.CUE_BARK_KICK, FxArgs.builder().number("stacks", stacks).build(),
        FxPriority.COMBAT, player, () -> fx(player, FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
            .ring(Particles.dust(Rgb.of(0xBA885B), 0.65F), 0.42D, 6, 0.14D));
    return Outcome.MISSED;
  }

  @ConfigDescription("Each Bark Hide stack you carry adds knockback resistance, as Heavy Frame does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Knockback resistance per Bark Hide stack at levels 1, 2 and 3.", impact = "Higher values hold your ground with less bark.")
    double[] perStackByLevel = {0.05D, 0.08D, 0.10D};
    @ConfigDoc(value = "Most knockback resistance at levels 1, 2 and 3.", impact = "Higher values let a full coat of bark root you.")
    double[] capByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Ticks the resistance holds after the last chop or hit refreshed it.", impact = "Higher values keep it through longer fights.")
    long holdTicks = 200L;
  }
}
