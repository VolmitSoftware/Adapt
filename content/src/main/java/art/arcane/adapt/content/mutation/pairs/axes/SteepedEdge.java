package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.input.Subscription;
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
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Brewing, first ability: a harmful splash or lingering potion in the off hand, right-clicked at the air
 * with an axe in the main hand, is poured over the axe. For the next swings every creature the axe strikes, in the
 * swing, its Sundering Cleave arc, or a Worldsplitter throw, takes the potion's harmful effects.
 */
public final class SteepedEdge extends PairAbility<SteepedEdge.Config> {
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private final Map<UUID, Long> coatedAt = new ConcurrentHashMap<>();
  private Subscription throwsSeen = Subscription.NONE;
  private Subscription hits = Subscription.NONE;

  public SteepedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(SunderingCleave.ID);
  }

  /** A coat about to go on: the harmful effects of the potion in the off hand. */
  private record Pour(List<EffectInstance> effects) {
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
    coatedAt.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().swingsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 2);
  }

  private EdgeCoat.Caps caps() {
    return new EdgeCoat.Caps(getConfig().playerMaxAmplifier, (int) Math.round(getConfig().playerMaxApplySeconds * 20D));
  }

  private String markKey() {
    return PairMessages.signatureKey(getSlot()) + ".mark";
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (!e.startsAirItemUse() || getActiveLevel(e.player()) <= 0) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (!ItemKinds.isAxe(player.inventory().mainHand()) || off == null || off.isEmpty()
        || !(SPLASH.equals(off.type()) || LINGERING.equals(off.type()))) {
      if (e.hand() == Hand.OFF_HAND && coatedAt.getOrDefault(player.uuid(), -1L) == now() && e.item() != null
          && (SPLASH.equals(e.item().type()) || LINGERING.equals(e.item().type()))) {
        denyUse(e);
      }
      return;
    }
    List<EffectInstance> harmful = harmful(off);
    if (harmful.isEmpty()) {
      return;
    }
    denyUse(e);
    if (e.hand() == Hand.OFF_HAND && coatedAt.getOrDefault(player.uuid(), -1L) == now()) {
      return;
    }
    fire(player, null, player.location(), false, new Pour(harmful));
  }

  private static void denyUse(PlayerInteractEvent e) {
    e.setUseItem(UseResult.DENY);
    e.setCancelled(true);
  }

  private static long now() {
    return AdaptApi.clock().tick();
  }

  private static List<EffectInstance> harmful(ItemRef potion) {
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion)) {
      if (Brews.harmful(effect.type())) {
        harmful.add(effect);
      }
    }
    return harmful;
  }

  @Override
  public Outcome run(BlockUse use) {
    Pour pour = context(Pour.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    ItemRef axe = player.inventory().mainHand();
    if (pour == null || off == null || off.isEmpty() || !ItemKinds.isAxe(axe)) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    int level = use.level();
    double share = byLevel(config.durationShareByLevel, level);
    int cap = (int) Math.round(config.maxApplySeconds * 20D);
    List<EffectInstance> carried = new ArrayList<>();
    double instant = 0D;
    for (EffectInstance effect : pour.effects()) {
      if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
        instant = byLevel(config.instantDamageByLevel, level);
      } else if (!Brews.instant(effect.type())) {
        int base = effect.isInfinite() ? cap : (int) Math.round(effect.durationTicks() * share);
        carried.add(EffectInstance.of(effect.type(), Math.max(1, Math.min(cap, base)), effect.amplifier()));
      }
    }
    if (carried.isEmpty() && instant <= 0D) {
      return Outcome.MISSED;
    }
    ItemRef coated = axe.copy();
    EdgeCoat.write(coated, new EdgeCoat.Coat(byLevel(config.swingsByLevel, level), instant, List.copyOf(carried)), markKey());
    player.inventory().setMainHand(coated);
    if (off.amount() > 1) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off);
    } else {
      player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    }
    coatedAt.put(player.uuid(), now());
    AxesKit.cue(this, player.location(), AxesDeclarations.CUE_STEEPED_EDGE,
        FxArgs.builder().color("potion", BrewFx.color(pour.effects())).flag("coat", true).build(), FxPriority.COMBAT, player,
        () -> AxesKit.plainSound(this, player.location(), player, Id.minecraft("item.bottle.empty"), 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  /** The splash a coated hit leaves on its target, in the potion's colour. */
  private void cueHit(PlayerRef player, LivingRef target, EdgeCoat.Coat coat) {
    Loc at = target.location();
    AxesKit.cue(this, target, AxesDeclarations.CUE_STEEPED_EDGE,
        FxArgs.builder().color("potion", BrewFx.color(coat.effects())).number("height", target.height())
            .number("width", target.width()).build(),
        FxPriority.COMBAT, player,
        () -> AxesKit.plainSound(this, at, player, Id.minecraft("entity.splash_potion.break"), 0.35F, 1.5F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    coatedAt.remove(e.player().uuid());
    EdgeCoat.forget(e.player().uuid());
  }

  @ConfigDescription("Pour a harmful splash or lingering potion over your axe: its swings, arcs and throws carry the brew.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Swings a coat lasts at levels 1, 2 and 3; a swing that strikes several creatures counts once.", impact = "Higher values keep the coat longer.")
    int[] swingsByLevel = {16, 24, 32};
    @ConfigDoc(value = "Share of the potion's duration each creature keeps at levels 1, 2 and 3.", impact = "Higher values make each hit last longer.")
    double[] durationShareByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most seconds one application lasts on a creature.", impact = "Higher values let long potions land longer.")
    double maxApplySeconds = 8D;
    @ConfigDoc(value = "Highest amplifier a hit gives a player, 1 being level II.", impact = "Higher values let coats hold players harder.")
    int playerMaxAmplifier = 1;
    @ConfigDoc(value = "Most seconds one application lasts on a player.", impact = "Higher values let coats hold players longer.")
    double playerMaxApplySeconds = 4D;
    @ConfigDoc(value = "Magic damage each hit deals for a coat of Instant Damage at levels 1, 2 and 3.", impact = "Higher values make Instant Damage coats hit harder.")
    double[] instantDamageByLevel = {2D, 3D, 4D};
  }
}
