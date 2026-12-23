package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
import art.arcane.adapt.content.adaptation.taming.FetchClaims;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Nether, second ability: when a drop near you falls into lava or fire, an idle wolf of yours wades in
 * and brings it back, safe from the heat while it does, and the item does not burn. Lava burns an ordinary item within
 * two ticks, so a wolf is sent the moment an item in reach starts to burn, besides the once-a-second scan. Items a
 * player threw, items another player owns or stands nearer to, and items a wolf already went for are left alone.
 */
public final class LavaFetch extends WolfErrandAbility<LavaFetch.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<DamageCause> BURNS = Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK);
  private static final Set<Id> HEAT = Set.of(Id.minecraft("lava"), Id.minecraft("fire"), Id.minecraft("soul_fire"));
  private static final long TRIED_MILLIS = 360_000L;
  private final Map<UUID, Long> tried = new ConcurrentHashMap<>();

  public LavaFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
    requires(TamingFetch.ID, NetherFireResist.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    tried.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    tried.values().removeIf((Long at) -> now - at >= TRIED_MILLIS);
    super.onTick();
  }

  /** After Lava Snatch, which runs at HIGH and claims the drops in its own reach first. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !BURNS.contains(e.cause()) || !(e.entity() instanceof ItemEntityRef item) || !item.isValid()
        || item.isDead()) {
      return;
    }
    if (errands.chasing(item.uuid())) {
      e.setCancelled(true);
      return;
    }
    double reach = maxReach();
    double vertical = getConfig().verticalReach;
    for (EntityRef nearby : item.nearbyEntities(reach, vertical, reach)) {
      if (nearby instanceof PlayerRef player && getActiveLevel(player) > 0) {
        fire(player, null, item.location(), false, e);
        if (e.isCancelled()) {
          return;
        }
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (PetEvents.level(TamingFetch.ID, player) <= 0 || PetEvents.level(NetherFireResist.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    EntityDamageEvent burn = context(EntityDamageEvent.class);
    if (burn != null) {
      if (!(burn.entity() instanceof ItemEntityRef item) || !inReach(player.location(), item.location(), reach)
          || !fetch(player, item, reach)) {
        return Outcome.MISSED;
      }
      burn.setCancelled(true);
      return Outcome.INSTANT;
    }
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, getConfig().verticalReach, reach)) {
      if (sent >= getConfig().maxWolves) {
        break;
      }
      if (entity instanceof ItemEntityRef item && inHeat(item) && fetch(player, item, reach)) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Sends an idle wolf of the player, standing near the item's level, for a drop no player threw, that no one else owns
   * or stands nearer to and that no wolf went for before; the item stops burning. False when none goes.
   */
  private boolean fetch(PlayerRef player, ItemEntityRef item, double reach) {
    if (errands.chasing(item.uuid()) || tried.containsKey(item.uuid()) || item.thrower() != null
        || (item.owner() != null && !player.uuid().equals(item.owner())) || nearerPlayer(player, item, reach)) {
      return false;
    }
    // A wolf on any other trip stops at the shore while the drop burns.
    FetchClaims.callOff(item.uuid());
    double itemY = item.location().y();
    MobRef wolf = availableWolf(player, getConfig().wolfRadius, item.location(),
        (MobRef candidate) -> Math.abs(candidate.location().y() - itemY) <= getConfig().wadeHeight);
    if (wolf == null) {
      return false;
    }
    if (!errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
        WolfErrands.item(item, WolfErrands.toOwner()), true)) {
      return false;
    }
    wolf.addEffect(EffectInstance.of(FIRE_RESISTANCE, Math.max(1, (int) (getConfig().tripMillis / 50L)), 0).withParticles(false));
    tried.put(item.uuid(), System.currentTimeMillis());
    cue(item.location(), new FxCue(TamingDeclarations.CUE_LAVA_FETCH, FxArgs.EMPTY),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.LAVA, 4, 0.3D));
    return true;
  }

  private double maxReach() {
    double reach = 0D;
    for (double level : getConfig().reachByLevel) {
      reach = Math.max(reach, level);
    }
    return reach;
  }

  private boolean nearerPlayer(PlayerRef player, ItemEntityRef item, double reach) {
    double own = player.location().distanceSquared(item.location());
    for (EntityRef nearby : item.nearbyEntities(reach, getConfig().verticalReach, reach)) {
      if (nearby instanceof PlayerRef other && !other.uuid().equals(player.uuid())
          && other.location().distanceSquared(item.location()) < own) {
        return true;
      }
    }
    return false;
  }

  private boolean inReach(Loc player, Loc item, double reach) {
    return player.sameWorld(item) && Math.abs(player.x() - item.x()) <= reach
        && Math.abs(player.y() - item.y()) <= getConfig().verticalReach && Math.abs(player.z() - item.z()) <= reach;
  }

  private static boolean inHeat(ItemEntityRef item) {
    return item.isInLava() || HEAT.contains(item.world().blockAt(item.location()).type());
  }

  @ConfigDescription("Wolves can cross lava to rescue burning drops. Stand a wolf up empty-handed to search immediately. Fire protection on a drop lasts only during the rescue.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Horizontal reach of the fetch at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch drops from farther away.")
    double[] reachByLevel = {12D, 20D, 32D};
    @ConfigDoc(value = "How far above or below your feet a burning drop may be, in blocks.", impact = "Higher values fetch from deeper pits and higher ledges.")
    double verticalReach = 3D;
    @ConfigDoc(value = "How far above or below the drop a wolf may stand to be sent, in blocks.", impact = "Higher values send wolves that must climb or drop down.")
    double wadeHeight = 2D;
    @ConfigDoc(value = "Radius around you searched for idle wolves, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 16D;
    @ConfigDoc(value = "Most wolves sent each second.", impact = "Higher values fetch more at once.")
    int maxWolves = 2;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 30_000L;
  }
}
