package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Golemancy leading Discovery, second ability: Experimental Resistance pays its price from the essence your golems
 * hold instead of your levels, nearest golem first. A save paid this way cuts at least a set share of the hit, and the
 * save comes back sooner. With no essence left it spends levels as usual.
 */
public final class HoardedGrit extends PairAbility<HoardedGrit.Config> {
  private static final Id PICKUP = Id.minecraft("entity.experience_orb.pickup");
  private static final long TICK_MILLIS = 50L;
  /** Damage Experimental Resistance never cuts, so no essence is spent on it. */
  private static final Set<DamageCause> UNBLOCKABLE = Set.of(DamageCause.VOID, DamageCause.KILL, DamageCause.WORLD_BORDER);

  /** The hit being resolved for each player. */
  private final Map<UUID, Hit> hits = new ConcurrentHashMap<>();
  /** The stamp of each player's latest paid save, so a later save is not cut short by an earlier one's timer. */
  private final Map<UUID, Long> stamps = new ConcurrentHashMap<>();
  private final AtomicLong stamp = new AtomicLong();
  private Subscription source = Subscription.NONE;

  public HoardedGrit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(DiscoveryXpResist.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    source.cancel();
    source = DiscoveryXpResist.registerCostSource(this::pay);
  }

  @Override
  public void unregister() {
    source.cancel();
    source = Subscription.NONE;
    hits.clear();
    stamps.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().essencePerLevelByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().floorReductionByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().saveCooldownMillisByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    hits.put(player.uuid(), new Hit(e.cause(),
        e instanceof EntityDamageByEntityEvent byEntity && shooter(byEntity.damager()) instanceof PlayerRef));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hits.remove(e.player().uuid());
    stamps.remove(e.player().uuid());
  }

  private static EntityRef shooter(EntityRef damager) {
    return damager instanceof ProjectileRef projectile && projectile.shooter() != null ? projectile.shooter() : damager;
  }

  /** Experimental Resistance asks here first: pays the save in essence, or says no and lets it spend levels. */
  boolean pay(PlayerRef player, int levels) {
    Hit hit = hits.get(player.uuid());
    if (!isEnabled() || levels <= 0 || getActiveLevel(player) <= 0 || hit == null || UNBLOCKABLE.contains(hit.cause())) {
      return false;
    }
    Payment payment = new Payment(levels);
    fire(player, null, player.location(), false, payment);
    return payment.paid;
  }

  @Override
  public Outcome run(BlockUse use) {
    Payment payment = context(Payment.class);
    PlayerRef player = use.player();
    int level = use.level();
    if (payment == null) {
      return Outcome.MISSED;
    }
    int cost = (int) Math.ceil(payment.levels * byLevel(getConfig().essencePerLevelByLevel, level));
    List<GolemHandle> funded = funded(player);
    long held = 0L;
    for (GolemHandle golem : funded) {
      held += golem.state().essencePoints();
    }
    if (cost <= 0 || held < cost) {
      return Outcome.MISSED;
    }
    int owed = cost;
    MobRef first = null;
    for (GolemHandle golem : funded) {
      int take = Math.min(owed, golem.state().essencePoints());
      debit(golem, take);
      first = first == null ? golem.entity() : first;
      owed -= take;
      if (owed <= 0) {
        break;
      }
    }
    Hit hit = hits.get(player.uuid());
    boolean pvp = hit != null && hit.fromPlayer();
    double floor = byLevel(getConfig().floorReductionByLevel, level) * (pvp ? getConfig().playerFactor : 1D);
    long reopen = byLevel(getConfig().saveCooldownMillisByLevel, level);
    DiscoveryXpResist.override(player, floor, reopen);
    reopenSoon(player, reopen);
    payment.paid = true;
    addStat(player, "golemancy.hoarded-grit.essence", cost);
    show(player, first);
    return Outcome.QUIET;
  }

  /** Owned golems in the player's world that hold essence, nearest first. */
  private List<GolemHandle> funded(PlayerRef player) {
    Loc here = player.location();
    List<GolemHandle> funded = new ArrayList<>();
    for (GolemHandle golem : Golems.all(player.uuid())) {
      if (golem.state().essencePoints() > 0 && golem.entity().world().equals(player.world())) {
        funded.add(golem);
      }
    }
    funded.sort(Comparator.comparingDouble((GolemHandle golem) -> golem.entity().location().distanceSquared(here)));
    return funded;
  }

  private static void debit(GolemHandle golem, int take) {
    MobRef body = golem.entity();
    Runnable spend = () -> golem.setEssence(golem.state().essence() - take);
    if (AdaptApi.scheduler().owns(body)) {
      spend.run();
    } else {
      AdaptApi.scheduler().runEntity(body, spend);
    }
  }

  /** Experimental Resistance gates itself for a fixed time, so this opens its gate again when the shorter wait is over. */
  private void reopenSoon(PlayerRef player, long millis) {
    DiscoveryXpResist resist = PairAbility.owned(DiscoveryXpResist.ID, DiscoveryXpResist.class);
    if (resist == null) {
      return;
    }
    UUID id = player.uuid();
    long mine = stamp.incrementAndGet();
    stamps.put(id, mine);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (stamps.remove(id, mine)) {
        resist.clearCooldown(id);
      }
    }, Math.max(1L, millis / TICK_MILLIS));
  }

  /** A thin line of experience green from you toward the golem that paid. */
  private void show(PlayerRef player, MobRef golem) {
    Loc at = player.location().add(0D, 1D, 0D);
    Vec3 toward = golem == null ? Vec3.ZERO : golem.location().add(0D, golem.height() * 0.5D, 0D).position().subtract(at.position());
    boolean sighted = golem != null && player.world().rayTraceBlock(at.position(), toward.normalize(), toward.length(), false) == null;
    cue(at, new FxCue(GolemancyDeclarations.CUE_HOARDED_GRIT, FxArgs.builder().vector("toward", toward).flag("sight", sighted).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.GOLEMANCY_RUNE, 0.7F), 6, toward.x() * 0.25D, toward.y() * 0.25D,
                toward.z() * 0.25D, 0.2D, 0D)
            .sound(PICKUP, 0.5F, 0.6F));
  }

  private record Hit(DamageCause cause, boolean fromPlayer) {
  }

  /** One save priced in levels; {@code paid} is set when essence covered it. */
  private static final class Payment {
    private final int levels;
    private boolean paid;

    private Payment(int levels) {
      this.levels = levels;
    }
  }

  @ConfigDescription("Experimental Resistance pays with essence stored in your golems instead of your levels, cuts more of the hit and recovers faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Essence taken from your golems for each level Experimental Resistance would cost, at levels 1, 2 and 3.", impact = "Lower values make saves cheaper.")
    double[] essencePerLevelByLevel = {20D, 16D, 12D};
    @ConfigDoc(value = "Least share of the hit a save paid this way removes at levels 1, 2 and 3. 0.45 is 45%.", impact = "Higher values cut more of every paid hit.")
    double[] floorReductionByLevel = {0.45D, 0.55D, 0.65D};
    @ConfigDoc(value = "Wait before the next save while essence pays, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values allow saves more often.")
    long[] saveCooldownMillisByLevel = {10_000L, 8_000L, 6_000L};
    @ConfigDoc(value = "Share of the cut that stays when the hit came from another player.", impact = "Lower values weaken the save in fights between players.")
    double playerFactor = 0.5D;
  }
}
