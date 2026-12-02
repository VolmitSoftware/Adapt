package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Brewing leading Pickaxe, third ability: redstone you mined yourself goes further in your stand, so a potion
 * lengthened with it gains more of the added length. Mined dust carries the miner; only redstone lengthens, so only
 * redstone gains.
 */
public final class MineralBrew extends PairAbility<MineralBrew.Config> {
  static final DataKey<String> MINER = DataKey.adapt("mined_by", DataCodecs.STRING);
  private static final Id REDSTONE = Id.minecraft("redstone");

  public MineralBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().addedMultiplierByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !e.brokenState().type().path().contains("redstone_ore")) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      if (REDSTONE.equals(item.type())) {
        item.data().set(MINER, player.uuid().toString());
        ItemVariants.apply(item, ItemVariants.MINERAL_SPARK);
        drop.setItem(item);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    if (e.isCancelled() || !REDSTONE.equals(e.ingredient().type())) {
      return;
    }
    UUID owner = BlockOwners.owner(e.block()).orElse(null);
    if (owner == null || !owner.toString().equals(e.ingredient().data().get(MINER))) {
      return;
    }
    PlayerRef brewer = AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double multiplier = byLevel(getConfig().addedMultiplierByLevel, use.level());
    int lengthened = 0;
    for (int slot = 0; slot < e.results().size() && slot < e.potions().size(); slot++) {
      ItemRef result = e.results().get(slot);
      List<EffectInstance> before = Brews.effects(e.potions().get(slot));
      List<EffectInstance> after = Brews.effects(result);
      List<EffectInstance> longer = new ArrayList<>(after.size());
      boolean any = false;
      for (EffectInstance effect : after) {
        EffectInstance old = before.stream().filter((EffectInstance o) -> o.type().equals(effect.type())).findFirst()
            .orElse(null);
        if (old != null && !effect.isInfinite() && effect.durationTicks() > old.durationTicks()) {
          int added = effect.durationTicks() - old.durationTicks();
          longer.add(Brews.withDuration(effect, old.durationTicks() + (int) Math.round(added * multiplier)));
          any = true;
        } else {
          longer.add(effect);
        }
      }
      if (any) {
        Brews.setEffects(result, longer);
        e.results().set(slot, result);
        lengthened++;
      }
    }
    if (lengthened <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.MINERAL_CRACKLE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.ELECTRIC_SPARK, 8, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Redstone you mined yourself lengthens potions more than usual in your stand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times the usual added length your own redstone gives, at levels 1, 2 and 3.", impact = "Higher values brew longer potions.")
    double[] addedMultiplierByLevel = {1.15D, 1.3D, 1.5D};
  }
}
