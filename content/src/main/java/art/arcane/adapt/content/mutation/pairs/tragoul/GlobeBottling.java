package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * TragOul leading Brewing, third ability: walking over a Bone Harvest globe with an empty glass bottle may bottle it,
 * a blood globe as a potion of Healing and a bone globe as a potion of Resistance, in place of the globe's own boon.
 */
public final class GlobeBottling extends PairAbility<GlobeBottling.Config> {
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Rgb BONE_WHITE = new Rgb(235, 230, 210);

  public GlobeBottling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    registerPairItem("bottled_bone_globe", () -> bottled(false, 1));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().healingTierByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPickupItemEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && GlobePickups.isGlobe(e.item())
        && player.inventory().containsAtLeast(bottle(), 1)) {
      fire(player, null, e.item().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityPickupItemEvent pickup = context(EntityPickupItemEvent.class);
    if (pickup == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemEntityRef globe = pickup.item();
    boolean blood = GlobePickups.isBlood(globe);
    ItemRef orb = globe.item();
    Loc from = globe.location().add(0D, 0.3D, 0D);
    if (!globe.isValid() || (player.gameMode() != GameMode.CREATIVE && player.inventory().removeSimilar(bottle(), 1) != 1)) {
      return Outcome.MISSED;
    }
    pickup.setCancelled(true);
    globe.remove();
    for (ItemRef overflow : player.inventory().addItem(bottled(blood, use.level()))) {
      player.world().dropItem(player.location().position(), overflow);
    }
    TragoulCues.flyIn(orb, from, player);
    TragoulCues.play(this, from, TragOulDeclarations.CUE_BOTTLING,
        TragoulCues.toward(from, player.location().add(0, 1, 0)).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.8F, blood ? 0.9F : 1.3F));
    return Outcome.INSTANT;
  }

  /** A bottled blood globe is Healing, a bone globe Resistance. */
  private ItemRef bottled(boolean blood, int level) {
    ItemRef potion = AdaptApi.platform().host().items().create(POTION);
    if (blood) {
      potion.setPotionContents(PotionContents.of(Id.minecraft(
          byLevel(getConfig().healingTierByLevel, level) >= 2 ? "strong_healing" : "healing")));
    } else {
      potion.setPotionContents(PotionContents.EMPTY.withColor(BONE_WHITE).withCustomEffects(
          List.of(EffectInstance.of(RESISTANCE, getConfig().resistanceTicks, 0))));
    }
    return potion;
  }

  private static ItemRef bottle() {
    return AdaptApi.platform().host().items().create(GLASS_BOTTLE);
  }

  @ConfigDescription("Collecting a globe with an empty bottle can bottle it as Healing or Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a globe is bottled at levels 1, 2 and 3.", impact = "Higher values bottle more globes.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
    @ConfigDoc(value = "Healing potion tier a blood globe fills at levels 1, 2 and 3.", impact = "2 fills Healing II.")
    int[] healingTierByLevel = {1, 1, 2};
    @ConfigDoc(value = "Ticks of Resistance a bottled bone globe gives.", impact = "Higher values make the Resistance potion last longer.")
    int resistanceTicks = 1_200;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
