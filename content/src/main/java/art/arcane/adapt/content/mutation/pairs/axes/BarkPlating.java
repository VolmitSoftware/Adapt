package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.List;

/**
 * Axes leading Golemancy, third ability: every log you chop while Bark Hide is up also plates your nearest golem with
 * absorption, so a long chop leaves your golems padded for the next fight.
 */
public final class BarkPlating extends PairAbility<BarkPlating.Config> {
  private static final String SLOT = "plating";

  public BarkPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
    requires(AxeBarkHide.ID);
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perLogByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isAxe(player.inventory().mainHand()) || !ItemKinds.isLog(e.block().type())
        || getActiveLevel(player) <= 0 || AxesKit.barkCap(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<LivingRef> golems = Golems.near(player, player.location(), getConfig().golemRange);
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    LivingRef golem = golems.get(0);
    double cap = byLevel(getConfig().capByLevel, use.level());
    double next = Math.min(cap, golem.absorption() + byLevel(getConfig().perLogByLevel, use.level()));
    if (next <= golem.absorption()) {
      return Outcome.MISSED;
    }
    AdaptAttributeService.get().applyTimed(golem, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, cap,
        AttributeOperation.ADD_VALUE, getConfig().holdTicks);
    golem.setAbsorption(next);
    AxeFidelity.layer(golem, AxesDeclarations.LAYER_BARK, (int) Math.ceil(next / 4D), (int) getConfig().holdTicks);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Logs chopped with Bark Hide up also plate your nearest golem with absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption added to the golem per log at levels 1, 2 and 3.", impact = "Higher values pad golems faster.")
    double[] perLogByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most absorption a golem holds at levels 1, 2 and 3.", impact = "Higher values pad golems more.")
    double[] capByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Blocks around you the golem is found in.", impact = "Higher values reach golems farther off.")
    double golemRange = 16D;
    @ConfigDoc(value = "Ticks the plating's ceiling lasts after the last log.", impact = "Higher values keep the plating longer.")
    long holdTicks = 1_200L;
  }
}
