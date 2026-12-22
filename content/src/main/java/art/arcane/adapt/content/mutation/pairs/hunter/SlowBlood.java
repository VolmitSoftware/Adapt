package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Chronos, third ability: creatures on your blood trail bleed out in slow time. They are slowed, cannot
 * regenerate, swing less often and their shots at you fly slower at full damage; players are only slowed briefly.
 */
public final class SlowBlood extends PairAbility<SlowBlood.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double PACK_REACH = 32D;
  private final Map<UUID, Hold> held = new ConcurrentHashMap<>();
  private final Map<UUID, Long> gates = new ConcurrentHashMap<>();
  private final Map<UUID, Long> playerSlowedAt = new ConcurrentHashMap<>();

  public SlowBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    setInterval(1_000L);
    requires(StalkersTrail.ID, FrozenMoment.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.slowAmplifierByLevel, level) + 1, 1);
    statLore(v, Format.pc(byLevel(c.attackSlowByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(c.projectileSpeedByLevel, level), 0), 3);
    statLore(v, Format.duration(c.playerSlowMillis, 0), 4);
  }

  @Override
  public void unregister() {
    held.clear();
    gates.clear();
    playerSlowedAt.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    held.values().removeIf((Hold hold) -> hold.until() <= now);
    gates.values().removeIf((Long until) -> until <= now);
    playerSlowedAt.values().removeIf((Long at) -> at + getConfig().playerSlowMillis + getConfig().playerImmuneMillis <= now);
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, null, false, new Pulse()));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(Pulse.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (stalkers == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> trailed = stalkers.trailedBy(player, getConfig().range);
    for (LivingRef creature : trailed) {
      AdaptApi.scheduler().runEntity(creature, () -> bleed(player, creature, use.level()));
    }
    return trailed.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
  }

  /** One second of slow time on a creature of the player's trail. */
  void bleed(PlayerRef player, LivingRef creature, int level) {
    if (!creature.isValid() || creature.isDead() || !TargetRules.harmable(this, player, creature)) {
      return;
    }
    Config c = getConfig();
    long now = System.currentTimeMillis();
    if (creature instanceof PlayerRef) {
      long since = now - playerSlowedAt.computeIfAbsent(creature.uuid(), (UUID ignored) -> now);
      long left = c.playerSlowMillis - since;
      if (left > 0L) {
        creature.addEffect(EffectInstance.of(SLOWNESS, (int) Math.max(1L, Math.min(c.refreshTicks, left / 50L)),
            c.playerSlowAmplifier));
        drip(player, creature);
      }
      return;
    }
    creature.addEffect(EffectInstance.of(SLOWNESS, c.refreshTicks, byLevel(c.slowAmplifierByLevel, level)));
    if (!TargetRules.isBoss(creature)) {
      held.put(creature.uuid(), new Hold(player.uuid(), level, now + c.refreshTicks * 50L));
    }
    drip(player, creature);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    if (!e.isCancelled() && hold(e.entity()) != null) {
      e.setCancelled(true);
    }
  }

  /** A melee swing by a held mob that comes before its stretched interval is up does not land. */
  @Handle(priority = EventPriority.HIGH)
  public void gate(EntityDamageByEntityEvent e) {
    Long until = e.cause() == DamageCause.ENTITY_ATTACK ? gates.get(e.damager().uuid()) : null;
    if (!e.isCancelled() && until != null && System.currentTimeMillis() < until && hold(e.damager()) != null) {
      e.setCancelled(true);
    }
  }

  /** After a held mob lands a melee hit, its next one comes later by the level's share of its swing. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Hold hold = e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK ? null : hold(e.damager());
    if (hold == null || !(e.damager() instanceof MobRef mob)) {
      return;
    }
    double slow = Math.max(0D, Math.min(0.9D, byLevel(getConfig().attackSlowByLevel, hold.level())));
    int extra = (int) Math.round(getConfig().swingTicks * slow / (1D - slow));
    if (extra > 0 && !mob.delayAttack(extra)) {
      gates.put(mob.uuid(), System.currentTimeMillis() + (getConfig().swingTicks + extra) * 50L);
    }
  }

  /** A held mob's shot at the hunter flies at the level's speed, its damage set so the slower flight hits as hard. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef shot = e.projectile();
    Hold hold = e.isCancelled() ? null : hold(shot.shooter());
    if (hold == null || !(shot.shooter() instanceof MobRef mob) || mob.target() == null
        || !hold.owner().equals(mob.target().uuid())) {
      return;
    }
    double factor = Math.max(0.1D, Math.min(1D, byLevel(getConfig().projectileSpeedByLevel, hold.level())));
    shot.setVelocity(shot.velocity().multiply(factor));
    if (shot.damage() > 0D) {
      shot.setDamage(shot.damage() / factor);
    }
  }

  private Hold hold(EntityRef entity) {
    if (entity == null) {
      return null;
    }
    Hold hold = held.get(entity.uuid());
    return hold == null || hold.until() <= System.currentTimeMillis() ? null : hold;
  }

  /** A large slow drop of blood falls from the creature to the ground; only the hunter sees it, and it makes no sound. */
  private void drip(PlayerRef player, LivingRef creature) {
    Loc at = creature.location().add(0D, creature.height() * 0.6D, 0D);
    double fall = creature.height() * 0.6D;
    cue(at, new FxCue(HunterPairCues.SLOW_BLOOD, FxArgs.builder().number("fall", fall).integer("ticks", getConfig().refreshTicks)
            .entity("viewer", player.uuid()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.only(player)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 1.6F), 2, 0D, 0D, 0D, 0.15D, 0D));
    if (PackScene.viewerNear(at, PACK_REACH)) {
      PackScene scene = PackScene.open(this, at, PACK_REACH, getConfig().refreshTicks, FxKind.AESTHETIC, player, 1D,
          (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()));
      if (scene != null) {
        int drop = scene.part(PackLook.BLOOD_SMALL, SkillMaterial.HUNTER_BLOOD, Vec3.ZERO, new Vec3(0.2D, 0.2D, 0.2D),
            Quat.IDENTITY, 0D);
        scene.show();
        if (drop >= 0) {
          scene.move(drop, new Vec3(0D, -fall, 0D), new Vec3(0.2D, 0.2D, 0.2D), Math.max(1, getConfig().refreshTicks - 6));
        }
        scene.later(Math.max(1, getConfig().refreshTicks - 6), () -> scene.end(6, 0.3D));
      }
    }
  }

  private record Hold(UUID owner, int level, long until) {
  }

  private record Pulse() {
  }

  @ConfigDescription("Creatures on your blood trail are slowed, cannot regenerate, attack less often and shoot slower at you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness amplifier on trailed creatures at levels 1, 2 and 3; 0 is Slowness I.", impact = "Higher values hold them more firmly.")
    int[] slowAmplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "Share by which trailed melee mobs swing less often at levels 1, 2 and 3.", impact = "Higher values leave longer gaps between their swings.")
    double[] attackSlowByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Speed of a trailed mob's shot at you at levels 1, 2 and 3, as a share of its normal speed.", impact = "Lower values give more time to dodge; damage stays as at full speed.")
    double[] projectileSpeedByLevel = {0.7D, 0.6D, 0.5D};
    @ConfigDoc(value = "How far trailed creatures may be from you, in blocks.", impact = "Higher values reach further along the trail.")
    double range = 24D;
    @ConfigDoc(value = "Longest a player on your trail stays slowed, in milliseconds.", impact = "Higher values slow players longer.")
    long playerSlowMillis = 6_000L;
    @ConfigDoc(value = "How long a player cannot be slowed again afterwards, in milliseconds.", impact = "Higher values slow players more rarely.")
    long playerImmuneMillis = 20_000L;
    @ConfigDoc(value = "Slowness amplifier on players; 0 is Slowness I.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Ticks each refresh of the slow lasts; refreshed every second.", impact = "Higher values keep the slow through a late refresh.")
    int refreshTicks = 30;
    @ConfigDoc(value = "A melee mob's normal ticks between swings, which the attack slow stretches.", impact = "Match it to the mobs' attack cooldown.")
    int swingTicks = 20;
  }
}
