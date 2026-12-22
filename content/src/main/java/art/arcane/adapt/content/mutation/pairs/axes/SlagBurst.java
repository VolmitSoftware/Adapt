package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Nether, third ability: an axe kill, melee, Sundering Cleave arc or Worldsplitter throw, on a creature at
 * the killer's full Sunder shred bursts it in molten slag. Everything near takes fire damage scaled by the victim's
 * maximum health, burns and takes Sunder stacks. Kills made by the burst itself never burst, and a player bursts at
 * most once a second.
 */
public final class SlagBurst extends PairAbility<SlagBurst.Config> {
  private static final Id IN_FIRE = Id.minecraft("in_fire");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id SLAG = Id.minecraft("magma_block");
  private static final Vec3 SHARD = new Vec3(0.12D, 0.06D, 0.12D);
  private static final int MAX_EMBERS = 4;
  private static final int VICTIM_MEMORY_TICKS = 20;
  private static final ThreadLocal<Boolean> BURSTING = ThreadLocal.withInitial(() -> Boolean.FALSE);

  private final Map<UUID, Long> lastBurst = playerState();
  /** Creatures that already burst, by the tick they did, so a throw's late kill report does not burst them twice. */
  private final Map<UUID, Long> burst = new ConcurrentHashMap<>();
  private final Subscription hits;

  public SlagBurst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gilded_blackstone"));
    requires(SunderingCleave.ID);
    hits = Worldsplitter.onHit((PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) -> {
      if (killed) {
        killed(owner, target);
      }
    });
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().healthShareByLevel, level), 0), 2);
  }

  /** True while the attacker's Sundering Cleave holds {@code target} at its stack cap. */
  static boolean fullShred(PlayerRef attacker, LivingRef target) {
    SunderingCleave cleave = AxesKit.sunderingCleave(attacker);
    if (cleave == null) {
      return false;
    }
    int cap = cleave.getMaxStacks(cleave.getActiveLevel(attacker));
    return cap > 0 && cleave.stacks(attacker, target) >= cap;
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || BURSTING.get() || !axeKill(player, e)) {
      return;
    }
    killed(player, e.entity());
  }

  private static boolean axeKill(PlayerRef player, EntityDeathEvent e) {
    if (AxesKit.isThrownAxe(e.directDamager())) {
      return true;
    }
    return e.cause() == DamageCause.ENTITY_ATTACK && player.equals(e.directDamager())
        && AxesKit.countsAsAxe(player, player.inventory().mainHand());
  }

  private void killed(PlayerRef player, LivingRef victim) {
    if (BURSTING.get() || victim instanceof PlayerRef || getActiveLevel(player) <= 0 || !fullShred(player, victim)
        || burst.containsKey(victim.uuid())) {
      return;
    }
    fire(player, victim, victim.location(), false, new Kill(victim));
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    long now = AdaptApi.clock().tick();
    Long last = lastBurst.get(player.uuid());
    if (last != null && now - last < spacingTicks()) {
      return Outcome.MISSED;
    }
    lastBurst.put(player.uuid(), now);
    remember(kill.victim().uuid(), now);
    int level = use.level();
    double radius = byLevel(c.radiusByLevel, level);
    double damage = Math.min(byLevel(c.maxDamageByLevel, level),
        Math.max(c.minDamage, kill.victim().maxHealth() * byLevel(c.healthShareByLevel, level)));
    Loc center = kill.victim().location();
    List<LivingRef> struck = new ArrayList<>();
    for (LivingRef target : AxesKit.around(player, center, radius)) {
      if (target.uuid().equals(kill.victim().uuid()) || !(target instanceof PlayerRef) && TargetRules.claimed(target)
          || !TargetRules.harmable(this, player, target)) {
        continue;
      }
      boolean rival = target instanceof PlayerRef;
      scorch(player, target, rival ? Math.min(damage, c.playerMaxDamage) : damage,
          (rival ? c.playerBurnSeconds : byLevel(c.burnSecondsByLevel, level)) * 20);
      AxesKit.addSunder(player, target, rival ? c.playerShredStacks : c.shredStacks);
      struck.add(target);
    }
    show(player, kill.victim(), radius, struck);
    HudStatus.cooldown(player, this, c.spacingMillis);
    addStat(player, "axes.slag-burst.bursts", 1);
    return Outcome.QUIET;
  }

  /** Fire damage and burning, which a fire-proof creature or one under Fire Resistance ignores entirely. */
  private static void scorch(PlayerRef player, LivingRef target, double damage, int burnTicks) {
    if (target.fireImmune() || target.hasEffect(FIRE_RESISTANCE)) {
      return;
    }
    BURSTING.set(Boolean.TRUE);
    try {
      AbilityDamage.dealAs(target, damage, IN_FIRE, player);
    } finally {
      BURSTING.set(Boolean.FALSE);
    }
    target.setFireTicks(Math.max(target.fireTicks(), burnTicks));
  }

  private void remember(UUID victim, long now) {
    burst.values().removeIf((Long at) -> now - at > VICTIM_MEMORY_TICKS);
    burst.put(victim, now);
  }

  private long spacingTicks() {
    return Math.max(1L, getConfig().spacingMillis / 50L);
  }

  /** The body cracks and spits a low dome of slag; embers fall on each creature hit. */
  private void show(PlayerRef player, LivingRef victim, double radius, List<LivingRef> struck) {
    Loc at = victim.location().add(0D, victim.height() * 0.4D, 0D);
    Vec3 away = at.position().subtract(player.location().position());
    FxArgs.Builder args = FxArgs.builder().number("radius", radius).number("height", victim.height());
    int embers = Math.min(MAX_EMBERS, struck.size());
    args.integer("hits", embers);
    for (int index = 0; index < embers; index++) {
      LivingRef hit = struck.get(index);
      args.vector("hit" + index, hit.location().position().add(0D, hit.height(), 0D));
    }
    AxeShards.pack(this, player, at, away, PackLook.FRAGMENT, SkillMaterial.NETHER_EMBER, 4, SHARD, radius * 0.4D, 0.4D, 4, 6);
    cue(at, new FxCue(AxesDeclarations.CUE_SLAG_BURST, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.dome(Particles.FLAME, radius * 0.5D, 16)
              .particle(Particles.LAVA, 6, 0D, 0.2D, 0D, radius * 0.3D, 0D)
              .particle(Particles.dust(SkillMaterial.NETHER_CRUST, 0.7F), 6, 0D, 0.1D, 0D, 0.3D, 0D)
              .chord(Sounds.BLOCK_LAVA_POP, 0.9F, 0.8F, Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, 1.2F);
          AxeShards.blocks(this, player, at, away, SLAG, 4, SHARD, radius * 0.4D, 0.4D, 16);
        });
  }

  @Override
  public void unregister() {
    hits.cancel();
    burst.clear();
    super.unregister();
  }

  private record Kill(LivingRef victim) {
  }

  @ConfigDescription("Axe kills on fully shredded creatures burst in molten slag that burns and shreds everything near them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the burst at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of the pack.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the killed creature's maximum health dealt as fire damage at levels 1, 2 and 3.", impact = "Higher values hurt more after big kills.")
    double[] healthShareByLevel = {0.25D, 0.35D, 0.45D};
    @ConfigDoc(value = "Least fire damage the burst deals to a creature.", impact = "Higher values make small kills matter more.")
    double minDamage = 3D;
    @ConfigDoc(value = "Most fire damage the burst deals to a creature at levels 1, 2 and 3.", impact = "Higher values let big kills hit harder.")
    double[] maxDamageByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Seconds creatures in the burst burn at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] burnSecondsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Sunder stacks each creature in the burst takes.", impact = "Higher values set up the next burst sooner.")
    int shredStacks = 2;
    @ConfigDoc(value = "Milliseconds between two bursts of one player.", impact = "Lower values let chains run faster.")
    long spacingMillis = 1_000L;
    @ConfigDoc(value = "Most fire damage a player in the burst takes.", impact = "Higher values make the burst more dangerous in PvP.")
    double playerMaxDamage = 4D;
    @ConfigDoc(value = "Seconds a player in the burst burns.", impact = "Higher values burn players longer.")
    int playerBurnSeconds = 2;
    @ConfigDoc(value = "Sunder stacks a player in the burst takes.", impact = "Higher values shred players more.")
    int playerShredStacks = 1;
  }
}
