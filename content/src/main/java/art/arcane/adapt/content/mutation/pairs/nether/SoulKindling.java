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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Enchanting, first ability: Fire Aspect and Flame burn as a soul fire sear that also hurts fire-immune
 * mobs, and a natural mob that dies while seared by you, having taken most of its health from you and no environmental
 * damage, drops more experience.
 */
public final class SoulKindling extends PairAbility<SoulKindling.Config> {
  static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  static final Id FLAME = Id.minecraft("flame");
  private static final DataKey<Integer> FLAMED = DataKey.adapt("nether-enchanting-flamed", DataCodecs.INT);
  private static final int PRUNE_AT = 256;
  private static final Id BLAZE_BURN = Id.minecraft("entity.blaze.burn");
  private final Map<UUID, Seared> seared = new ConcurrentHashMap<>();

  public SoulKindling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_torch"));
  }

  @Override
  public void unregister() {
    seared.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().xpMultiplierByLevel, level), 1) + "x", 2);
    statLore(v, Format.pc(getConfig().minDamageShare, 0), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (e.isCancelled() || !(projectile.shooter() instanceof PlayerRef shooter) || getActiveLevel(shooter) <= 0) {
      return;
    }
    ItemRef bow = shooter.inventory().mainHand();
    if (bow != null && !bow.isEmpty() && bow.enchantmentLevel(FLAME) > 0) {
      projectile.data().set(FLAMED, getConfig().flameTicks);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext melee = resolveMeleeContext(e, (ItemRef hand) -> hand.enchantmentLevel(FIRE_ASPECT) > 0);
    if (melee != null) {
      int ticks = melee.mainHand().enchantmentLevel(FIRE_ASPECT) * getConfig().fireAspectTicksPerLevel;
      fire(melee.attacker(), melee.target(), melee.target().location(), false, new Searing(melee.target(), ticks));
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e, (ProjectileRef p) -> p.data().has(FLAMED));
    if (shot != null) {
      int ticks = shot.projectile().data().getOrDefault(FLAMED, getConfig().flameTicks);
      fire(shot.attacker(),shot.target(), shot.target().location(), false, new Searing(shot.target(), ticks));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Seared mark = seared.remove(victim.uuid());
    if (e.platformCancelled() || mark == null || victim instanceof PlayerRef || e.droppedExp() <= 0
        || mark.until < AdaptApi.clock().millis() || victim.isInWater()) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(mark.owner);
    if (owner == null || getActiveLevel(owner) <= 0
        || KillRules.playerShare(victim, owner.uuid()) < getConfig().minDamageShare
        || KillRules.environmentalRecently(victim, KillRules.FARM_WINDOW_MILLIS)) {
      return;
    }
    fire(owner, victim, victim.location(), Mutations.farmed(owner, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death != null) {
      return pay(use, death);
    }
    Searing searing = context(Searing.class);
    if (searing == null) {
      return Outcome.MISSED;
    }
    return sear(use, searing);
  }

  private Outcome sear(BlockUse use, Searing searing) {
    PlayerRef player = use.player();
    LivingRef target = searing.target;
    boolean isPlayer = target instanceof PlayerRef;
    double dps = isPlayer ? getConfig().playerSearDps : byLevel(getConfig().searDpsByLevel, use.level());
    if (!NetherBurn.sear(this, target, dps, searing.ticks, player)) {
      return Outcome.MISSED;
    }
    if (!isPlayer) {
      long now = AdaptApi.clock().millis();
      if (seared.size() > PRUNE_AT) {
        seared.values().removeIf((Seared held) -> held.until < now);
      }
      seared.put(target.uuid(), new Seared(player.uuid(), now + searing.ticks * 50L));
    }
    cue(target, new FxCue(NetherDeclarations.Cues.SOUL_KINDLING, FxArgs.builder().integer("ticks", searing.ticks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 4, 0D, target.height() * 0.5D, 0D, 0.25D, 0.02D)
            .sound(BLAZE_BURN, 0.25F, 1.3F));
    return Outcome.QUIET;
  }

  private Outcome pay(BlockUse use, EntityDeathEvent death) {
    double multiplier = byLevel(getConfig().xpMultiplierByLevel, use.level());
    death.setDroppedExp((int) Math.round(death.droppedExp() * multiplier));
    cue(death.entity().location().add(0D, 0.6D, 0D), new FxCue(NetherDeclarations.Cues.SOUL_KINDLING,
            FxArgs.builder().flag("xp", true).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
            .burst(Particles.SOUL_FIRE_FLAME, 10, 0.4D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9F, 0.8F));
    return Outcome.QUIET;
  }

  private record Searing(LivingRef target, int ticks) {
  }

  private record Seared(UUID owner, long until) {
  }

  @ConfigDescription("Fire Aspect and Flame burn as soul fire for you, and burned natural kills drop more experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sear damage per second on mobs, at levels 1, 2 and 3.", impact = "Higher values burn faster.")
    double[] searDpsByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Sear damage per second on players, who take about vanilla burn damage.", impact = "Higher values make the sear stronger in PvP.")
    double playerSearDps = 1D;
    @ConfigDoc(value = "Sear ticks per Fire Aspect level.", impact = "Higher values burn longer; vanilla gives 4 seconds per level.")
    int fireAspectTicksPerLevel = 80;
    @ConfigDoc(value = "Sear ticks for a Flame arrow.", impact = "Higher values burn longer; vanilla gives 5 seconds.")
    int flameTicks = 100;
    @ConfigDoc(value = "Experience multiplier on a natural mob that dies while seared by you, at levels 1, 2 and 3.", impact = "Higher values drop more experience.")
    double[] xpMultiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Share of the mob's maximum health you must have dealt this life for the experience bonus.", impact = "Higher values require more of the kill to be yours.")
    double minDamageShare = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
