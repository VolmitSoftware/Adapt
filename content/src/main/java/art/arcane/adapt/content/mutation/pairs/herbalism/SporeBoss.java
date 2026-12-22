package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Blocking, third ability: each blocked hit swells a spore charge on the shield boss, at most one a
 * second; a Bulwark Bash or Tempered Aegis bash bursts them as a spore cloud. Hostile mobs in it are poisoned, weakened
 * and lose any target far from the owner, and a big enough burst leaves the bashed mob unable to attack for a moment.
 * Players in the cloud get a lighter dose.
 */
public final class SporeBoss extends PairAbility<SporeBoss.Config> {
  static final String CUE = "spore_boss";
  static final String BUDS_CUE = "spore_boss_buds";
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id PUFFER = Id.minecraft("entity.puffer_fish.blow_up");
  private static final ParticleSpec SPORES = ParticleSpec.of(Id.minecraft("mycelium"));

  private final Map<UUID, Store> stores = new ConcurrentHashMap<>();
  private final Map<UUID, Long> readyTick = new ConcurrentHashMap<>();
  /** Bashed mob to the tick its attacks land again. */
  private final Map<UUID, Long> disarmed = new ConcurrentHashMap<>();
  private Subscription blocks = Subscription.NONE;
  private Subscription bashes = Subscription.NONE;

  public SporeBoss(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brown_mushroom"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxChargesByLevel, level), 1);
    statLore(v, byLevel(getConfig().poisonAmpByLevel, level) + 1, 2);
  }

  @Override
  protected void onRuntimeActivated() {
    blocks = MirrorGuard.onBlocked(this::blocked);
    bashes = BashLanded.listen(this::bashed);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    bashes.cancel();
    for (UUID owner : Set.copyOf(stores.keySet())) {
      lapse(owner);
    }
    readyTick.clear();
    disarmed.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lapse(e.player().uuid());
    readyTick.remove(e.player().uuid());
  }

  /** A hit the raised shield fully stopped: one charge, at most one a spacing, from a real attacker. */
  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (level <= 0 || !bashes(defender) || attacker == null || attacker.uuid().equals(defender.uuid())
        || (attacker instanceof PlayerRef && !canDamageTarget(defender, attacker))) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Store store = stores.computeIfAbsent(defender.uuid(), (UUID ignored) -> new Store());
    store.lastBlock = now;
    int max = byLevel(getConfig().maxChargesByLevel, level);
    if (store.charges < max && (store.charges == 0 || now - store.lastCharge >= ticks(getConfig().chargeSpacingMillis))) {
      store.charges++;
      store.lastCharge = now;
      showBuds(defender, store);
    }
    AdaptApi.scheduler().runEntity(defender, () -> fade(defender.uuid(), store, now), ticks(getConfig().chargeFadeMillis));
  }

  private void fade(UUID owner, Store store, long blockedAt) {
    if (stores.get(owner) == store && store.lastBlock == blockedAt) {
      lapse(owner);
    }
  }

  private void lapse(UUID owner) {
    Store store = stores.remove(owner);
    if (store != null && store.buds != null) {
      store.buds.end();
    }
    HudStatus.clear(owner, this, HudGlyph.CHARGES);
  }

  /** Charges held now, 0 when none. */
  int charges(PlayerRef player) {
    Store store = stores.get(player.uuid());
    return store == null ? 0 : store.charges;
  }

  private void bashed(BashLanded bash) {
    PlayerRef striker = bash.striker();
    if (getActiveLevel(striker) > 0 && charges(striker) > 0
        && readyTick.getOrDefault(striker.uuid(), 0L) <= AdaptApi.clock().tick()) {
      fire(striker, bash.target(), bash.target().location(), false, bash);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BashLanded bash = context(BashLanded.class);
    PlayerRef player = use.player();
    Store store = stores.get(player.uuid());
    if (bash == null || store == null || store.charges <= 0) {
      return Outcome.MISSED;
    }
    int charges = store.charges;
    lapse(player.uuid());
    Config config = getConfig();
    long cooldownTicks = ticks(config.releaseCooldownMillis);
    readyTick.put(player.uuid(), AdaptApi.clock().tick() + cooldownTicks);
    HudStatus.cooldown(player, this, config.releaseCooldownMillis);
    LivingRef bashed = bash.target();
    if (charges >= config.knockdownCharges && !(bashed instanceof PlayerRef) && TargetRules.harmable(this, player, bashed)) {
      disarmed.put(bashed.uuid(), AdaptApi.clock().tick() + config.knockdownTicks);
    }
    double radius = config.baseRadius + config.radiusPerCharge * charges;
    Loc center = bashed.location().add(0D, bashed.height() * 0.5D, 0D);
    Cloud cloud = new Cloud(player, center, radius, use.level());
    cloud.task = AdaptApi.scheduler().repeatAt(center, () -> pulse(cloud), 0L, config.pulseTicks);
    AdaptApi.scheduler().runAt(center, cloud::end, config.cloudTicks);
    cue(center, radius, charges);
    addStat(player, "herbalism.spore-boss.releases", 1);
    return Outcome.QUIET;
  }

  /** One pass of the cloud: each creature in reach and in sight of its middle is dosed once; hostile mobs lose far targets. */
  private void pulse(Cloud cloud) {
    if (cloud.over) {
      return;
    }
    Config config = getConfig();
    PlayerRef owner = cloud.owner;
    Vec3 middle = cloud.center.position();
    for (EntityRef entity : cloud.center.world().nearbyEntities(middle, cloud.radius, cloud.radius, cloud.radius)) {
      if (!(entity instanceof LivingRef living) || living.isDead() || living.uuid().equals(owner.uuid())) {
        continue;
      }
      Vec3 body = living.location().position().add(0D, living.height() * 0.5D, 0D);
      if (body.distanceSquared(middle) > cloud.radius * cloud.radius || !inSight(cloud.center, body)
          || !TargetRules.harmable(this, owner, living)) {
        continue;
      }
      if (living instanceof PlayerRef) {
        if (cloud.dosed.add(living.uuid())) {
          living.addEffect(EffectInstance.of(POISON, config.playerEffectTicks, 0));
          living.addEffect(EffectInstance.of(WEAKNESS, config.playerEffectTicks, 0));
        }
        continue;
      }
      if (!living.has(EntityTrait.ENEMY) || TargetRules.claimed(living)) {
        continue;
      }
      if (cloud.dosed.add(living.uuid())) {
        living.addEffect(EffectInstance.of(POISON, config.mobEffectTicks, byLevel(config.poisonAmpByLevel, cloud.level)));
        living.addEffect(EffectInstance.of(WEAKNESS, config.mobEffectTicks, config.weaknessAmplifier));
      }
      if (living instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && (!target.location().sameWorld(owner.location())
            || target.location().distanceSquared(owner.location()) > config.keepTargetWithin * config.keepTargetWithin)) {
          mob.setTarget(null);
        }
      }
    }
  }

  /** The cloud stops at solid blocks: a creature behind a wall from its middle is not reached. */
  private static boolean inSight(Loc center, Vec3 body) {
    Vec3 toward = body.subtract(center.position());
    double length = toward.length();
    return length < 1.0E-3D || center.world().rayTraceBlock(center.position(), toward.multiply(1D / length), length, false) == null;
  }

  /** A mob a big burst knocked down cannot land a hit, melee or shot, until it recovers. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (disarmed.isEmpty()) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (attacker == null) {
      return;
    }
    Long until = disarmed.get(attacker.uuid());
    if (until == null) {
      return;
    }
    if (AdaptApi.clock().tick() >= until) {
      disarmed.remove(attacker.uuid(), until);
      return;
    }
    e.setCancelled(true);
  }

  /** Whether the player holds a bash that can release the charges. */
  private static boolean bashes(PlayerRef player) {
    return Signature.works(BlockingBulwarkBash.ID, player) || Signature.works(TemperedAegis.ID, player);
  }

  private void showBuds(PlayerRef player, Store store) {
    boolean main = BlockingShields.isShield(player.inventory().mainHand())
        && !BlockingShields.isShield(player.inventory().offHand());
    FxArgs args = FxArgs.builder().integer("charges", store.charges).flag("main", main).build();
    if (store.buds == null || !store.buds.active()) {
      store.buds = Fx.attach(this, player, new FxCue(HerbalismFidelity.cueId(BUDS_CUE), args), FxKind.AESTHETIC, player);
    } else {
      store.buds.update(args);
    }
    Loc shield = FxAnchors.shield(player, main ? Hand.MAIN_HAND : Hand.OFF_HAND);
    Fx.now(this, shield, FxPriority.COMBAT, FxKind.AESTHETIC, player).particle(SPORES, 2, 0D, 0D, 0D, 0.1D, 0D);
    HudStatus.charges(player.uuid(), this, store.charges, byLevel(getConfig().maxChargesByLevel, getActiveLevel(player)));
  }

  private void cue(Loc center, double radius, int charges) {
    FxArgs args = FxArgs.builder().number("radius", radius).integer("charges", charges)
        .integer("ticks", getConfig().cloudTicks).build();
    HerbalismFidelity.cue(this, center, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, null,
        (FxEmitter fx) -> fx
            .burst(Particles.SPORE_BLOSSOM_AIR, Math.min(48, (int) Math.round(radius * 6D)), radius * 0.6D)
            .burst(SPORES, 8, radius * 0.4D)
            .chord(Sounds.BLOCK_FUNGUS_BREAK, 1.0F, 0.8F, PUFFER, 0.8F, 1.0F));
  }

  private static long ticks(long millis) {
    return Math.max(1L, (millis + 49L) / 50L);
  }

  private static final class Store {
    private volatile int charges;
    private volatile long lastCharge;
    private volatile long lastBlock;
    private volatile FxAttach buds;
  }

  private static final class Cloud {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final int level;
    private final Set<UUID> dosed = ConcurrentHashMap.newKeySet();
    private volatile TaskHandle task;
    private volatile boolean over;

    private Cloud(PlayerRef owner, Loc center, double radius, int level) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.level = level;
    }

    private void end() {
      over = true;
      if (task != null) {
        task.cancel();
      }
    }
  }

  @ConfigDescription("Blocked hits store spore charges in your shield; a shield bash releases them as a cloud that poisons, weakens and blinds the crowd to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most spore charges the shield holds at levels 1, 2 and 3.", impact = "Higher values allow a bigger burst.")
    int[] maxChargesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Poison amplifier on hostile mobs at levels 1, 2 and 3 (0 is Poison I).", impact = "Higher values poison harder.")
    int[] poisonAmpByLevel = {0, 0, 1};
    @ConfigDoc(value = "Weakness amplifier on hostile mobs (1 is Weakness II).", impact = "Higher values blunt their blows more.")
    int weaknessAmplifier = 1;
    @ConfigDoc(value = "Ticks of Poison and Weakness on a hostile mob.", impact = "Higher values keep the crowd weak longer.")
    int mobEffectTicks = 120;
    @ConfigDoc(value = "Ticks of Poison I and Weakness I on a player in the cloud.", impact = "Higher values make the cloud harsher in PvP.")
    int playerEffectTicks = 60;
    @ConfigDoc(value = "Cloud radius before charges, in blocks.", impact = "Higher values reach farther.")
    double baseRadius = 2D;
    @ConfigDoc(value = "Radius each charge adds, in blocks.", impact = "Higher values reward a longer guard.")
    double radiusPerCharge = 1D;
    @ConfigDoc(value = "Ticks the cloud lingers.", impact = "Higher values catch more mobs walking in.")
    int cloudTicks = 80;
    @ConfigDoc(value = "Ticks between the cloud's passes over the creatures in it.", impact = "Lower values catch walkers sooner at a small cost.")
    int pulseTicks = 10;
    @ConfigDoc(value = "Hostile mobs in the cloud drop any target farther than this from you, in blocks.", impact = "Lower values break more of their aim.")
    double keepTargetWithin = 4D;
    @ConfigDoc(value = "Charges a burst needs to leave the bashed mob unable to attack.", impact = "Lower values make the knockdown easier.")
    int knockdownCharges = 3;
    @ConfigDoc(value = "Ticks the bashed mob cannot attack after a big burst.", impact = "Higher values give a longer opening.")
    int knockdownTicks = 30;
    @ConfigDoc(value = "Least time between two charges, in milliseconds.", impact = "Lower values fill the shield faster.")
    long chargeSpacingMillis = 1_000L;
    @ConfigDoc(value = "Charges are lost this long after the last blocked hit, in milliseconds.", impact = "Higher values keep charges through longer pauses.")
    long chargeFadeMillis = 10_000L;
    @ConfigDoc(value = "Wait between two releases, in milliseconds.", impact = "Lower values allow bursts more often.")
    long releaseCooldownMillis = 6_000L;
  }
}
