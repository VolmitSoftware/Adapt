package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;

/**
 * Discovery leading Blocking, second ability: a raised shield also stops melee hits and shots from behind and the
 * sides when they come from a species you have studied, and from mobs you have read with Insight at level 2 and up.
 */
public final class KnownHabits extends PairAbility<KnownHabits.Config> {
  static final Id CUE = Id.adapt("discovery/known_habits");
  private static final Set<DamageCause> BLOCKABLE = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);

  public KnownHabits(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, onOff(level >= getConfig().readLevel), 1);
    statLore(v, onOff(level >= getConfig().upgradeLevel), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || !BLOCKABLE.contains(e.cause())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isBlocking() || !ReadTheStrike.shielded(player) || player.hasCooldown(BlockingShields.SHIELD)
        || !wearable(player) || BlockingShields.inFront(player, e.damager())) {
      return;
    }
    MobRef mob = mobBehind(e.damager());
    if (mob == null || !known(player, mob, level)) {
      return;
    }
    fire(player, mob, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setCancelled(true);
    ShieldAbility.Guard.takeOnShield(this, player, e.damage());
    if (use.level() >= getConfig().upgradeLevel) {
      feedBlockUpgrades(player, e);
    }
    Vec3 away = e.damager().location().position().subtract(player.location().position()).withY(0D);
    Vec3 from = away.lengthSquared() < 1.0E-6D ? player.location().direction().withY(0D) : away;
    FxArgs args = FxArgs.builder().vector("from", from.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : from.normalize())
        .build();
    cue(player.location(), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .sound(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.0F));
    return Outcome.QUIET;
  }

  private void feedBlockUpgrades(PlayerRef player, EntityDamageByEntityEvent e) {
    MirrorGuard.notifyBlocked(player, e);
    MirrorGuard mirror = owned(MirrorGuard.ID, MirrorGuard.class);
    if (mirror != null) {
      mirror.blocked(player, e);
    }
    TemperedAegis aegis = owned(TemperedAegis.ID, TemperedAegis.class);
    if (aegis != null) {
      aegis.blocked(player, e);
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (attacker != null && !Mutations.farmed(player, attacker)) {
      ShieldAbility.creditBlock(player, attacker, e);
    }
  }

  private boolean known(PlayerRef player, MobRef mob, int level) {
    return SpeciesBank.has(player, mob.type())
        || (level >= getConfig().readLevel && InsightReads.readWithin(player, mob, getConfig().readWindowMillis));
  }

  /** The mob behind a melee hit or the shooter of a projectile; null for players, and for anything that is not a mob. */
  static @Nullable MobRef mobBehind(EntityRef damager) {
    EntityRef source = damager;
    if (damager instanceof ProjectileRef projectile) {
      source = projectile.shooter();
    }
    return source instanceof MobRef mob ? mob : null;
  }

  /** A shield with more than its last durability point left, which could take the wear. */
  private static boolean wearable(PlayerRef player) {
    ItemRef shield = BlockingShields.preferred(player);
    return BlockingShields.isShield(shield) && shield.maxDamage() - shield.damage() > 1;
  }

  @ConfigDescription("A raised shield also blocks melee hits and shots from any side by studied species and, from level 2, mobs you have read.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a read mob stays covered, in milliseconds.", impact = "Higher values cover read mobs for longer.")
    long readWindowMillis = 10_000L;
    @ConfigDoc(value = "Level from which a mob read with Insight is covered whatever its species.", impact = "Lower values cover read mobs at lower levels.")
    int readLevel = 2;
    @ConfigDoc(value = "Level from which a flank block also feeds Mirror Guard and Tempered Aegis.", impact = "Lower values feed them at lower levels.")
    int upgradeLevel = 3;
  }
}
