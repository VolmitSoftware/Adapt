package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Brewing, second ability: a Smoke Pellet thrown with a lingering potion in your other hand mixes the
 * potion into the cloud, and the mobs inside also get its effects, shorter. One potion per throw.
 */
public final class LacedSmoke extends SmokeAbility<LacedSmoke.Config> {
  private static final Rgb LACED_TINT = new Rgb(124, 72, 156);
  private static final Id LINGERING_POTION = Id.minecraft("lingering_potion");

  public LacedSmoke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    PlayerRef player = use.player();
    List<EffectInstance> laced = cloud == null ? List.of() : takePotion(player, byLevel(getConfig().durationShareByLevel, use.level()));
    if (laced.isEmpty()) {
      return Outcome.MISSED;
    }
    Set<UUID> dosed = ConcurrentHashMap.newKeySet();
    cloud.look(StealthFx.smokeTint(LACED_TINT));
    cloud.each((int left) -> {
      for (LivingRef inside : cloud.occupants(getConfig().maxTargets)) {
        if (inside instanceof PlayerRef || !dosed.add(inside.uuid()) || !canDamageTarget(player, inside)) {
          continue;
        }
        for (EffectInstance effect : laced) {
          inside.addEffect(effect);
        }
      }
      cue(cloud.center(), StealthFx.smokeLace(cloud.radius(), LACED_TINT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, cloud.radius() * 0.18D));
    });
    return Outcome.INSTANT;
  }

  private List<EffectInstance> takePotion(PlayerRef player, double share) {
    PlayerInventoryRef inventory = player.inventory();
    boolean main = LINGERING_POTION.equals(inventory.mainHand().type());
    ItemRef potion = main ? inventory.mainHand() : inventory.offHand();
    if (!LINGERING_POTION.equals(potion.type())) {
      return List.of();
    }
    PotionContents contents = potion.potionContents().orElse(null);
    List<EffectInstance> effects = new ArrayList<>();
    if (contents != null) {
      if (contents.potion() != null) {
        effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
      }
      effects.addAll(contents.customEffects());
    }
    List<EffectInstance> laced = new ArrayList<>();
    for (EffectInstance effect : effects) {
      int ticks = Math.max(20, (int) Math.round(effect.durationTicks() * share));
      laced.add(EffectInstance.of(effect.type(), effect.isInfinite() ? 200 : ticks, effect.amplifier()));
    }
    if (laced.isEmpty()) {
      return laced;
    }
    if (potion.amount() <= 1) {
      ItemRef empty = AdaptApi.platform().host().items().empty();
      if (main) {
        inventory.setMainHand(empty);
      } else {
        inventory.setOffHand(empty);
      }
    } else {
      potion.setAmount(potion.amount() - 1);
      if (main) {
        inventory.setMainHand(potion);
      } else {
        inventory.setOffHand(potion);
      }
    }
    return laced;
  }

  @ConfigDescription("A lingering potion in your other hand is mixed into your Smoke Pellet cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's duration the mobs in the cloud get at levels 1, 2 and 3.", impact = "Higher values keep the effects on longer.")
    double[] durationShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Most creatures dosed on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;
  }
}
