package art.arcane.adapt.content.adaptation.chronos.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosArmedThrows;
import art.arcane.adapt.content.adaptation.chronos.ChronosFieldDamage;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stasis Field, Time Bomb and Aberrant Touch fused: using an amethyst shard throws it, and where it lands a stasis
 * field opens; your melee hits on anything inside the field root it.
 */
public class FrozenMoment extends SkillUpgrade<FrozenMoment.Config> {
  public static final Id ID = Id.adapt("chronos/upgrade/frozen_moment");

  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");
  private static final Id SNOWBALL = Id.minecraft("snowball");

  private static final Map<Id, FieldListener> LISTENERS = new ConcurrentHashMap<>();

  private final Cooldowns throwCooldowns = cooldowns();
  private final Map<UUID, Long> rootReadyAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextFieldAt = new ConcurrentHashMap<>();
  private final ChronosArmedThrows armedThrows = new ChronosArmedThrows();
  public final ChronosStasis stasis = new ChronosStasis(this, StoppedTime.FROZEN, () -> new ChronosStasis.Tuning(false,
      getConfig().fieldSlownessAmplifier, getConfig().fieldJumpLockAmplifier, 20, 250L, 12, 400L,
      getConfig().damageTakenBonus, getConfig().projectileDamageBonus, getConfig().lingerTicks));

  public FrozenMoment() {
    super(ID);
    registerConfiguration(Config.class);
    needs(PlatformNeed.partialAttribute(Attributes.JUMP_STRENGTH, "creatures in the field can still jump"));
    setIcon(Id.minecraft("packed_ice"));
    setInterval(50);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, Format.duration(getDurationMillis(level), 1), 2);
    statLore(v, Format.duration(getConfig().rootTicks * 50D, 1), 3);
    statLore(v, TextFormat.RED, "* ", Format.duration(getConfig().throwCooldownMillis, 1), 4);
    statLore(v, TextFormat.RED, "* ", Format.duration(getFieldBreakMillis(), 1), 5);
    statLore(v, Format.pc(getConfig().damageTakenBonus, 0), 6);
    statLore(v, Format.pc(getConfig().projectileDamageBonus, 0), 7);
    statLore(v, Format.duration(getConfig().lingerTicks * 50D, 1), 8);
    v.addLore(TextFormat.RED + "* " + Text.key("adapt.chronos.stasis_field.lore_cost_shard").resolve());
  }

  @Override
  public void unregister() {
    stasis.shutdown();
    armedThrows.clear();
    rootReadyAt.clear();
    nextFieldAt.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    stasis.tick();
    long now = System.currentTimeMillis();
    armedThrows.expire(now);
    rootReadyAt.values().removeIf((Long readyAt) -> readyAt <= now);
    nextFieldAt.values().removeIf((Long at) -> at <= now);
  }

  /**
   * Keeps the owner from throwing another field until {@link Config#fieldBreakMillis} after a field of theirs that
   * ends at {@code endsAt}, so their fields never run back to back; Fast Hours calls it for the time it adds.
   */
  public void holdNextField(PlayerRef owner, long endsAt) {
    long now = System.currentTimeMillis();
    long clearAt = nextFieldAt.merge(owner.uuid(), endsAt + getFieldBreakMillis(), Math::max);
    if (clearAt - now > throwCooldowns.remaining(owner.uuid(), getConfig().throwCooldownMillis)) {
      HudStatus.cooldown(owner.uuid(), this, now, clearAt - now);
    }
  }

  public long getFieldBreakMillis() {
    return Math.max(0L, getConfig().fieldBreakMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    stasis.quit(e.player());
    armedThrows.forgetOwner(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity() instanceof ProjectileRef projectile) {
      stasis.forgetProjectile(projectile.uuid());
    }
    ChronosFieldDamage.forget(e.entity().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    ChronosFieldDamage.handle(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    PlayerRef p = e.player();
    Hand hand = e.hand();
    if ((action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)
        || hand == null || !BindingRoute.bound() && !p.isSneaking() || BlockClicks.opensBlock(e)) {
      return;
    }
    ItemRef held = p.inventory().hand(hand);
    int level = getActiveLevel(p);
    if (!held.type().equals(AMETHYST_SHARD) || level <= 0) {
      return;
    }

    if (toss(p, level, () -> {
      held.setAmount(held.amount() - 1);
      p.inventory().setHand(hand, held);
      return true;
    })) {
      e.setCancelled(true);
    }
  }

  /** Whether the shard was thrown. */
  private boolean toss(PlayerRef p, int level, AbilityDefaultCost takeShard) {
    long cooldownMillis = getConfig().throwCooldownMillis;
    if (!stasis.isAccepting() || !throwCooldowns.isReady(p.uuid(), cooldownMillis)
        || nextFieldAt.getOrDefault(p.uuid(), 0L) > System.currentTimeMillis()) {
      ChronosSoundFX.playClockReject(this, p);
      return false;
    }
    if (!payItemCost(p, "shard", AdaptApi.platform().host().items().create(AMETHYST_SHARD, 1), 1, takeShard)) {
      return false;
    }

    throwCooldowns.mark(p.uuid(), cooldownMillis);
    if (ThrownPort.current().available()) {
      throwShard(p, level);
      ChronosSoundFX.playTimeBombArm(this, p);
      return true;
    }
    ProjectileRef thrown = p.launchProjectile(SNOWBALL, (ProjectileRef projectile) -> projectile.setItem(
        AdaptApi.platform().host().items().create(AMETHYST_SHARD, 1)));
    armedThrows.arm(thrown.uuid(), p.uuid(), level, System.currentTimeMillis());
    ChronosSoundFX.playTimeBombArm(this, p);
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    ChronosArmedThrows.Armed armed = armedThrows.land(e.projectile().uuid());
    if (armed != null) {
      land(armed.owner(), armed.level(), e.projectile().location());
    }
  }

  /**
   * The shard where thrown things are real: one spinning amethyst shard on its own arc, opening the field where it
   * lands with no snowball under it.
   */
  private void throwShard(PlayerRef p, int level) {
    Loc from = p.eyeLocation();
    UUID ownerId = p.uuid();
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(32D)
        .gravity(0.03D)
        .drag(0.01D)
        .onHit((ThrownHit hit) -> land(ownerId, level, hit.at()))
        .build();
    if (ThrownPort.current().throwItem(p, AdaptApi.platform().host().items().create(AMETHYST_SHARD, 1), from,
        from.direction().multiply(1.5D), spec).isEmpty()) {
      throwCooldowns.clear(ownerId);
    }
  }

  private void land(UUID ownerId, int level, Loc center) {
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    if (owner == null || !owner.isOnline()) {
      return;
    }

    long now = System.currentTimeMillis();
    long durationMillis = getDurationMillis(level);
    ChronosStasis.StasisBubble bubble = canInteract(owner, center)
        ? stasis.open(owner, center, getRadius(level), now, now + durationMillis)
        : null;
    if (bubble == null) {
      throwCooldowns.clear(owner.uuid());
      return;
    }
    holdNextField(owner, now + durationMillis);
    stasis.castFx(bubble);
    addStat(owner, "chronos.frozen-moment.fields", 1);
    cue(owner, MutationCue.FIGHT);
    LingeringSound lingering = linger(owner);
    AdaptApi.scheduler().runEntity(owner, lingering::stop, (int) Math.max(1L, durationMillis / 50L));
    int ticks = (int) Math.max(1L, durationMillis / 50L);
    double radius = getRadius(level);
    for (FieldListener listener : LISTENERS.values()) {
      listener.opened(owner, level, center, radius, ticks);
    }
  }

  /** Hears every Frozen Moment field the moment it opens, whichever way its shard flew. */
  public interface FieldListener {
    void opened(PlayerRef owner, int level, Loc center, double radius, int ticks);
  }

  /** Listens under {@code key}; a later call with the same key replaces the earlier listener. */
  public static void listen(Id key, FieldListener listener) {
    LISTENERS.put(key, listener);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    long now = System.currentTimeMillis();
    if (combat == null || !stasis.insideOwnBubble(combat.attacker().uuid(), combat.target().location())
        || rootReadyAt.getOrDefault(combat.target().uuid(), 0L) > now) {
      return;
    }

    rootReadyAt.put(combat.target().uuid(), now + getConfig().rootCooldownMillis);
    ChronosRoot.root(combat.target(), getConfig().rootTicks, getConfig().rootAmplifier);
    ChronosStasisField.freezeFx(this, combat.target().location(), combat.attacker(), StoppedTime.FROZEN);
    addStat(combat.attacker(), "chronos.frozen-moment.roots", 1);
    cue(combat.attacker(), MutationCue.FIGHT);
  }

  public double getRadius(int level) {
    return Math.min(24D, getConfig().radiusBase + (level * getConfig().radiusPerLevel));
  }

  public long getDurationMillis(int level) {
    return Math.min(60000L, getConfig().durationMillisBase + (level * getConfig().durationMillisPerLevel));
  }

  @ConfigDescription("Sneak-use an amethyst shard to throw a stasis field; your melee hits inside it root the target.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Field radius before level scaling, in blocks.", impact = "Higher values cover more ground; capped at 24.")
    double radiusBase = 7;
    @ConfigDoc(value = "Field radius added per level, in blocks.", impact = "Higher values widen the field at higher levels.")
    double radiusPerLevel = 1.5;
    @ConfigDoc(value = "Field duration before level scaling, in milliseconds.", impact = "Higher values keep the field up longer; capped at 60 seconds.")
    long durationMillisBase = 8000;
    @ConfigDoc(value = "Field duration added per level, in milliseconds.", impact = "Higher values reward higher levels more.")
    long durationMillisPerLevel = 2000;
    @ConfigDoc(value = "Time between two throws, in milliseconds.", impact = "Lower values allow throwing more often.")
    long throwCooldownMillis = 15000;
    @ConfigDoc(value = "Shortest gap between your field ending, including time Fast Hours adds, and your next throw, in milliseconds.", impact = "Higher values leave a longer opening before the next field.")
    long fieldBreakMillis = 3000;
    @ConfigDoc(value = "Slowness amplifier on creatures inside the field.", impact = "Higher values hold them more firmly.")
    int fieldSlownessAmplifier = 4;
    @ConfigDoc(value = "Jump strength change inside the field, in sixths; negative values lower jumps.", impact = "Lower values keep creatures grounded.")
    int fieldJumpLockAmplifier = -6;
    @ConfigDoc(value = "Root duration from a hit inside the field, in ticks.", impact = "Higher values hold the target longer.")
    int rootTicks = 40;
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values make the root firmer.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Time before the same target can be rooted again, in milliseconds.", impact = "Lower values allow chaining roots.")
    long rootCooldownMillis = 3000;
    @ConfigDoc(value = "Extra damage enemies inside the field take from every source, as a fraction; overlapping fields do not stack.", impact = "0.25 means +25%; 0 turns it off.")
    double damageTakenBonus = 0.25;
    @ConfigDoc(value = "Extra damage a projectile deals to an enemy of the thrower once it has been inside the field, as a fraction; applies to its first hit.", impact = "0.25 means +25%; 0 turns it off.")
    double projectileDamageBonus = 0.25;
    @ConfigDoc(value = "Ticks enemies keep the damage taken bonus after the field ends or they leave it.", impact = "Higher values leave a longer window to follow up.")
    int lingerTicks = 30;
  }
}
