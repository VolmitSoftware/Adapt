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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.golem.GolemCargo;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Golemancy, second ability: a potion you brewed, loaded into your golem, is thrown for you. A helpful
 * one heals you, your allies and your pets when they drop low; a harmful one is splashed at the golem's target. Each
 * throw takes a quarter of the bottle.
 */
public final class FlaskBearer extends PairAbility<FlaskBearer.Config> {
  private static final DataKey<String> LOADED = DataKey.adapt("brewing-golem-flasks", DataCodecs.STRING);
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final double QUARTER = 0.25D;
  private static final long TICK_MILLIS = 1000L;

  private final Map<UUID, Long> lastHeal = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastThrow = new ConcurrentHashMap<>();
  private Subscription unbind;

  public FlaskBearer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().slotsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    unbind = GolemancyRuntime.onUnbind((UUID owner, GolemHandle handle) -> released(handle));
  }

  @Override
  public void unregister() {
    if (unbind != null) {
      unbind.cancel();
    }
    lastHeal.clear();
    lastThrow.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().hand(e.hand());
    if (e.hand() != Hand.MAIN_HAND || getActiveLevel(player) <= 0 || held == null || held.isEmpty() || !Brews.brewedBy(held, player)
        || !BrewingDoses.dosable(held) || !player.uuid().equals(GolemancyRuntime.handle(e.clicked()).map(GolemHandle::owner).orElse(null))) {
      return;
    }
    // No target: a golem a player built counts as a farmed creature, which would refuse the potion.
    fire(player, null, e.clicked().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityRef golem = e.clicked();
    ItemRef held = player.inventory().mainHand();
    List<ItemRef> flasks = read(golem);
    if (flasks.size() >= byLevel(getConfig().slotsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    flasks.add(held.copyWithAmount(1));
    write(golem, flasks);
    player.inventory().setMainHand(held.amount() > 1 ? held.copyWithAmount(held.amount() - 1) : AdaptApi.platform().host().items().empty());
    e.setCancelled(true);
    play(player, golem.location(), "load", BrewFx.color(held), true, null);
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> tick(player));
      }
    }
  }

  /** One check for every loaded golem of {@code owner} that carries a flask. */
  void tick(PlayerRef owner) {
    int level = getActiveLevel(owner);
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (level <= 0 || registry.isEmpty() || !owner.isOnline()) {
      return;
    }
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef body = handle.entity();
      if (body != null && body.isValid() && !body.isDead() && body.data().has(LOADED)) {
        AdaptApi.scheduler().runEntity(body, () -> bear(owner, handle, level));
      }
    }
  }

  private void bear(PlayerRef owner, GolemHandle golem, int level) {
    MobRef body = golem.entity();
    List<ItemRef> flasks = read(body);
    if (flasks.isEmpty() || !body.isValid()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Config config = getConfig();
    play(owner, body.location().add(0D, body.height() * 0.4D, 0D), "ring", BrewFx.color(flasks.getFirst()), false, null);
    int helpful = flask(flasks, true);
    LivingRef hurt = helpful < 0 ? null : lowest(owner, body, byLevel(config.reachByLevel, level));
    if (hurt != null && now - lastHeal.getOrDefault(golem.id(), 0L) >= byLevel(config.healSpacingMillisByLevel, level)) {
      lastHeal.put(golem.id(), now);
      List<EffectInstance> effects = spend(owner, golem, flasks, helpful);
      healed(owner, body, hurt, effects);
      return;
    }
    LivingRef target = body.target();
    int harmful = flask(flasks, false);
    if (harmful >= 0 && target != null && fightable(owner, body, target, config.throwRange)
        && now - lastThrow.getOrDefault(golem.id(), 0L) >= byLevel(config.throwSpacingMillisByLevel, level)) {
      lastThrow.put(golem.id(), now);
      List<EffectInstance> effects = spend(owner, golem, flasks, harmful);
      splashed(owner, body, target, effects);
    }
  }

  /** The index of the first stored flask whose effects are all helpful, or any harmful one. */
  private static int flask(List<ItemRef> flasks, boolean helpful) {
    for (int index = 0; index < flasks.size(); index++) {
      List<EffectInstance> effects = BrewingDoses.effects(flasks.get(index));
      if (!effects.isEmpty() && (helpful ? Brews.allHelpful(effects) : Brews.anyHarmful(effects))) {
        return index;
      }
    }
    return -1;
  }

  private boolean fightable(PlayerRef owner, MobRef body, LivingRef target, double range) {
    return target.isValid() && !target.isDead() && target.location().sameWorld(body.location())
        && target.location().distanceSquared(body.location()) <= range * range
        && TargetRules.harmable(this, owner, target) && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  /** The owner, ally or pet within reach of the golem under the health threshold with the least health left. */
  private @Nullable LivingRef lowest(PlayerRef owner, MobRef body, double reach) {
    LivingRef lowest = null;
    double lowestShare = getConfig().healthThreshold;
    List<LivingRef> candidates = new ArrayList<>();
    candidates.add(owner);
    for (EntityRef near : body.nearbyEntities(reach, reach, reach)) {
      if (near instanceof LivingRef living && !living.uuid().equals(owner.uuid()) && TargetRules.isAlly(owner, living)
          && GolemancyRuntime.handle(living).isEmpty()) {
        candidates.add(living);
      }
    }
    for (LivingRef candidate : candidates) {
      double share = candidate.maxHealth() <= 0D ? 1D : candidate.health() / candidate.maxHealth();
      if (candidate.isValid() && !candidate.isDead() && share < lowestShare && candidate.location().sameWorld(body.location())
          && candidate.location().distanceSquared(body.location()) <= reach * reach) {
        lowest = candidate;
        lowestShare = share;
      }
    }
    return lowest;
  }

  /** Takes a quarter of the flask at {@code index}; the fourth quarter leaves an empty bottle in the golem's storage. */
  private List<EffectInstance> spend(PlayerRef owner, GolemHandle golem, List<ItemRef> flasks, int index) {
    ItemRef bottle = flasks.get(index);
    List<EffectInstance> effects = BrewingDoses.effects(bottle);
    ItemRef[] after = new ItemRef[1];
    BrewingDoses.take(owner, new BrewingDoses.Dose(bottle, effects, (ItemRef left) -> after[0] = left));
    if (after[0] == null || after[0].isEmpty() || GLASS_BOTTLE.equals(after[0].type())) {
      flasks.remove(index);
      ItemRef empty = AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1);
      Optional<ItemRef> overflow = GolemCargo.deposit(golem, empty);
      overflow.ifPresent((ItemRef rest) -> golem.entity().world().dropItem(golem.entity().location().position(), rest));
    } else {
      flasks.set(index, after[0]);
    }
    write(golem.entity(), flasks);
    return effects;
  }

  private void healed(PlayerRef owner, MobRef body, LivingRef target, List<EffectInstance> effects) {
    List<EffectInstance> lasting = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (Brews.INSTANT_HEALTH.equals(effect.type())) {
        target.heal(4D * (1 << Math.min(4, effect.amplifier())) * QUARTER);
      } else if (!Brews.instant(effect.type())) {
        lasting.add(effect);
      }
    }
    Brews.apply(target, lasting, owner);
    throwVisual(owner, body, target, effects);
  }

  private void splashed(PlayerRef owner, MobRef body, LivingRef target, List<EffectInstance> effects) {
    List<EffectInstance> lasting = new ArrayList<>();
    double harming = 0D;
    for (EffectInstance effect : effects) {
      if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
        harming += 6D * (1 << Math.min(4, effect.amplifier())) * QUARTER;
      } else if (!Brews.instant(effect.type())) {
        lasting.add(effect);
      }
    }
    double radius = getConfig().splashRadius;
    List<LivingRef> hit = new ArrayList<>(List.of(target));
    for (EntityRef near : target.nearbyEntities(radius, radius / 2D, radius)) {
      if (near instanceof LivingRef living && !living.uuid().equals(target.uuid()) && !living.uuid().equals(owner.uuid())
          && living.location().distanceSquared(target.location()) <= radius * radius && fightable(owner, body, living, Double.MAX_VALUE)) {
        hit.add(living);
      }
    }
    for (LivingRef creature : hit) {
      Brews.dose(this, owner, creature, lasting);
      if (harming > 0D) {
        creature.damage(harming, Id.minecraft("magic"), owner);
      }
    }
    throwVisual(owner, body, target, effects);
  }

  private void throwVisual(PlayerRef owner, MobRef body, LivingRef target, List<EffectInstance> effects) {
    body.swingHand(Hand.MAIN_HAND);
    Loc shoulder = body.location().add(0D, body.height() * 0.8D, 0D);
    Brews.fly(Id.minecraft("splash_potion"), shoulder, target);
    // Where no item sprite flies, the cue draws the bottle's way instead.
    Vec3 flight = FlyInPort.current().available() ? null
        : target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(shoulder.position());
    play(owner, shoulder, "throw", BrewFx.color(effects), true, flight);
  }

  /** A golem released or killed gives up the flasks it carries once, with its cargo. */
  void released(GolemHandle golem) {
    MobRef body = golem.entity();
    if (body == null || !body.data().has(LOADED)) {
      return;
    }
    List<ItemRef> flasks = read(body);
    body.data().remove(LOADED);
    lastHeal.remove(golem.id());
    lastThrow.remove(golem.id());
    for (ItemRef flask : flasks) {
      GolemCargo.dropWithCargo(golem, flask);
    }
  }

  private void play(PlayerRef owner, Loc at, String kind, Rgb color, boolean sound, @Nullable Vec3 flight) {
    FxArgs.Builder args = FxArgs.builder().text("kind", kind).color("potion", color);
    if (flight != null) {
      args.vector("flight", flight);
    }
    cue(at, new FxCue(BrewingDeclarations.Cues.FLASK_BEARER, args.build()), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.dust(color, 0.8F), 3, 0.25D, 0.1D, 0.25D, 0D, 0D);
          if (sound) {
            fallback.sound("throw".equals(kind) ? Sounds.ENTITY_WITCH_THROW : Sounds.BLOCK_BREWING_STAND_BREW, 0.5F, 1.1F);
          }
        });
  }

  private static List<ItemRef> read(EntityRef golem) {
    String stored = golem.data().get(LOADED);
    if (stored == null) {
      return new ArrayList<>();
    }
    List<ItemRef> items = new ArrayList<>(AdaptApi.platform().host().items().deserializeItems(Base64.getDecoder().decode(stored)));
    items.removeIf((ItemRef item) -> item == null || item.isEmpty());
    return items;
  }

  private static void write(EntityRef golem, List<ItemRef> flasks) {
    if (flasks.isEmpty()) {
      golem.data().remove(LOADED);
    } else {
      golem.data().set(LOADED, Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(flasks)));
    }
  }

  @ConfigDescription("Load a potion you brewed into your golem: it heals you and allies when low and splashes harmful brews on its target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Potions one golem can hold at levels 1, 2 and 3.", impact = "Higher values let a golem carry more brews.")
    int[] slotsByLevel = {1, 2, 3};
    @ConfigDoc(value = "How far from the golem a helpful throw reaches, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover more of the fight.")
    double[] reachByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Least time between helpful throws from one golem, in milliseconds, at levels 1, 2 and 3.", impact = "Lower values heal more often.")
    long[] healSpacingMillisByLevel = {6000L, 5000L, 4000L};
    @ConfigDoc(value = "Least time between harmful throws from one golem, in milliseconds, at levels 1, 2 and 3.", impact = "Lower values splash more often.")
    long[] throwSpacingMillisByLevel = {8000L, 6000L, 5000L};
    @ConfigDoc(value = "Share of maximum health below which a helpful throw goes out.", impact = "Higher values throw sooner.")
    double healthThreshold = 0.5D;
    @ConfigDoc(value = "Radius of a harmful splash, in blocks.", impact = "Higher values catch more creatures.")
    double splashRadius = 2.5D;
    @ConfigDoc(value = "How far from the golem its target may stand for a harmful throw, in blocks.", impact = "Higher values throw from farther.")
    double throwRange = 16D;
  }
}
