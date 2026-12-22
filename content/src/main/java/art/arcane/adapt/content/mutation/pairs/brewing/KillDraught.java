package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Brewing leading Swords, third ability: a sword kill, the kind that gives Crescent Guard's absorption, stretches the
 * potions of your own brewing that are running on you.
 */
public final class KillDraught extends PairAbility<KillDraught.Config> {
  public KillDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().extraTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.duration(getConfig().longestTicks * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || killer.uuid().equals(e.entity().uuid()) || getActiveLevel(killer) <= 0
        || !ItemKinds.isSword(killer.inventory().mainHand())) {
      return;
    }
    fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EffectInstance> running = Brews.runningBrews(player);
    int extra = byLevel(getConfig().extraTicksByLevel, use.level());
    int stretched = 0;
    for (EffectInstance effect : running) {
      if (effect.isInfinite() || effect.durationTicks() >= getConfig().longestTicks) {
        continue;
      }
      player.addEffect(Brews.withDuration(effect, Math.min(getConfig().longestTicks, effect.durationTicks() + extra)));
      stretched++;
    }
    if (stretched <= 0) {
      return Outcome.MISSED;
    }
    Brews.fly(Id.minecraft("redstone"), use.center(), player);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.RED_WISP), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.WITCH, 10, 0.3D, 0.5D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ConfigDescription("Sword kills stretch the potions you brewed that are running on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks added to each of your brewed effects per sword kill, at levels 1, 2 and 3.", impact = "Higher values stretch your potions more per kill.")
    int[] extraTicksByLevel = {100, 180, 300};
    @ConfigDoc(value = "Longest an effect can be stretched to, in ticks.", impact = "Higher values let long kill streaks keep potions going longer.")
    int longestTicks = 12_000;
  }
}
