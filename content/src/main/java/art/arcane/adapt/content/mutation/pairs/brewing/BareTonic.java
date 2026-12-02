package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** Brewing leading Unarmed, third ability: with no armor on, potions you brewed last longer on you. */
public final class BareTonic extends PairAbility<BareTonic.Config> {
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};

  public BareTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && unarmored(player) && Brews.brewedBy(e.item(), player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    List<EffectInstance> effects = e == null ? List.of() : Brews.effects(e.item());
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    double longer = 1D + byLevel(getConfig().longerByLevel, use.level());
    List<EffectInstance> stretched = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      stretched.add(Brews.stretched(effect, longer));
    }
    ItemRef drink = e.item().copy();
    Brews.setEffects(drink, stretched);
    e.setItem(drink);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.FIST_BADGE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> {
    });
    return Outcome.INSTANT;
  }

  private static boolean unarmored(PlayerRef player) {
    for (EquipmentSlot slot : ARMOR) {
      if (!player.inventory().armor(slot).isEmpty()) {
        return false;
      }
    }
    return true;
  }

  @ConfigDescription("With no armor on, potions you brewed last longer on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer your brews last with no armor, at levels 1, 2 and 3.", impact = "Higher values reward fighting bare.")
    double[] longerByLevel = {0.2D, 0.35D, 0.5D};
  }
}
