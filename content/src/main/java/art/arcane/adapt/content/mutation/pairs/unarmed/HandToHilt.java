package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Unarmed leading Swords, second ability: drawing a sword mid chain turns your combo stacks into Blade Flow stacks. */
public final class HandToHilt extends PairAbility<HandToHilt.Config> {
  public HandToHilt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    requires(UnbrokenCombo.ID, TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().comboPerFlowByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    ItemRef next = player.inventory().item(e.newSlot());
    if (next != null && ItemKinds.isSword(next) && getActiveLevel(player) > 0 && UnarmedKit.stacks(player) > 0
        && flow(player) != null) {
      fire(player, null, player.location(), false);
    }
  }

  static @Nullable TempestFlow flow(PlayerRef player) {
    TempestFlow flow = PairAbility.owned(TempestFlow.ID, TempestFlow.class);
    return flow != null && flow.isEnabled() && flow.getActiveLevel(player) > 0 ? flow : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    TempestFlow flow = flow(player);
    UnbrokenCombo combo = UnarmedKit.combo(player);
    int stacks = UnarmedKit.stacks(player);
    int converted = (int) Math.floor(stacks / byLevel(getConfig().comboPerFlowByLevel, use.level()));
    if (flow == null || combo == null || converted <= 0) {
      return Outcome.MISSED;
    }
    int cap = flow.getStackCap(flow.getActiveLevel(player));
    long now = System.currentTimeMillis();
    for (int i = 0; i < converted; i++) {
      flow.flow.build(player, cap, getConfig().flowWindowMillis, now);
    }
    combo.combo.spend(player);
    cue(player.location().add(0D, 0.9D, 0D), new FxCue(UnarmedDeclarations.cue("hand_to_hilt"), FxArgs.builder()
            .number("stacks", converted).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drawing a sword mid chain turns your Combo Chain stacks into Blade Flow stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo stacks per Blade Flow stack at levels 1, 2 and 3.", impact = "Lower values keep more of your pace.")
    double[] comboPerFlowByLevel = {2D, 1.5D, 1D};
    @ConfigDoc(value = "How long the converted Blade Flow stacks last, in milliseconds.", impact = "Match it to Blade Flow's window.")
    long flowWindowMillis = 4500L;
  }
}
