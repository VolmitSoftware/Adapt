package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Brewing, third ability: a mob you kill under potion effects pays bonus experience for each
 * effect and may drop a splash potion of one of them.
 */
public final class WitchSiphon extends PairAbility<WitchSiphon.Config> {
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");

  public WitchSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().experiencePerEffect, 1);
    statLore(v, Format.pc(byLevel(getConfig().potionChanceByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || e.entity() instanceof PlayerRef || e.entity().effects().isEmpty()
        || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    List<EffectInstance> effects = e == null ? List.of() : new ArrayList<>(e.entity().effects());
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    e.setDroppedExp(Math.max(0, e.droppedExp()) + (effects.size() * getConfig().experiencePerEffect));
    if (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().potionChanceByLevel, use.level())) {
      EffectInstance picked = effects.get(ThreadLocalRandom.current().nextInt(effects.size()));
      ItemRef splash = AdaptApi.platform().host().items().create(SPLASH_POTION);
      if (!splash.isEmpty()) {
        int ticks = Math.min(getConfig().maximumPotionTicks, picked.isInfinite() ? getConfig().maximumPotionTicks : picked.durationTicks());
        splash.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(picked.type(), ticks, picked.amplifier()))));
        e.drops().add(splash);
      }
    }
    Loc corpse = e.entity().location().add(0, 1D, 0);
    for (int index = 0; index < effects.size() && index < 6; index++) {
      Rgb color = Potions.color(effects.get(index).type());
      double angle = index * Math.PI / 3D;
      Loc up = corpse.add(Math.cos(angle) * 0.6D, 1.2D, Math.sin(angle) * 0.6D);
      if (index == 0) {
        EnchantingCues.feed(this, corpse, corpse, up, AdaptParticles.GLYPH.type(), AdaptParticles.GLYPH.type(), color,
            FxPriority.COMBAT, use.player(), (FxEmitter fx) -> fx.particle(Particles.WITCH, 10, 0, 0.4D, 0, 0.4D, 0.02D));
      } else {
        EnchantingCues.feed(this, corpse, corpse, up, AdaptParticles.GLYPH.type(), AdaptParticles.GLYPH.type(), color,
            FxPriority.COMBAT, use.player(), (FxEmitter ignored) -> {
            });
      }
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mobs you kill under potion effects pay bonus experience and may drop a matching splash potion.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus experience for each effect on the mob.", impact = "Higher values pay more.")
    int experiencePerEffect = 3;
    @ConfigDoc(value = "Chance of a matching splash potion at levels 1, 2 and 3.", impact = "Higher values drop potions more often.")
    double[] potionChanceByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Longest effect a dropped potion carries, in ticks.", impact = "Higher values give longer potions.")
    int maximumPotionTicks = 600;
  }
}
