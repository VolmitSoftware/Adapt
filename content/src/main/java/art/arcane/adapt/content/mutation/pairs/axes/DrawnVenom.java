package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Set;

/**
 * Axes leading Brewing, second ability: a harmful effect that lands on you with an axe in your main hand is drawn off
 * your body and coats the axe, so its next swings carry the effect to what they strike. Steeped Edge's coat takes it
 * in when the axe already holds one.
 */
public final class DrawnVenom extends PairAbility<DrawnVenom.Config> {
  private static final Set<EntityPotionEffectEvent.Cause> NOT_DRAWN = Set.of(EntityPotionEffectEvent.Cause.PLUGIN,
      EntityPotionEffectEvent.Cause.COMMAND, EntityPotionEffectEvent.Cause.MILK, EntityPotionEffectEvent.Cause.FOOD,
      EntityPotionEffectEvent.Cause.POTION_DRINK, EntityPotionEffectEvent.Cause.EXPIRATION,
      EntityPotionEffectEvent.Cause.BEACON, EntityPotionEffectEvent.Cause.CONDUIT, EntityPotionEffectEvent.Cause.TOTEM);
  private Subscription throwsSeen = Subscription.NONE;
  private Subscription hits = Subscription.NONE;

  public DrawnVenom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(SunderingCleave.ID);
  }

  /** One harmful effect on its way onto the player, which the draw can cancel. */
  private record Draw(EntityPotionEffectEvent event) {
  }

  @Override
  protected void onRuntimeActivated() {
    EdgeCoat.hook(this, caps(), markKey(), this::getActiveLevel, this::cueHit);
    throwsSeen = Worldsplitter.onThrown(getId(), EdgeCoat.thrown(this, markKey(), this::getActiveLevel));
    hits.cancel();
    hits = Worldsplitter.onHit(EdgeCoat.hits(this, caps(), this::getActiveLevel, this::cueHit));
  }

  @Override
  public void unregister() {
    throwsSeen.cancel();
    hits.cancel();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().swingsByLevel, level), 1);
    statLore(v, Format.duration((long) (byLevel(getConfig().applySecondsByLevel, level) * 1000D), 0), 2);
  }

  private EdgeCoat.Caps caps() {
    return new EdgeCoat.Caps(getConfig().playerMaxAmplifier, (int) Math.round(getConfig().playerMaxApplySeconds * 20D));
  }

  private String markKey() {
    return PairMessages.signatureKey(getSlot()) + ".mark";
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.isCancelled() || e.newEffect() == null
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)
        || NOT_DRAWN.contains(e.cause()) || !Brews.harmful(e.modifiedType())) {
      return;
    }
    EntityRef source = e.source();
    if ((source != null && source.uuid().equals(player.uuid())) || getActiveLevel(player) <= 0
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false, new Draw(e));
  }

  @Override
  public Outcome run(BlockUse use) {
    Draw draw = context(Draw.class);
    PlayerRef player = use.player();
    ItemRef axe = player.inventory().mainHand();
    if (draw == null || !ItemKinds.isAxe(axe)) {
      return Outcome.MISSED;
    }
    EffectInstance drawn = draw.event().newEffect();
    int level = use.level();
    int ticks = (int) Math.round(byLevel(getConfig().applySecondsByLevel, level) * 20D);
    EdgeCoat.Coat added = new EdgeCoat.Coat(byLevel(getConfig().swingsByLevel, level), 0D,
        List.of(EffectInstance.of(drawn.type(), ticks, drawn.amplifier())));
    ItemRef coated = axe.copy();
    EdgeCoat.write(coated, EdgeCoat.merge(EdgeCoat.read(axe), added), markKey());
    draw.event().setCancelled(true);
    player.inventory().setMainHand(coated);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    AxesKit.cue(this, player.location(), AxesDeclarations.CUE_DRAWN_VENOM,
        FxArgs.builder().color("potion", BrewFx.color(drawn.type())).build(), FxPriority.COMBAT, player,
        () -> AxesKit.plainSound(this, player.location(), player, Id.minecraft("item.bottle.fill"), 0.8F, 1.1F));
    return Outcome.QUIET;
  }

  /** The quiet splash a coated hit leaves on its target. */
  private void cueHit(PlayerRef player, LivingRef target, EdgeCoat.Coat coat) {
    Loc at = target.location();
    AxesKit.cue(this, target, AxesDeclarations.CUE_DRAWN_VENOM,
        FxArgs.builder().color("potion", BrewFx.color(coat.effects())).number("height", target.height())
            .number("width", target.width()).flag("hit", true).build(),
        FxPriority.COMBAT, player,
        () -> AxesKit.plainSound(this, at, player, Id.minecraft("entity.splash_potion.break"), 0.25F, 1.7F));
  }

  @ConfigDescription("Harmful effects that land on you are drawn into your axe and carried by its next swings.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Swings a drawn coat lasts at levels 1, 2 and 3.", impact = "Higher values keep the coat longer.")
    int[] swingsByLevel = {8, 12, 16};
    @ConfigDoc(value = "Seconds the drawn effect lasts on each creature the axe strikes at levels 1, 2 and 3.", impact = "Higher values make each hit last longer.")
    double[] applySecondsByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Highest amplifier a hit gives a player, 1 being level II.", impact = "Higher values let coats hold players harder.")
    int playerMaxAmplifier = 1;
    @ConfigDoc(value = "Most seconds one application lasts on a player.", impact = "Higher values let coats hold players longer.")
    double playerMaxApplySeconds = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
