package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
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
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/**
 * Taming leading Nether, second ability: your idle wolves wade into lava for a dropped item and bring it back, safe
 * from the heat while they do, and an item they go for does not burn. Lava burns an ordinary item within two ticks, so
 * a wolf is sent the moment an item in reach starts to burn, besides the once-a-second scan.
 */
public final class LavaFetch extends PairAbility<LavaFetch.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<DamageCause> BURNS = Set.of(DamageCause.LAVA, DamageCause.FIRE_TICK);
  private final WolfErrands errands = new WolfErrands();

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
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    errands.on(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    errands.abort(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !BURNS.contains(e.cause()) || !(e.entity() instanceof ItemEntityRef item) || !item.isValid()
        || item.isDead() || errands.claimed(item.uuid())) {
      return;
    }
    double reach = maxReach();
    for (EntityRef nearby : item.nearbyEntities(reach, reach, reach)) {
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
          || !fetch(player, item)) {
        return Outcome.MISSED;
      }
      burn.setCancelled(true);
      return Outcome.INSTANT;
    }
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (sent >= getConfig().maxWolves) {
        break;
      }
      if (entity instanceof ItemEntityRef item && inLava(item) && fetch(player, item)) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Sends an idle wolf of the player for the item, which stops burning; false when none goes. */
  private boolean fetch(PlayerRef player, ItemEntityRef item) {
    if (errands.claimed(item.uuid()) || (item.owner() != null && !player.uuid().equals(item.owner()))) {
      return false;
    }
    MobRef wolf = errands.idleWolf(player, getConfig().wolfRadius, item.location(), (MobRef candidate) -> true);
    if (wolf == null) {
      return false;
    }
    item.setInvulnerable(true);
    wolf.addEffect(EffectInstance.of(FIRE_RESISTANCE, (int) (getConfig().tripMillis / 50L), 0).withParticles(false));
    if (!errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
        WolfErrands.item(item, WolfErrands.toOwner()), true)) {
      return false;
    }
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

  private static boolean inReach(Loc player, Loc item, double reach) {
    return player.sameWorld(item) && Math.abs(player.x() - item.x()) <= reach && Math.abs(player.y() - item.y()) <= reach
        && Math.abs(player.z() - item.z()) <= reach;
  }

  private static boolean inLava(ItemEntityRef item) {
    return item.isInLava() || Id.minecraft("lava").equals(item.world().blockAt(item.location()).type());
  }

  @ConfigDescription("Idle wolves wade into lava for your dropped items, safe from the heat.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the fetch at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch from deeper in a lava pool.")
    double[] reachByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Radius around you searched for idle wolves, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 16D;
    @ConfigDoc(value = "Most wolves sent each second.", impact = "Higher values fetch more at once.")
    int maxWolves = 2;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 20_000L;
  }
}
