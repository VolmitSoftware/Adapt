package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Hunter, third ability: a shot your raised shield stops marks its shooter. For the mark you see the
 * shooter through walls, run faster while closing on it, and your first melee hit on it hits harder. One mark at a
 * time; the outline is drawn only for you.
 */
public final class QuarryMark extends ShieldAbility<QuarryMark.Config> {
  private static final String CHANNEL = "blocking-quarry-mark";
  private static final GlowLayer GLOW = new GlowLayer(Id.adapt("glow/blocking_quarry_mark"), 630);
  private static final Id CHIME = Id.minecraft("entity.arrow.hit_player");
  private final Map<UUID, Mark> marks = playerState();

  public QuarryMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"), Hook.BLOCK);
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(c.markMillis, 0), 1);
    statLore(v, Format.pc(byLevel(c.speedByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(c.bonusByLevel, level), 0), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && hit.damager() instanceof ProjectileRef && !attacker.uuid().equals(defender.uuid())) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker), hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef shooter = use.target();
    if (shooter == null || !shooter.isValid() || shooter.isDead() || !canDamageTarget(p, shooter)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    long millis = shooter instanceof PlayerRef ? c.playerMarkMillis : c.markMillis;
    long now = System.currentTimeMillis();
    Mark before = marks.get(p.uuid());
    boolean same = before != null && before.target().uuid().equals(shooter.uuid()) && now <= before.until();
    marks.put(p.uuid(), new Mark(shooter, now + millis, same && before.spent(), same ? before.distance() : -1D));
    if (before != null && !same) {
      unmark(p, before.target());
    }
    int ticks = (int) Math.max(1L, millis / 50L);
    if (!GuardFx.outline(CHANNEL, p, shooter, SkillMaterial.HUNTER_BLOOD, ticks)) {
      ViewerGlowPort.current().setFor(GLOW, shooter, p, SkillMaterial.HUNTER_BLOOD, ticks);
    }
    Vec3 toward = shooter.location().position().subtract(p.location().position());
    GuardFx.cue(this, (EntityRef) p, BlockingDeclarations.CUE_QUARRY_MARK, FxArgs.builder().vector("direction", toward)
            .number("distance", toward.length()).entity("viewer", p.uuid()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback.only(p).particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), 8, 0D, 0.1D, 0D, 0.4D, 0D)
            .sound(CHIME, 0.4F, 0.6F));
    GuardFx.packCard(this, p.location().add(0D, 0.05D, 0D), p, PackLook.BLOOD_SMALL, SkillMaterial.HUNTER_BLOOD, 0.3D,
        GuardFx.facing(toward), 20, (PlayerRef viewer) -> viewer.uuid().equals(p.uuid()));
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null && marks.containsKey(p.uuid())) {
        AdaptApi.scheduler().runEntity(p, () -> follow(p, now));
      }
    }
  }

  /** Drops a spent mark, and speeds the player while the distance to the quarry shrinks between checks. */
  private void follow(PlayerRef p, long now) {
    Mark mark = marks.get(p.uuid());
    int level = getActiveLevel(p);
    if (mark == null) {
      return;
    }
    LivingRef target = mark.target();
    if (level <= 0 || now > mark.until() || !target.isValid() || target.isDead()) {
      marks.remove(p.uuid());
      unmark(p, target);
      return;
    }
    double distance = p.location().distance(target.location());
    Config c = getConfig();
    if (mark.distance() >= 0D && mark.distance() - distance >= c.approachBlocks) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), "quarry-speed", Attributes.MOVEMENT_SPEED,
          byLevel(c.speedByLevel, level), AttributeOperation.ADD_MULTIPLIED_TOTAL, c.speedTicks);
    }
    marks.put(p.uuid(), new Mark(target, mark.until(), mark.spent(), distance));
  }

  private static void unmark(PlayerRef p, LivingRef target) {
    MarkPort.current().clearViewerKey(CHANNEL, target.uuid().toString(), p.uuid());
    ViewerGlowPort.current().unset(GLOW, target, p);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.causingEntity() instanceof PlayerRef p) || !e.damager().uuid().equals(p.uuid())
        || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Mark mark = marks.get(p.uuid());
    int level = getActiveLevel(p);
    if (mark == null || mark.spent() || level <= 0 || !mark.target().uuid().equals(e.entity().uuid())
        || System.currentTimeMillis() > mark.until()) {
      return;
    }
    Config c = getConfig();
    double bonus = byLevel(c.bonusByLevel, level) * (mark.target() instanceof PlayerRef ? c.playerBonusShare : 1D);
    e.setDamage(e.damage() * (1D + bonus));
    marks.put(p.uuid(), new Mark(mark.target(), mark.until(), true, mark.distance()));
  }

  private record Mark(LivingRef target, long until, boolean spent, double distance) {
  }

  @ConfigDescription("A shot your shield stops marks its shooter: you see it through walls, run faster toward it and hit it harder once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds a creature shooter stays marked.", impact = "Higher values keep the mark longer.")
    long markMillis = 15_000L;
    @ConfigDoc(value = "Milliseconds a player shooter stays marked.", impact = "Higher values keep the mark on players longer.")
    long playerMarkMillis = 5_000L;
    @ConfigDoc(value = "Speed gained while closing on the quarry at levels 1, 2 and 3, as a share of walking speed.", impact = "Higher values run you down faster.")
    double[] speedByLevel = {0.2D, 0.4D, 0.4D};
    @ConfigDoc(value = "Extra damage of the first melee hit on the quarry at levels 1, 2 and 3.", impact = "Higher values make the opening hit stronger.")
    double[] bonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of that bonus a marked player takes.", impact = "Higher values hit marked players harder.")
    double playerBonusShare = 0.5D;
    @ConfigDoc(value = "Blocks the distance must shrink between two checks to count as moving toward the quarry.", impact = "Higher values need a faster approach.")
    double approachBlocks = 0.15D;
    @ConfigDoc(value = "Ticks each speed boost lasts before the next check renews it.", impact = "Higher values keep the speed longer after you turn away.")
    int speedTicks = 7;
  }
}
