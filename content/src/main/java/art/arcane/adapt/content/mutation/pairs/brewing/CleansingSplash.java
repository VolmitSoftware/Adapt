package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Brewing leading Enchanting, third ability: a Healing or Regeneration splash of yours that breaks near a cursed item
 * on the ground can wash Curse of Vanishing or Curse of Binding from it.
 */
public final class CleansingSplash extends PairAbility<CleansingSplash.Config> {
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private static final List<Id> CURSES = List.of(Id.minecraft("vanishing_curse"), Id.minecraft("binding_curse"));
  private static final double REACH = 2.5D;
  private static final int MAX_ITEMS = 8;

  public CleansingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("milk_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), TONICS)) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Loc at = e.potion().location();
    double chance = byLevel(getConfig().chanceByLevel, use.level());
    int washed = 0;
    int checked = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), REACH, REACH, REACH)) {
      if (!(entity instanceof ItemEntityRef dropped) || checked++ >= MAX_ITEMS) {
        continue;
      }
      ItemRef item = dropped.item();
      boolean changed = false;
      for (Id curse : CURSES) {
        if (item.enchantmentLevel(curse) > 0 && ThreadLocalRandom.current().nextDouble() < chance) {
          item.removeEnchantment(curse);
          changed = true;
        }
      }
      if (changed) {
        dropped.setItem(item);
        cue(dropped.location(), FxCue.of(BrewingDeclarations.Cues.CURSE_BURN), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
            (FxEmitter fallback) -> fallback
            .particle(Particles.END_ROD, 6, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
        washed++;
      }
    }
    return washed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Your healing splashes can wash curses from items lying on the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance to wash each curse at levels 1, 2 and 3.", impact = "Higher values cleanse more reliably.")
    double[] chanceByLevel = {0.4D, 0.7D, 1D};
  }
}
