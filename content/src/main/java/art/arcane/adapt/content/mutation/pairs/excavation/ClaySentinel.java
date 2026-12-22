package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.adaptation.golemancy.TemporaryGolem;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Excavation leading Golemancy, third ability: the spade key spends soil to raise a temporary golem of clay beside you.
 * It guards you like a Guardian core golem, its hits slow, and it crumbles after a while. One stands at a time, and the
 * cooldown starts when it crumbles, however that happens.
 */
public final class ClaySentinel extends PairAbility<ClaySentinel.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MUD_BREAK = Id.minecraft("block.mud.break");
  private final Cooldowns crumbled = cooldowns();
  private final Map<UUID, Sentinel> standing = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;

  public ClaySentinel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** The engine cooldown is off: the wait runs from the crumble, see {@link #crumbleCooldown}. */
  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  private long crumbleCooldown(int level) {
    return super.cooldownMillis(level);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healthByLevel, level), 0) + " / " + Format.f(byLevel(getConfig().attackByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ExcavationDeclarations.SPADE, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    for (Sentinel sentinel : Map.copyOf(standing).values()) {
      sentinel.golem().remove();
      sentinel.end();
    }
    standing.clear();
    super.unregister();
  }

  /** The gesture without the mod, or while the spade key still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, ExcavationDeclarations.SPADE) || !holds(player)) {
      return;
    }
    press(player);
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Sentinel sentinel = standing.remove(e.player().uuid());
    if (sentinel != null) {
      sentinel.golem().remove();
      sentinel.end();
    }
  }

  /** Its hits slow what they strike, and it never hurts a player the owner may not hurt here. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Sentinel sentinel = sentinelOf(e.damager());
    if (sentinel == null || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(sentinel.owner());
    if (owner == null || !TargetRules.harmable(this, owner, victim)) {
      e.setCancelled(true);
      return;
    }
    victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier).withAmbient(true));
  }

  private @Nullable Sentinel sentinelOf(EntityRef damager) {
    for (Sentinel sentinel : standing.values()) {
      if (sentinel.golem().uuid().equals(damager.uuid())) {
        return sentinel;
      }
    }
    return null;
  }

  private boolean holds(PlayerRef player) {
    return player.isOnline() && !player.isSneaking() && getActiveLevel(player) > 0
        && ItemKinds.isShovel(player.inventory().mainHand());
  }

  private void press(PlayerRef player) {
    if (!holds(player) || !player.gameMode().isSurvivalLike()) {
      return;
    }
    int level = getActiveLevel(player);
    if (standing.containsKey(player.uuid())) {
      HudStatus.show(player, TextFormat.RED + text(player, "standing"));
      return;
    }
    if (!crumbled.isReady(player.uuid(), crumbleCooldown(level))) {
      HudStatus.show(player, TextFormat.RED + text(player, "wait"));
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Config config = getConfig();
    ExcavationFuel fuel = fuel();
    if (fuel == null || ExcavationFuel.available(owner) < config.soilCost) {
      HudStatus.show(owner, TextFormat.RED + text(owner, "no_soil"));
      return Outcome.MISSED;
    }
    Vec3 heading = owner.location().direction().withY(0D);
    Vec3 side = new Vec3(-heading.z(), 0D, heading.x());
    Loc at = owner.location().add(side.lengthSquared() < 1.0E-6D ? Vec3.ZERO : side.normalize().multiply(config.spawnSide));
    MobRef golem = TemporaryGolem.spawn(owner, at, byLevel(config.healthByLevel, use.level()),
        byLevel(config.attackByLevel, use.level()), byLevel(config.durationMillisByLevel, use.level()), GolemCoreType.GUARDIAN);
    if (golem == null) {
      return Outcome.MISSED;
    }
    if (!fuel.payAmount(owner, this, config.soilCost)) {
      golem.remove();
      HudStatus.show(owner, TextFormat.RED + text(owner, "no_soil"));
      return Outcome.MISSED;
    }
    BlockRef ground = at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    Sentinel sentinel = new Sentinel(owner.uuid(), golem, ground.isAir() ? Id.minecraft("clay") : ground.type());
    standing.put(owner.uuid(), sentinel);
    watch(owner, sentinel);
    ExcavationFidelity.cue(this, golem, "clay_sentinel", FxArgs.builder().id("block", Id.minecraft("clay"))
            .integer("ticks", config.riseTicks).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.POOF, 8, 0, 1.0D, 0, 0.5D, 0.05D)
            .sound(MUD_BREAK, 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  private @Nullable ExcavationFuel fuel() {
    return owned(FuelBlock.id(SkillExcavation.ID), ExcavationFuel.class);
  }

  /** Ends the sentinel's life when its body goes: it crumbles where it fell and the cooldown starts. */
  private void watch(PlayerRef owner, Sentinel sentinel) {
    MobRef golem = sentinel.golem();
    Runnable gone = () -> crumble(owner, sentinel);
    sentinel.task(AdaptApi.scheduler().repeatEntity(golem, () -> {
      if (!golem.isValid() || golem.isDead()) {
        gone.run();
      } else {
        sentinel.rest(golem.location());
      }
    }, getConfig().watchTicks, getConfig().watchTicks, gone));
  }

  private void crumble(PlayerRef owner, Sentinel sentinel) {
    if (!sentinel.end()) {
      return;
    }
    standing.remove(sentinel.owner(), sentinel);
    PlayerRef current = AdaptApi.platform().host().player(sentinel.owner());
    int level = Math.max(1, current == null ? 1 : getActiveLevel(current));
    crumbled.mark(sentinel.owner(), crumbleCooldown(level));
    Loc at = sentinel.rest();
    if (at != null && at.world() != null && current != null) {
      ExcavationFidelity.cue(this, at, "clay_sentinel", FxArgs.builder().flag("crumble", true).id("block", sentinel.block()).build(),
          FxPriority.COMBAT, FxKind.AESTHETIC, current, (FxEmitter fx) -> fx.particle(Particles.POOF, 10, 0, 1.0D, 0, 0.5D, 0.05D)
              .sound(MUD_BREAK, 0.7F, 0.7F));
    }
  }

  private String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  private static final class Sentinel {
    private final UUID owner;
    private final MobRef golem;
    private final Id block;
    private final AtomicBoolean ended = new AtomicBoolean();
    private volatile Loc rest;
    private volatile TaskHandle task;

    Sentinel(UUID owner, MobRef golem, Id block) {
      this.owner = owner;
      this.golem = golem;
      this.block = block;
      this.rest = golem.location();
    }

    UUID owner() {
      return owner;
    }

    MobRef golem() {
      return golem;
    }

    Id block() {
      return block;
    }

    @Nullable Loc rest() {
      return rest;
    }

    void rest(Loc at) {
      rest = at;
    }

    void task(TaskHandle task) {
      this.task = task;
    }

    /** True the first time only, and stops the watch. */
    boolean end() {
      if (!ended.compareAndSet(false, true)) {
        return false;
      }
      TaskHandle watch = task;
      if (watch != null) {
        watch.cancel();
      }
      return true;
    }
  }

  @ConfigDescription("Press the spade key to spend soil on a temporary clay golem that guards you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sentinel health at levels 1, 2 and 3.", impact = "Higher values make it harder to kill.")
    double[] healthByLevel = {40D, 60D, 80D};
    @ConfigDoc(value = "Sentinel attack damage at levels 1, 2 and 3.", impact = "Higher values make its hits harder.")
    double[] attackByLevel = {7D, 10D, 13D};
    @ConfigDoc(value = "How long it stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it guarding longer.")
    long[] durationMillisByLevel = {60_000L, 90_000L, 120_000L};
    @ConfigDoc(value = "Soil spent to raise it.", impact = "Higher values make each sentinel cost more of your inventory.")
    int soilCost = 32;
    @ConfigDoc(value = "Blocks to your side it rises.", impact = "Higher values raise it farther from you.")
    double spawnSide = 1.5D;
    @ConfigDoc(value = "Ticks its hits slow for.", impact = "Higher values keep struck creatures slow longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier of its hits.", impact = "Higher values slow struck creatures more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks the rising effect takes.", impact = "Higher values draw the heave out longer.")
    int riseTicks = 14;
    @ConfigDoc(value = "Ticks between checks for the sentinel having crumbled.", impact = "Higher values start the cooldown a little later.")
    int watchTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 75_000L, 60_000L};
    }
  }
}
