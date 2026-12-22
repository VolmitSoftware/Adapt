package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Architect, second ability. A Brickbat block that lands on a creature unaware of you dazes it, and
 * your next melee hit on it is a Death Mark opening. The throw is judged as it lands, before its damage can provoke
 * the creature, and only a judged landing dazes once Brickbat's own checks let the hit through.
 */
public final class KnockoutBrick extends PairAbility<KnockoutBrick.Config> {
  static final Id CUE = StealthDeclarations.cue("knockout_brick");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final DataKey<Long> IMMUNE_UNTIL = DataKey.adapt("knockout_brick_immune", DataCodecs.LONG);
  private static final int MAX_JUDGED = 256;

  private final Map<UUID, Map<UUID, Long>> lastHits = playerState();
  private final Map<UUID, Judged> judged = new ConcurrentHashMap<>();
  private Subscription hits = Subscription.NONE;
  private Subscription reach = Subscription.NONE;

  private record Judged(UUID thrower, Id block, long atMillis) {
  }

  public KnockoutBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(ArchitectBrickbat.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    hits = ArchitectBrickbat.onHit(this::struck);
    reach = ArchitectBrickbat.rangeBonus(getId(), (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level > 0 ? byLevel(getConfig().rangeByLevel, level) : 0D;
    });
    BrickbatHits.onModded(getId(), this::landing);
  }

  @Override
  public void unregister() {
    hits.cancel();
    reach.cancel();
    BrickbatHits.onModded(getId(), (BrickbatHits.Throw ignored) -> {
    });
    judged.clear();
    lastHits.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().dazeTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().immunityMillis, 0), 3);
  }

  /** Judged before Brickbat's monitor deals the hit, so the damage cannot count against the throw. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BrickbatHits.Throw hit = BrickbatHits.of(e);
    if (hit != null) {
      landing(hit);
    }
  }

  /** Remembers the player's own hits, so a creature struck in the last few seconds is not unaware. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef striker = e.damager() instanceof PlayerRef player ? player
        : e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter ? shooter : null;
    if (striker == null || getActiveLevel(striker) <= 0 || striker.uuid().equals(e.entity().uuid())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Map<UUID, Long> struck = lastHits.computeIfAbsent(striker.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (struck.size() >= MAX_JUDGED) {
      struck.values().removeIf((Long at) -> now - at > getConfig().recentHitMillis);
    }
    struck.put(e.entity().uuid(), now);
  }

  void landing(BrickbatHits.Throw hit) {
    LivingRef target = hit.target();
    PlayerRef thrower = hit.thrower();
    if (target == null || target.isDead() || getActiveLevel(thrower) <= 0 || !readyToFire(thrower)
        || !unaware(thrower, target)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (judged.size() >= MAX_JUDGED) {
      judged.values().removeIf((Judged old) -> now - old.atMillis() > getConfig().landingWindowMillis);
    }
    judged.put(target.uuid(), new Judged(thrower.uuid(), hit.block(), now));
    StealthCore.quietHit(thrower, target.uuid(), getConfig().quietTicks);
  }

  /**
   * Unaware is stricter than unseen: no daze or daze immunity on it, not after the thrower, not struck by the thrower
   * lately, and Stealth's detection rules say it cannot see the thrower. A blinded, dazed creature fails the first two.
   */
  boolean unaware(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().millis();
    Long immune = target.data().get(IMMUNE_UNTIL);
    if (Roots.dazed(target) || (immune != null && immune > now)) {
      return false;
    }
    if (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return false;
    }
    Map<UUID, Long> struck = lastHits.get(player.uuid());
    Long last = struck == null ? null : struck.get(target.uuid());
    if (last != null && now - last < getConfig().recentHitMillis) {
      return false;
    }
    return StealthKit.unseenBy(player, target);
  }

  /** Brickbat's checks have passed and the block hit: a judged landing becomes the daze. */
  void struck(PlayerRef owner, LivingRef target) {
    Judged landed = judged.remove(target.uuid());
    if (landed == null || !landed.thrower().equals(owner.uuid()) || target.isDead()
        || AdaptApi.clock().millis() - landed.atMillis() > getConfig().landingWindowMillis) {
      return;
    }
    fire(owner, target, target.location(), false, landed);
  }

  @Override
  public Outcome run(BlockUse use) {
    Judged landed = context(Judged.class);
    if (landed == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    PlayerRef player = use.player();
    long now = AdaptApi.clock().millis();
    int ticks;
    if (target instanceof PlayerRef) {
      ticks = c.playerSlowTicks;
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, c.playerSlowAmplifier));
    } else {
      ticks = byLevel(c.dazeTicksByLevel, use.level());
      if (!Roots.daze(this, target, ticks, player)) {
        return Outcome.MISSED;
      }
      target.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
      DeathMark mark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
      if (mark != null) {
        mark.open(player, target, ticks * 50L);
      }
    }
    target.data().set(IMMUNE_UNTIL, now + (ticks * 50L) + c.immunityMillis);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, target, landed.block(), ticks);
    addStat(player, "stealth.knockout-brick.dazes", 1);
    return Outcome.QUIET;
  }

  private void cue(PlayerRef player, LivingRef target, Id block, int ticks) {
    Loc feet = target.location();
    double height = target.height();
    FxArgs args = FxArgs.builder().entity("target", target.uuid()).id("block", block).number("height", height)
        .integer("ticks", ticks).build();
    cue(feet, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
      emitter.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 8, 0D,
              height * FxAnchors.CONTACT_HEIGHT, 0D, 0.25D, 0.05D)
          .ring(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F), 0.45D, 5, height + 0.25D)
          .sound(Sounds.BLOCK_STONE_HIT, 0.9F, 0.6F);
    });
  }

  @ConfigDescription("A Brickbat block that hits a creature unaware of you dazes it and opens it for Death Mark.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a creature stays dazed at levels 1, 2 and 3, in ticks.", impact = "Higher values give a longer opening.")
    int[] dazeTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Brickbat throw range at levels 1, 2 and 3, in blocks; Brickbat's own range wins when longer.", impact = "Higher values open from further away.")
    double[] rangeByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Milliseconds after a daze ends before the same creature can be dazed again.", impact = "Lower values let one creature be dazed more often.")
    long immunityMillis = 12_000L;
    @ConfigDoc(value = "A creature you hit within this many milliseconds is not unaware of you.", impact = "Higher values need a longer wait before a second opener.")
    long recentHitMillis = 10_000L;
    @ConfigDoc(value = "Ticks a judged throw's own damage provokes nothing.", impact = "Higher values keep the throw quiet for slower bricks.")
    int quietTicks = 20;
    @ConfigDoc(value = "Milliseconds between a throw landing and its damage in which the daze still applies.", impact = "Higher values accept slower damage reports.")
    long landingWindowMillis = 3_000L;
    @ConfigDoc(value = "Ticks of Slowness a player hit this way gets instead of a daze.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Amplifier of that Slowness; 1 is Slowness II.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
