package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Enchanting leading Chronos, second ability: every Second Chance rewind, manual or a death save, opens a window in
 * which melee hits deal their enchantment bonus twice and reapply Fire Aspect, the first hit replays the bonus of the
 * hits landed in the rewound seconds, and natural mob kills take time off Second Chance, at most half its cooldown.
 */
public final class ReplayedRunes extends PairAbility<ReplayedRunes.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id BELL = Id.minecraft("block.bell.resonate");
  private static final Id TRIDENT_RETURN = Id.minecraft("item.trident.return");
  private static final int FIRE_TICKS_PER_LEVEL = 80;
  private static final double MARK_SIZE = 0.3D;

  private final Map<UUID, Deque<Hit>> hits = new ConcurrentHashMap<>();
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
  private Subscription rewindHook = Subscription.NONE;

  public ReplayedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    requires(SecondChance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, Format.duration(byLevel(config.windowMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(config.replayCapByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(config.refundMillisByLevel, level), 0), 3);
    statLore(v, Format.pc(config.maxRefundShare, 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    SecondChance rewind = owned(SecondChance.ID, SecondChance.class);
    if (rewind != null) {
      rewindHook = rewind.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (landed && getActiveLevel(player) > 0) {
          fire(player, null, player.location(), false, path);
        }
      });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SecondChance.Return path = context(SecondChance.Return.class);
    if (path == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    double recorded = 0D;
    Deque<Hit> recent = hits.remove(player.uuid());
    if (recent != null) {
      for (Hit hit : recent) {
        if (path.rewound(hit.at())) {
          recorded += hit.bonus();
        }
      }
    }
    long window = byLevel(config.windowMillisByLevel, use.level());
    long cooldown = ChronosHourglassGuard.DEATH_SAVE.remaining(player, now);
    long refundCap = cooldown <= 0L || cooldown == Long.MAX_VALUE ? 0L : (long) (cooldown * config.maxRefundShare);
    windows.put(player.uuid(), new Window(now + window, recorded, refundCap, use.level()));
    HudStatus.duration(player.uuid(), this, now, window);
    int ticks = (int) Math.max(1L, window / 50L);
    EnchantingCues.play(this, player, EnchantingDeclarations.CUE_REPLAYED_RUNES, FxArgs.builder().integer("ticks", ticks)
        .build(), FxPriority.COMBAT, player, (FxEmitter fx) -> fx.sound(BELL, 0.35F, 1.4F));
    EnchantingPairKit.packMark(this, FxAnchors.hand(player, Hand.MAIN_HAND), player, PackLook.TIME_HAND,
        SkillMaterial.CHRONOS_BRASS, new Vec3(MARK_SIZE, MARK_SIZE, MARK_SIZE), Quat.IDENTITY, ticks);
    return Outcome.QUIET;
  }

  /** Doubles the enchantment bonus of a hit in the window, and adds the replayed bonus to the first one. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void boost(EntityDamageByEntityEvent e) {
    if (windows.isEmpty() || e.isCancelled() || AbilityDamage.fixed(e) || AbilityDamage.dealing()) {
      return;
    }
    Adaptation.MeleeContext melee = resolveMeleeContext(e, QuickenedEdge::meleeWeapon);
    if (melee == null) {
      return;
    }
    PlayerRef player = melee.attacker();
    Window window = open(player);
    LivingRef target = melee.target();
    if (window == null || !TargetRules.harmable(this, player, target)) {
      return;
    }
    Config config = getConfig();
    ItemRef weapon = melee.weapon();
    boolean againstPlayer = target instanceof PlayerRef;
    double bonus = EnchantBoost.damageBonus(weapon, target);
    double extra = bonus * ((againstPlayer ? config.playerFactor : config.factor) - 1D);
    boolean first = !window.replayed;
    if (first) {
      window.replayed = true;
      double cap = againstPlayer ? config.playerReplayCap : byLevel(config.replayCapByLevel, window.level);
      extra += Math.min(cap, window.recorded);
    }
    if (extra > 0D) {
      e.setDamage(e.damage() + extra);
    }
    int fire = weapon == null ? 0 : weapon.enchantmentLevel(FIRE_ASPECT);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * FIRE_TICKS_PER_LEVEL));
    }
    if (first && window.recorded > 0D) {
      EnchantingCues.play(this, FxAnchors.contact(target, player.location()), EnchantingDeclarations.CUE_REPLAYED_RUNES_HIT,
          FxArgs.builder().vector("direction", flat(player)).build(), FxPriority.COMBAT, player,
          (FxEmitter fx) -> fx.particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
              .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 4, 0D, 0D, 0D, 0.2D, 0D));
    }
  }

  /** Records each melee hit's enchantment bonus so a rewind can replay the ones it takes back. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void record(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing()) {
      return;
    }
    Adaptation.MeleeContext melee = resolveMeleeContext(e, QuickenedEdge::meleeWeapon);
    if (melee == null || !TargetRules.harmable(this, melee.attacker(), melee.target())) {
      return;
    }
    double bonus = EnchantBoost.damageBonus(melee.weapon(), melee.target());
    if (bonus <= 0D) {
      return;
    }
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    Deque<Hit> recent = hits.computeIfAbsent(melee.attacker().uuid(), (UUID id) -> new ConcurrentLinkedDeque<>());
    recent.addLast(new Hit(now, bonus));
    while (recent.size() > config.maxHits || recent.peekFirst() != null && recent.peekFirst().at() < now - config.keepMillis) {
      recent.pollFirst();
    }
  }

  /** A natural mob killed by the player in the window takes time off Second Chance, up to the per-rewind cap. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (windows.isEmpty() || killer == null || e.entity() instanceof PlayerRef || Mutations.farmed(killer, e.entity())) {
      return;
    }
    Window window = open(killer);
    SecondChance rewind = owned(SecondChance.ID, SecondChance.class);
    if (window == null || rewind == null) {
      return;
    }
    long room = window.refundCap - window.refunded;
    long asked = Math.min(byLevel(getConfig().refundMillisByLevel, window.level), room);
    long taken = asked <= 0L ? 0L : rewind.reduceCooldown(killer, asked);
    if (taken <= 0L) {
      return;
    }
    window.refunded += taken;
    EnchantingCues.play(this, killer, EnchantingDeclarations.CUE_REPLAYED_RUNES_REFUND, FxArgs.EMPTY, FxPriority.COMBAT,
        killer, (FxEmitter fx) -> fx.sound(TRIDENT_RETURN, 0.4F, 1.3F));
  }

  private Window open(PlayerRef player) {
    Window window = windows.get(player.uuid());
    if (window == null) {
      return null;
    }
    if (AdaptApi.clock().millis() > window.endsAt || getActiveLevel(player) <= 0) {
      windows.remove(player.uuid(), window);
      return null;
    }
    return window;
  }

  private static Vec3 flat(PlayerRef player) {
    Vec3 look = player.location().direction().withY(0D);
    return look.lengthSquared() <= 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    hits.remove(id);
    if (windows.remove(id) != null) {
      HudStatus.clear(id, this, HudGlyph.DURATION);
    }
  }

  @Override
  public void unregister() {
    rewindHook.cancel();
    hits.clear();
    windows.clear();
    super.unregister();
  }

  private record Hit(long at, double bonus) {
  }

  private static final class Window {
    private final long endsAt;
    private final double recorded;
    private final long refundCap;
    private final int level;
    private volatile boolean replayed;
    private volatile long refunded;

    private Window(long endsAt, double recorded, long refundCap, int level) {
      this.endsAt = endsAt;
      this.recorded = recorded;
      this.refundCap = refundCap;
      this.level = level;
    }
  }

  @ConfigDescription("After a Second Chance rewind your enchanted hits land doubled for a few seconds, the first replays the hits the rewind took back, and kills shorten Second Chance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the window after a rewind lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time for doubled hits.")
    long[] windowMillisByLevel = {6000L, 8000L, 10000L};
    @ConfigDoc(value = "Most replayed enchantment damage the first hit adds against mobs at levels 1, 2 and 3.", impact = "Higher values make the first hit after a rewind land harder.")
    double[] replayCapByLevel = {20D, 30D, 40D};
    @ConfigDoc(value = "Second Chance cooldown each natural mob kill in the window takes off at levels 1, 2 and 3, in milliseconds.", impact = "Higher values bring the next rewind closer faster.")
    long[] refundMillisByLevel = {10000L, 15000L, 20000L};
    @ConfigDoc(value = "Most of the Second Chance cooldown one window can take off, as a share.", impact = "Higher values let kills shorten the cooldown further; 0.5 is half.")
    double maxRefundShare = 0.5D;
    @ConfigDoc(value = "How many times the enchantment bonus counts on mobs in the window.", impact = "Higher values hit mobs harder.")
    double factor = 2D;
    @ConfigDoc(value = "How many times the enchantment bonus counts on players in the window.", impact = "Higher values hit players harder.")
    double playerFactor = 1.5D;
    @ConfigDoc(value = "Most replayed enchantment damage the first hit adds against a player.", impact = "Higher values make the replay land harder on players.")
    double playerReplayCap = 10D;
    @ConfigDoc(value = "How far back hits are remembered for a replay, in milliseconds.", impact = "Higher values let longer rewinds replay more.")
    long keepMillis = 6000L;
    @ConfigDoc(value = "Most hits remembered per player.", impact = "Lower values save memory in long fights.")
    int maxHits = 64;
  }
}
