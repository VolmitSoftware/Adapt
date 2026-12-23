package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.GlowLayers;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Hunter, second ability: whatever your fire sets alight becomes your quarry. For a few seconds you see
 * it through walls, rain and water cannot put its fire out, and your hits on it land harder and keep it burning.
 */
public final class FirebrandQuarry extends PairAbility<FirebrandQuarry.Config> {
  private static final Id AMBIENT = Id.minecraft("entity.blaze.ambient");
  private static final int OUTLINE_TICKS = 30;
  private static final int WATCH_TICKS = 5;
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();
  private Subscription brimstone = Subscription.NONE;

  public FirebrandQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint_and_steel"));
    setInterval(1000);
  }

  @Override
  protected void onRuntimeActivated() {
    brimstone.cancel();
    brimstone = Brimstone.onIgnite(this::mark);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().markMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().pvpBonusCap, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    brimstone.cancel();
    brimstone = Subscription.NONE;
    for (Mark mark : List.copyOf(marks.values())) {
      end(mark);
    }
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  /** Every second, anything of the owner's fire burning near a learner is marked or kept marked. */
  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> sweep(player));
      }
    }
  }

  private void sweep(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    double radius = getConfig().sweepRadius;
    for (EntityRef entity : player.world().entitiesIn(Box.around(player.location().position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef target = (LivingRef) entity;
      if (player.uuid().equals(NetherBurn.ignitedBy(target)) && NetherBurn.burningOrSeared(target)) {
        mark(player, target);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityCombustByEntityEvent e) {
    EntityRef combuster = e.combuster();
    if (combuster instanceof ProjectileRef projectile) {
      combuster = projectile.shooter();
    }
    if (!e.isCancelled() && e.ticks() > 0 && combuster instanceof PlayerRef player && e.entity() instanceof LivingRef target) {
      mark(player, target);
    }
  }

  /** Marks {@code target} for {@code owner}, or keeps an existing mark running from now. */
  private void mark(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    if (level <= 0 || owner.uuid().equals(target.uuid()) || !target.isValid() || target.isDead()
        || !canDamageTarget(owner, target) || isProtectedFriendly(owner, target)) {
      return;
    }
    long until = AdaptApi.clock().millis() + byLevel(getConfig().markMillisByLevel, level);
    Mark held = marks.get(target.uuid());
    if (held != null && held.owner.uuid().equals(owner.uuid())) {
      held.until = until;
      return;
    }
    if (held != null) {
      end(held);
    }
    fire(owner, target, target.location(), false, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    PlayerRef owner = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().markMillisByLevel, use.level());
    Mark mark = new Mark(owner, target, AdaptApi.clock().millis() + millis);
    marks.put(target.uuid(), mark);
    if (!(target instanceof PlayerRef)) {
      mark.task = AdaptApi.scheduler().repeatEntity(target, () -> watch(mark), WATCH_TICKS, WATCH_TICKS, () -> end(mark));
    }
    outline(mark);
    cue(target, new FxCue(NetherDeclarations.Cues.FIREBRAND_QUARRY,
            FxArgs.builder().integer("ticks", (int) (millis / 50L)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .particle(Particles.FLAME, 5, 0D, target.height() * 0.5D, 0D, 0.3D, 0.02D)
            .sound(AMBIENT, 0.3F, 1.2F));
    return Outcome.QUIET;
  }

  /** Every few ticks: the outline stays, an extinguished mob burns on, and an expired mark ends. */
  private void watch(Mark mark) {
    LivingRef target = mark.target;
    if (AdaptApi.clock().millis() > mark.until || !target.isValid() || target.isDead() || !mark.owner.isOnline()
        || getActiveLevel(mark.owner) <= 0) {
      end(mark);
      return;
    }
    boolean burning = NetherBurn.burningOrSeared(target);
    if (mark.burning && !burning && wet(target)) {
      int remaining = (int) Math.max(0L, (mark.until - AdaptApi.clock().millis()) / 50L);
      NetherBurn.scald(this, target, getConfig().keptBurnDps, remaining, 1D, mark.owner);
    }
    mark.burning = burning;
    outline(mark);
  }

  private void outline(Mark mark) {
    if (!(mark.target instanceof PlayerRef)) {
      ViewerGlowPort.current().setFor(GlowLayers.HUNTER, mark.target, mark.owner, SkillMaterial.NETHER_EMBER, OUTLINE_TICKS);
    }
  }

  private static boolean wet(LivingRef target) {
    return target.isInWater() || target.world().isRainingAt(target.location().blockX(),
        (int) Math.floor(target.location().y() + target.height()), target.location().blockZ());
  }

  private void end(Mark mark) {
    marks.remove(mark.target.uuid(), mark);
    TaskHandle task = mark.task;
    if (task != null) {
      task.cancel();
    }
  }

  /** The owner's hits on a marked creature: one bonus, and its burn starts over. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || marks.isEmpty()) {
      return;
    }
    PlayerRef attacker;
    EntityRef target;
    Adaptation.AttackContext melee = resolveAttackContext(e);
    if (melee != null) {
      attacker = melee.attacker();
      target = melee.target();
    } else {
      Adaptation.ProjectileContext shot = resolveProjectileContext(e);
      if (shot == null) {
        return;
      }
      attacker = shot.attacker();
      target = shot.target();
    }
    Mark mark = marks.get(target.uuid());
    if (mark == null || !mark.owner.uuid().equals(attacker.uuid()) || AdaptApi.clock().millis() > mark.until) {
      return;
    }
    int level = getActiveLevel(attacker);
    if (level <= 0) {
      return;
    }
    double bonus = byLevel(getConfig().damageBonusByLevel, level);
    e.setDamage(e.damage() * (1D + (target instanceof PlayerRef ? Math.min(bonus, getConfig().pvpBonusCap) : bonus)));
    LivingRef living = mark.target;
    if (living.fireTicks() > 0) {
      living.setFireTicks(Math.max(living.fireTicks(), getConfig().refreshFireTicks));
    }
    NetherBurn.Sear sear = NetherBurn.state(living);
    if (sear != null) {
      NetherBurn.sear(this, living, sear.dps(), getConfig().refreshSearTicks, attacker);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    forget(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    forget(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID quitter = e.player().uuid();
    for (Mark mark : List.copyOf(marks.values())) {
      if (mark.owner.uuid().equals(quitter) || mark.target.uuid().equals(quitter)) {
        end(mark);
      }
    }
  }

  private void forget(UUID id) {
    Mark mark = marks.get(id);
    if (mark != null) {
      end(mark);
    }
  }

  private static final class Mark {
    private final PlayerRef owner;
    private final LivingRef target;
    private volatile long until;
    private volatile boolean burning = true;
    private volatile @Nullable TaskHandle task;

    private Mark(PlayerRef owner, LivingRef target, long until) {
      this.owner = owner;
      this.target = target;
      this.until = until;
    }
  }

  @ConfigDescription("Creatures your fire sets alight become your quarry: outlined to you, fire kept lit and hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a mark lasts after the last ignite, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep the quarry marked longer.")
    long[] markMillisByLevel = {8000L, 10_000L, 12_000L};
    @ConfigDoc(value = "Extra damage your hits deal to a marked mob, at levels 1, 2 and 3.", impact = "Higher values hit marked prey harder.")
    double[] damageBonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Most extra damage on a marked player, as a share.", impact = "Higher values make the mark stronger in PvP.")
    double pvpBonusCap = 0.10D;
    @ConfigDoc(value = "Fire ticks a hit on a marked burning creature restores at least.", impact = "Higher values keep it burning longer after each hit.")
    int refreshFireTicks = 60;
    @ConfigDoc(value = "Ticks a hit restarts a marked creature's sear for.", impact = "Higher values keep the sear longer after each hit.")
    int refreshSearTicks = 60;
    @ConfigDoc(value = "Damage per second of the fire that water cannot put out on a marked mob.", impact = "Higher values burn kept fire faster.")
    double keptBurnDps = 1D;
    @ConfigDoc(value = "Blocks around you scanned each second for creatures your fire lit.", impact = "Higher values notice ignites farther away but scan more.")
    double sweepRadius = 24D;
  }
}
