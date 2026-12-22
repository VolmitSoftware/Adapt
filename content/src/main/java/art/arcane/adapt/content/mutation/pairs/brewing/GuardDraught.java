package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingAxeBlows;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Brewing leading Blocking, third ability: press swap hands with your shield raised and you drink your active helpful
 * brew in a fraction of a second without lowering the shield. The brew is the active one of an Alchemist's Bandolier,
 * else the first all-helpful brew of yours in the hotbar. From level 3 an axe that disables your shield makes you
 * drink it too.
 */
public final class GuardDraught extends PairAbility<GuardDraught.Config> {
  private static final int HOTBAR = 9;
  private static final int AXE_LEVEL = 3;
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id DRINK = Id.minecraft("entity.generic.drink");
  private Subscription bound = Subscription.NONE;

  public GuardDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().drinkTicksByLevel, level) * 50L, 2), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, BrewingDeclarations.BIND_GUARD_DRAUGHT, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    bound = Subscription.NONE;
    super.unregister();
  }

  /** The gesture without the mod, or while the binding still follows swap hands. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, BrewingDeclarations.BIND_GUARD_DRAUGHT)
        || getActiveLevel(player) <= 0 || !guarding(player)) {
      return;
    }
    e.setCancelled(true);
    press(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef defender = e.isCancelled() ? null : BlockingAxeBlows.defender(this, e);
    if (defender == null || getActiveLevel(defender) < AXE_LEVEL) {
      return;
    }
    AdaptApi.scheduler().runEntity(defender, () -> {
      if (BlockingAxeBlows.disabledTicks(defender) > 0) {
        fire(defender, null, defender.location(), false);
      }
    }, 1L);
  }

  private void press(PlayerRef player) {
    if (guarding(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Draught draught = draught(player);
    if (draught == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = Brews.effects(draught.potion());
    Rgb color = BrewFx.color(draught.potion());
    draught.drink(player);
    int ticks = Math.max(1, byLevel(getConfig().drinkTicksByLevel, use.level()));
    AdaptApi.scheduler().runEntity(player, () -> Brews.apply(player, effects, null), ticks);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    boolean offHand = BlockingShields.isShield(player.inventory().offHand());
    cue(player, new FxCue(BrewingDeclarations.Cues.GUARD_DRAUGHT, FxArgs.builder().color("color", color)
            .integer("ticks", ticks).text("hand", offHand ? "off" : "main").build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(BrewFx.swirl(color), 5, 0D, 1.2D, 0D, 0.2D, 0.02D)
            .sound(DRINK, 0.6F, 1.6F));
    return Outcome.QUIET;
  }

  /** Whether the player holds a shield up. */
  static boolean guarding(PlayerRef player) {
    return (player.isBlocking() || player.isHandRaised()) && (BlockingShields.isShield(player.inventory().offHand())
        || BlockingShields.isShield(player.inventory().mainHand()));
  }

  /** The brew the player drinks: the Bandolier's active one when it qualifies, else the first in the hotbar. */
  private static @Nullable Draught draught(PlayerRef player) {
    AlchemistsBandolier.Loaded loaded = AlchemistsBandolier.find(player);
    if (loaded != null && drinkable(loaded.potion(), player)) {
      return new Draught(loaded, -1, loaded.potion());
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (drinkable(item, player)) {
        return new Draught(null, slot, item);
      }
    }
    return null;
  }

  /** A whole drinkable bottle the player brewed whose every effect helps. */
  static boolean drinkable(@Nullable ItemRef item, PlayerRef player) {
    if (item == null || item.isEmpty() || !Potions.Type.REGULAR.material().equals(item.type())
        || BrewingDoses.opened(item) || !Brews.brewedBy(item, player)) {
      return false;
    }
    List<EffectInstance> effects = Brews.effects(item);
    return !effects.isEmpty() && Brews.allHelpful(effects);
  }

  /** A brew to drink: from a Bandolier slot, or from a hotbar slot. */
  private record Draught(@Nullable AlchemistsBandolier.Loaded loaded, int slot, ItemRef potion) {
    void drink(PlayerRef player) {
      if (loaded == null) {
        Brews.useUp(player, slot);
        return;
      }
      ItemRef bottle = AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1);
      if (potion.amount() > 1) {
        loaded.bandolier().replace(player, loaded, potion.copyWithAmount(potion.amount() - 1));
        List<ItemRef> overflow = player.inventory().addItem(bottle);
        if (overflow != null) {
          for (ItemRef rest : overflow) {
            player.world().dropItem(player.location().position(), rest);
          }
        }
      } else {
        loaded.bandolier().replace(player, loaded, bottle);
      }
    }
  }

  @ConfigDescription("Press swap hands with your shield raised to drink your active helpful brew without lowering it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the drink takes at levels 1, 2 and 3.", impact = "Lower values bring the effects on sooner.")
    int[] drinkTicksByLevel = {10, 7, 4};

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
