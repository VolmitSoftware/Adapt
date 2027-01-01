package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSpears;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Kinetics, first ability: every hit your raised shield blocks stores its force, and your next mace or
 * spear hit within a few seconds of the last block throws it all back as damage and knockback. Blocked arrows still
 * fly back faster.
 */
public final class Recoil extends ShieldAbility<Recoil.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SPEAR_PROBE = Id.minecraft("iron_spear");
  private static final Id CHARGE = Id.minecraft("block.respawn_anchor.charge");
  private static final Id SMASH = Id.minecraft("item.mace.smash_ground");
  private static final int PHASE_STORE = 0;
  private static final int PHASE_RELEASE = 1;
  private final BlockingMirror mirror = new BlockingMirror(this, "recoil-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));
  private final Map<UUID, Long> returned = playerState();
  private final Map<UUID, Store> stores = playerState();

  public Recoil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"), Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().releaseShareByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().arrowSpeedByLevel, level), 1), 3);
  }

  /** The force the player holds now; 0 once the release window since the last block has passed. */
  public double stored(PlayerRef p) {
    Store store = stores.get(p.uuid());
    if (store == null) {
      return 0D;
    }
    if (AdaptApi.clock().millis() - store.lastBlock > getConfig().windowMillis) {
      stores.remove(p.uuid(), store);
      return 0D;
    }
    return store.force;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void spring(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef shot) {
      mirror.applyReflectedDamage(e, shot);
    }
    if (!(e.damager() instanceof ProjectileRef shot) || !ARROW.equals(shot.type()) || BlockingMirror.reflected(shot)
        || !(e.entity() instanceof PlayerRef p) || BlockingShields.blocker(this, e) == null || getActiveLevel(p) <= 0
        || !mirror.accepting() || AdaptApi.clock().millis() < returned.getOrDefault(p.uuid(), 0L)) {
      return;
    }
    double speed = byLevel(getConfig().arrowSpeedByLevel, getActiveLevel(p));
    if (mirror.reflect(p, shot, new BlockingMirror.Shot(speed, 1D, 0L, 0.08D, 1.2D * speed))) {
      returned.put(p.uuid(), AdaptApi.clock().millis() + getConfig().arrowCooldownMillis);
      HudStatus.cooldown(p, this, getConfig().arrowCooldownMillis);
      e.setCancelled(true);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker == null || hit.damager() instanceof ProjectileRef || Mutations.farmed(defender, attacker)) {
      return;
    }
    double force = hit.blockedDamage() > 0D ? hit.blockedDamage() : hit.damage();
    if (!(force > 0D)) {
      return;
    }
    double cap = byLevel(getConfig().capByLevel, getActiveLevel(defender));
    double held = Math.min(cap, stored(defender) + force);
    stores.put(defender.uuid(), new Store(held, AdaptApi.clock().millis()));
    GuardFx.cue(this, defender, BlockingDeclarations.CUE_RECOIL, FxArgs.builder().integer("phase", PHASE_STORE)
            .number("charge", held / cap).vector("dir", GuardFx.level(defender)).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, defender, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 3, 0.25D, 0.6F)
            .sound(CHARGE, 0.35F, 0.9F + (float) (0.6D * held / cap)));
  }

  /** A mace or spear hit within the window spends the store; a Primed Smash is such a hit and spends it too. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void strike(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && getActiveLevel(p) > 0) {
      spend(p, target, e);
    }
  }

  private void spend(PlayerRef p, LivingRef target, EntityDamageByEntityEvent hit) {
    double held = stored(p);
    if (held <= 0D || !releases(p, p.inventory().mainHand()) || !canDamageTarget(p, target)) {
      return;
    }
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    double force = player ? Math.min(held, c.playerCap) : held;
    double bonus = force * byLevel(c.releaseShareByLevel, getActiveLevel(p)) * (player ? c.playerShare : 1D);
    if (fire(p, target, target.location(), false, new Release(hit, bonus))) {
      stores.remove(p.uuid());
    }
  }

  /** A mace, a spear, or a trident where the game has no spears. */
  private static boolean releases(PlayerRef p, ItemRef hand) {
    return ItemKinds.isMace(hand) || KineticsSpears.holds(p, hand)
        || (ItemKinds.isTrident(hand) && !AdaptApi.platform().host().items().isItem(SPEAR_PROBE));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Release release = context(Release.class);
    if (target == null || release == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    release.hit().setDamage(release.hit().damage() + release.bonus());
    KineticsWindburst.push(p, target, Math.min(c.maxKnockback, release.bonus() * c.knockbackPerDamage));
    double radius = Math.min(c.maxRingRadius, c.ringRadiusBase + release.bonus() * c.ringRadiusPerDamage);
    GuardFx.cue(this, target.location(), BlockingDeclarations.CUE_RECOIL, FxArgs.builder()
            .integer("phase", PHASE_RELEASE).number("radius", radius).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.KINETICS_IMPACT, radius, 14, 0.8F)
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 4, 0.3D, 0.6F)
            .sound(SMASH, 0.8F, 1.0F));
    GuardFx.packCard(this, target.location().add(0D, 0.05D, 0D), p, PackLook.SHOCK_RING, SkillMaterial.KINETICS_IMPACT,
        radius * 2D, Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)), 6, (PlayerRef viewer) -> true);
    return Outcome.QUIET;
  }

  /** The force one player holds and when the last block added to it. */
  private record Store(double force, long lastBlock) {
  }

  /** The hit a release rides on and the damage it adds, carried into {@link #run}. */
  private record Release(EntityDamageByEntityEvent hit, double bonus) {
  }

  @ConfigDescription("Hits your shield blocks store their force; your next mace or spear hit within a few seconds releases it as extra damage and knockback. Blocked arrows still fly back faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most force stored at levels 1, 2 and 3, in points of blocked damage.", impact = "Higher values let more blocks build up.")
    double[] capByLevel = {20D, 30D, 40D};
    @ConfigDoc(value = "Share of the stored force a release adds as damage at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] releaseShareByLevel = {0.6D, 0.8D, 1.0D};
    @ConfigDoc(value = "Most stored force a release on a player spends.", impact = "Higher values hit players harder.")
    double playerCap = 12D;
    @ConfigDoc(value = "Share of the release a player takes.", impact = "Higher values hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Time after the last block in which a hit still releases the force, in milliseconds.", impact = "Higher values give more time to swing.")
    long windowMillis = 4_000L;
    @ConfigDoc(value = "Knockback speed per point of released damage.", impact = "Higher values throw targets farther.")
    double knockbackPerDamage = 0.06D;
    @ConfigDoc(value = "Most knockback speed of one release.", impact = "Higher values let big releases throw farther.")
    double maxKnockback = 1.6D;
    @ConfigDoc(value = "Radius of the release ring before any force, in blocks.", impact = "Higher values draw a wider ring.")
    double ringRadiusBase = 0.6D;
    @ConfigDoc(value = "Ring radius added per point of released damage, in blocks.", impact = "Higher values draw big releases wider.")
    double ringRadiusPerDamage = 0.05D;
    @ConfigDoc(value = "Widest release ring, in blocks.", impact = "Higher values draw the largest releases wider.")
    double maxRingRadius = 2.5D;
    @ConfigDoc(value = "Speed of a blocked arrow sent back, as a multiple of how fast it came, at levels 1, 2 and 3.", impact = "Higher values send arrows back harder.")
    double[] arrowSpeedByLevel = {1.3D, 1.6D, 2D};
    @ConfigDoc(value = "Time between arrows sent back, in milliseconds.", impact = "Lower values send more arrows back.")
    long arrowCooldownMillis = 2_000L;
  }
}
