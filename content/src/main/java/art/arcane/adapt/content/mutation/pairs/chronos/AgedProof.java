package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.brewing.BrewerBoundPotions;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Brewing, first ability: a Time in a Bottle spends stored seconds to age the potion in the off hand
 * one strength past what a stand brews. The aged potion is stamped, bound to its brewer, refused by stands and the
 * crafting grid, and Time Lord stretches its effects by no more than the configured cap.
 */
public final class AgedProof extends PairAbility<AgedProof.Config> {
  public static final Id CUE = Id.adapt("chronos/aged_proof");
  static final DataKey<Byte> AGED = DataKey.adapt("aged_proof", DataCodecs.BYTE);
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  /** The game tick an aged potion's drink, splash or cloud round is applying its effects on this thread. */
  private static final ThreadLocal<Long> AGING = new ThreadLocal<>();

  /** The tick each player last used a bottle on a potion, so the off hand's own use that tick is denied. */
  private final Map<UUID, Long> agingAt = new ConcurrentHashMap<>();
  private Subscription extensionCap = Subscription.NONE;

  public AgedProof(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().costSecondsByLevel, level), 0), 1);
    statLore(v, "+" + Format.pc(byLevel(getConfig().durationBonusByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    extensionCap = TimeLord.capExtension((EffectInstance effect) -> applyingAged(), getConfig().timeLordCapOnAged);
  }

  @Override
  public void unregister() {
    extensionCap.cancel();
    agingAt.clear();
    super.unregister();
  }

  /** True when {@code item} is a potion Aged Proof already aged. */
  public static boolean aged(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().get(AGED) != null;
  }

  private static boolean applyingAged() {
    Long tick = AGING.get();
    return tick != null && tick == AdaptApi.clock().tick();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !ChronoTimeBottle.isBindableItem(player.inventory().mainHand())
        || !POTIONS.contains(player.inventory().offHand().type()) || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)) {
      return;
    }
    if (e.hand() == Hand.OFF_HAND) {
      if (agingAt.getOrDefault(player.uuid(), -1L) == AdaptApi.clock().tick()) {
        e.setUseItem(UseResult.DENY);
        e.setCancelled(true);
      }
      return;
    }
    if (e.hand() != Hand.MAIN_HAND || !UseDebounce.mayUse(e)) {
      return;
    }
    agingAt.put(player.uuid(), AdaptApi.clock().tick());
    if (fire(player, null, FxAnchors.hand(player, Hand.OFF_HAND), false, e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    agingAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    List<EffectInstance> aged = potion.amount() == 1 && !aged(potion) ? age(potion, use.level()) : List.of();
    double cost = byLevel(getConfig().costSecondsByLevel, use.level());
    if (aged.isEmpty() || AuraKit.stored(player, Hand.MAIN_HAND) + 1.0E-6D < cost
        || !AuraKit.spend(player, Hand.MAIN_HAND, cost)) {
      return Outcome.MISSED;
    }
    PotionContents before = potion.potionContents().orElse(PotionContents.EMPTY);
    PotionContents after = PotionContents.EMPTY.withCustomEffects(aged).withColor(before.color());
    if (before.potion() != null) {
      after = after.withName(baseName(before.potion()));
    } else if (before.name() != null) {
      after = after.withName(before.name());
    }
    potion.setPotionContents(after);
    potion.data().set(AGED, (byte) 1);
    BrewerBoundPotions.bind(potion, player.uuid());
    player.inventory().setOffHand(potion);
    addStat(player, "chronos.aged-proof.potions", 1);
    show(player, Brews.effects(potion), after.color());
    return Outcome.QUIET;
  }

  /** The aged effects of {@code potion}, or an empty list when it cannot be aged. */
  List<EffectInstance> age(ItemRef potion, int level) {
    Config config = getConfig();
    PotionContents contents = potion.potionContents().orElse(null);
    if (contents == null || (contents.potion() != null && matches(config.refusedPotions, contents.potion()))) {
      return List.of();
    }
    List<EffectInstance> effects = Brews.effects(contents);
    if (effects.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> aged = new ArrayList<>(effects.size());
    double bonus = byLevel(config.durationBonusByLevel, level);
    for (EffectInstance effect : effects) {
      if (matches(config.refusedEffects, effect.type()) || effect.isInfinite() || Brews.instant(effect.type())) {
        return List.of();
      }
      if (matches(config.durationOnlyEffects, effect.type())) {
        aged.add(Brews.stretched(effect, 1D + config.noAmplifierDurationBonus));
        continue;
      }
      int ticks = (int) Math.round(effect.durationTicks() * (1D + bonus));
      if (matches(config.cappedEffects, effect.type())) {
        ticks = Math.min(ticks, config.amplifiedCapTicks);
      }
      aged.add(EffectInstance.of(effect.type(), Math.max(1, ticks), effect.amplifier() + 1)
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
    }
    return aged;
  }

  private static boolean matches(List<String> names, Id type) {
    return "minecraft".equals(type.namespace()) && names.contains(type.path());
  }

  /** The potion's family name without its long or strong prefix, as a stand names it. */
  private static String baseName(Id potion) {
    String path = potion.path();
    if (path.startsWith("long_")) {
      return path.substring("long_".length());
    }
    return path.startsWith("strong_") ? path.substring("strong_".length()) : path;
  }

  /** The off-hand potion swirls darker with brass glints and a cork-and-clock pop. */
  private void show(PlayerRef player, List<EffectInstance> effects, @Nullable Rgb own) {
    Loc at = FxAnchors.hand(player, Hand.OFF_HAND);
    Rgb colour = own != null ? own : SteepedBomb.colour(null, effects);
    cue(at, new FxCue(CUE, FxArgs.builder().color("color", colour).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
            .particle(Particles.dust(colour, 0.7F), 5, 0D, 0.1D, 0D, 0.12D, 0D)
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.5F), 3, 0D, 0.15D, 0D, 0.1D, 0D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.5F, 1.4F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.2F));
    ChronosCues.packCard(this, at, player, PackLook.HOUR_DIAL, SkillMaterial.CHRONOS_BRASS, 0.3D, Quat.IDENTITY, 8);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    open(!e.isCancelled() && aged(e.item()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    open(!e.isCancelled() && aged(e.item()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    if (!e.isCancelled() && aged(e.item()) && e.cloud() != null) {
      e.cloud().data().set(AGED, (byte) 1);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    EntityRef cloud = e.cloud();
    open(!e.isCancelled() && cloud != null && cloud.data().get(AGED) != null);
  }

  private static void open(boolean aged) {
    if (aged) {
      AGING.set(AdaptApi.clock().tick());
    } else {
      AGING.remove();
    }
  }

  /** A stamped potion never goes back into a stand: the brew is refused. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BrewEvent e) {
    if (!e.isCancelled() && e.potions().stream().anyMatch(AgedProof::aged)) {
      e.setCancelled(true);
    }
  }

  /** A stamped potion makes nothing in the crafting grid, tipped arrows included. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    if (e.matrix().stream().anyMatch(AgedProof::aged)) {
      e.setResult(AdaptApi.platform().host().items().empty());
    }
  }

  @ConfigDescription("Spend stored time from a Time in a Bottle to age the potion in your off hand one strength past a stand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored bottle seconds one potion costs at levels 1, 2 and 3.", impact = "Lower values age more potions per bottle.")
    double[] costSecondsByLevel = {480D, 360D, 240D};
    @ConfigDoc(value = "Extra duration an amplified effect gains at levels 1, 2 and 3, as a share of its own.", impact = "Higher values make aged effects last longer.")
    double[] durationBonusByLevel = {0D, 0.25D, 0.5D};
    @ConfigDoc(value = "Extra duration an effect with no stronger level gains, as a share of its own.", impact = "Higher values make aged utility potions last longer.")
    double noAmplifierDurationBonus = 0.5D;
    @ConfigDoc(value = "Longest an amplified Strength, Speed or Regeneration may last on the bottle, in ticks.", impact = "Higher values let the strongest aged buffs last longer.")
    int amplifiedCapTicks = 3600;
    @ConfigDoc(value = "Most Time Lord's potion stretch may add to an aged effect, as a share of its duration.", impact = "Higher values let Time Lord stretch aged effects further.")
    double timeLordCapOnAged = 0.5D;
    @ConfigDoc(value = "Effects whose duration is capped when amplified.", impact = "Add an effect to cap its aged length.")
    List<String> cappedEffects = new ArrayList<>(List.of("strength", "speed", "regeneration"));
    @ConfigDoc(value = "Effects that have no stronger level and gain duration instead.", impact = "Add an effect to stretch it instead of amplifying it.")
    List<String> durationOnlyEffects = new ArrayList<>(List.of("fire_resistance", "water_breathing", "invisibility",
        "night_vision", "slow_falling"));
    @ConfigDoc(value = "Effects whose potions are never aged.", impact = "Add an effect to keep its potions at vanilla strength.")
    List<String> refusedEffects = new ArrayList<>(List.of("instant_health", "instant_damage", "resistance"));
    @ConfigDoc(value = "Potions that are never aged.", impact = "Add a potion to keep it at vanilla strength.")
    List<String> refusedPotions = new ArrayList<>(List.of("turtle_master", "long_turtle_master", "strong_turtle_master"));
  }
}
