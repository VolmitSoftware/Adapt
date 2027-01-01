package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Discovery, second ability: against a species whose Field Notes you have banked, the parry window is
 * several times as long, and a parried shot from one flies back at its shooter. Every other parry reaction the player
 * owns reads the same longer window.
 */
public final class Foresight extends ShieldAbility<Foresight.Config> {
  private static final GlowLayer GLOW = new GlowLayer(Id.adapt("glow/blocking_foresight"), 610);
  private static final Id SPYGLASS = Id.minecraft("item.spyglass.use");

  private final BlockingMirror mirror = new BlockingMirror(this, "foresight-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> {
      });

  public Foresight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"), Hook.PARRY);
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
    statLore(v, Format.duration(windowAtCap(level), 0), 1);
    statLore(v, Format.pc(getConfig().belowCapShare, 0), 2);
  }

  @Override
  protected long parryWindowMillis(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    return attacker == null ? PARRY_WINDOW_MILLIS : window(defender, attacker);
  }

  /** The parry window against {@code attacker}: longer for a studied species, the plain window otherwise. */
  long window(PlayerRef defender, LivingRef attacker) {
    Config c = getConfig();
    double share = TargetRules.isBoss(attacker) ? 0D : WeakPoint.studyShare(defender, attacker, c.belowCapShare);
    if (share <= 0D) {
      return PARRY_WINDOW_MILLIS;
    }
    double multiplier = byLevel(c.windowMultiplierByLevel, getActiveLevel(defender));
    return Math.round(PARRY_WINDOW_MILLIS * (1D + (Math.max(1D, multiplier) - 1D) * share));
  }

  private long windowAtCap(int level) {
    return Math.round(PARRY_WINDOW_MILLIS * Math.max(1D, byLevel(getConfig().windowMultiplierByLevel, level)));
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (hit.damager() instanceof ProjectileRef shot && attacker != null && !BlockingMirror.reflected(shot)
        && window(defender, attacker) > PARRY_WINDOW_MILLIS) {
      fire(defender, attacker, null, false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    Config c = getConfig();
    if (shot == null || !shot.isValid() || !mirror.accepting() || !mirror.reflect(use.player(), shot,
        new BlockingMirror.Shot(1D, 1D, 0L, c.minReturnSpeed * c.minReturnSpeed, c.fallbackSpeed))) {
      return Outcome.MISSED;
    }
    trail(use.player(), shot);
    return Outcome.QUIET;
  }

  /** The studied creatures coming for you show a faint private outline as the raise opens their longer window. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void raised(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !BlockingShields.isShield(e.item()) || getActiveLevel(p) <= 0 || !usable()) {
      return;
    }
    Config c = getConfig();
    int outlined = 0;
    for (EntityRef near : p.nearbyEntities(c.outlineRadius, c.outlineRadius, c.outlineRadius)) {
      if (outlined >= c.maxOutlined) {
        return;
      }
      if (near instanceof MobRef mob && mob.isValid() && !mob.isDead() && mob.target() != null
          && p.uuid().equals(mob.target().uuid())) {
        long window = window(p, mob);
        if (window > PARRY_WINDOW_MILLIS) {
          ViewerGlowPort.current().setFor(GLOW, mob, p, SkillMaterial.DISCOVERY_GLINT, (int) Math.max(1L, window / 50L));
          outlined++;
        }
      }
    }
  }

  /** The pale blue trail of a shot sent back, with a high spyglass note as it leaves. */
  private void trail(PlayerRef p, ProjectileRef shot) {
    Config c = getConfig();
    FxAttach drawn = Fx.attach(this, shot, new FxCue(BlockingDeclarations.CUE_FORESIGHT,
        FxArgs.builder().integer("ticks", c.trailTicks).build()), FxKind.AESTHETIC, p);
    if (drawn.active()) {
      AdaptApi.scheduler().runEntity(shot, drawn::end, c.trailTicks, drawn::end);
      return;
    }
    Fx.now(this, shot, FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .particle(Particles.dust(SkillMaterial.BLOCKING_GLASS, 0.6F), 4, 0D, 0D, 0D, 0.1D, 0D)
        .sound(SPYGLASS, 0.8F, 1.6F);
  }

  @ConfigDescription("Against studied species the parry window is longer and their parried shots fly back at them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Parry window against a species at Field Notes cap, as a multiple of the plain 300 ms window, at levels 1, 2 and 3.", impact = "Higher values make studied creatures easier to parry.")
    double[] windowMultiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Share of the extra window a species gives while its Field Notes are below the cap.", impact = "Higher values reward partial study more.")
    double belowCapShare = 0.5D;
    @ConfigDoc(value = "Blocks around you in which studied creatures that are after you are outlined as you raise the shield.", impact = "Higher values outline creatures farther away.")
    double outlineRadius = 12D;
    @ConfigDoc(value = "Most creatures outlined on one raise.", impact = "Lower values bound the work in a crowd.")
    int maxOutlined = 8;
    @ConfigDoc(value = "Slowest speed a returned shot keeps, in blocks a tick; a slower one is sent along your aim.", impact = "Higher values make weak shots return faster.")
    double minReturnSpeed = 0.3D;
    @ConfigDoc(value = "Speed of a returned shot sent along your aim, in blocks a tick.", impact = "Higher values return weak shots harder.")
    double fallbackSpeed = 1.6D;
    @ConfigDoc(value = "Ticks the returned shot's trail lasts.", impact = "Higher values draw a longer trail.")
    int trailTicks = 20;
  }
}
