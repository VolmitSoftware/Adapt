package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Axes leading Crafting, second ability: while a thrown axe is still away, a Worldsplitter throw input crafts a log
 * from the pack into a spare hatchet and throws it on the same flight. A spare is never an item: it neither drops nor
 * returns, and it crumbles into sawdust where it lands.
 */
public final class SpareHatchets extends PairAbility<SpareHatchets.Config> {
  private static final Id KEY = Id.adapt("axes/pair/spare_hatchets");
  private static final Id WOODEN_AXE = Id.minecraft("wooden_axe");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final ParticleSpec CHIPS = Particles.dust(SkillMaterial.AXES_BARK, 0.7F);
  private final Map<UUID, Deque<Long>> inAir = new ConcurrentHashMap<>();
  private final Map<UUID, Long> realAxes = new ConcurrentHashMap<>();
  private final Map<UUID, ItemRef> lastAxe = new ConcurrentHashMap<>();
  private final Map<UUID, Long> realThrow = new ConcurrentHashMap<>();
  private final Subscription thrown;

  public SpareHatchets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(Worldsplitter.ID);
    thrown = Worldsplitter.onThrown(KEY, (PlayerRef player, UUID axe, Vec3 direction,
                                        int sourceSlot) -> remember(player));
    AxesKit.onImpact(KEY, this::impact);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().spacingMillis);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxSparesByLevel, level), 2);
  }

  private void remember(PlayerRef player) {
    AxesKit.Launched launched = AxesKit.justThrown(player);
    if (launched == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    realThrow.put(player.uuid(), now);
    realAxes.values().removeIf((Long threw) -> now - threw > getConfig().awayTicks * 4L);
    realAxes.put(launched.id(), now);
    ItemRef item = launched.item();
    lastAxe.put(player.uuid(), item == null || item.isEmpty()
        ? AdaptApi.platform().host().items().create(launched.axeType()) : item.copy());
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || getActiveLevel(player) <= 0 || !realAxeAway(player)
        || AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    if (splitter == null || (BindingRoute.inputOn(splitter, player, AxePreferences.SNEAK) && !player.isSneaking())) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    inAir.remove(e.player().uuid());
    lastAxe.remove(e.player().uuid());
    realThrow.remove(e.player().uuid());
  }

  private void impact(AxesKit.Impact impact) {
    Deque<Long> air = inAir.get(impact.thrower().uuid());
    if (realAxes.containsKey(impact.axe()) || air == null || air.pollFirst() == null) {
      return;
    }
    Loc at = impact.at();
    Fx.cue(this, at, new FxCue(AxesDeclarations.CUE_SPARE_HATCHET, FxArgs.builder().flag("crumble", true).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, impact.thrower(), (FxEmitter fallback) -> fallback
            .particle(CHIPS, 8, 0D, 0D, 0D, 0.2D, 0.05D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.4F, 1.2F));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    if (splitter == null || !realAxeAway(player) || sparesInAir(player) >= byLevel(getConfig().maxSparesByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef log = CarriedSupply.find(player, (ItemRef stack) -> ItemKinds.isLog(stack.type()));
    if (log == null || CarriedSupply.take(player, (ItemRef stack) -> stack.type().equals(log.type()), 1) < 1) {
      return Outcome.MISSED;
    }
    ItemRef look = AdaptApi.platform().host().items().create(WOODEN_AXE);
    if (!splitter.throwing.throwSpare(player, look, scale(player, use.level(), look))) {
      for (ItemRef left : player.inventory().addItem(log.copyWithAmount(1))) {
        player.world().dropItem(player.location().position(), left);
      }
      return Outcome.MISSED;
    }
    inAir.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentLinkedDeque<>())
        .addLast(AdaptApi.clock().tick() + getConfig().airTicks);
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_SPARE_HATCHET, FxArgs.builder().flag("crumble", false)
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(CHIPS, 6, 0D, 1.2D, 0D, 0.15D, 0.04D)
        .sound(Sounds.BLOCK_WOOD_BREAK, 0.4F, 1.1F));
    return Outcome.QUIET;
  }

  /**
   * Whether the player's own axe is still away: something of theirs flies and, when only spares could be flying, the
   * real throw is recent enough to still be out.
   */
  boolean realAxeAway(PlayerRef player) {
    if (!AxesKit.inFlight(player)) {
      return false;
    }
    if (sparesInAir(player) == 0) {
      return true;
    }
    Long threw = realThrow.get(player.uuid());
    return threw != null && AdaptApi.clock().tick() - threw <= getConfig().awayTicks;
  }

  /** Spares of the player still flying. */
  int sparesInAir(PlayerRef player) {
    Deque<Long> air = inAir.get(player.uuid());
    if (air == null) {
      return 0;
    }
    long now = AdaptApi.clock().tick();
    air.removeIf((Long until) -> until <= now);
    return air.size();
  }

  /** Damage scale against the plain wooden throw: the share at {@code level} of the axe that flew, Sharpness included. */
  private double scale(PlayerRef player, int level, ItemRef look) {
    ItemRef axe = lastAxe.get(player.uuid());
    Id type = axe == null ? look.type() : axe.type();
    int sharpness = axe == null ? 0 : axe.enchantmentLevel(SHARPNESS);
    double bonus = sharpness <= 0 ? 0D : getConfig().sharpnessBase + getConfig().sharpnessPerLevel * sharpness;
    double damage = AxeThrow.meleeBaseDamage(type) + bonus;
    return byLevel(getConfig().damageShareByLevel, level) * damage / AxeThrow.meleeBaseDamage(look.type());
  }

  @Override
  public void unregister() {
    thrown.cancel();
    inAir.clear();
    lastAxe.clear();
    realThrow.clear();
    realAxes.clear();
    super.unregister();
  }

  @ConfigDescription("While your axe is away, a throw input crafts a log into a spare hatchet and throws it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your axe's throw damage and impact smash a spare deals, at levels 1, 2 and 3.", impact = "Higher values make spares hit harder.")
    double[] damageShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Spares that can be in the air at once, at levels 1, 2 and 3.", impact = "Higher values allow more throws before the first lands.")
    int[] maxSparesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage a spare adds for the first Sharpness level on your axe.", impact = "Higher values reward Sharpness more.")
    double sharpnessBase = 0.5D;
    @ConfigDoc(value = "Damage a spare adds for each Sharpness level on your axe.", impact = "Higher values reward Sharpness more.")
    double sharpnessPerLevel = 0.5D;
    @ConfigDoc(value = "Ticks a spare counts as flying when it never reports a landing.", impact = "Higher values hold a spare slot for longer.")
    int airTicks = 60;
    @ConfigDoc(value = "Ticks after a real throw during which the axe still counts as away while spares fly.", impact = "Higher values keep spares available longer after the axe lands and returns.")
    int awayTicks = 100;
    @ConfigDoc(value = "Milliseconds between two spare throws.", impact = "Higher values slow how fast spares can follow each other.")
    long spacingMillis = 750L;
  }
}
