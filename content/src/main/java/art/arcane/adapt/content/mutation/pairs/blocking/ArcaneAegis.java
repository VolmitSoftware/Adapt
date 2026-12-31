package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Blocking leading Enchanting, first ability: a raised shield facing the source stops the hits a shield cannot,
 * harming magic, evoker fangs, guardian beams, dragon breath and the Warden's sonic boom, by spending experience points
 * for each point of damage stopped. With too few points, what can be paid for is stopped and the rest lands.
 */
public final class ArcaneAegis extends PairAbility<ArcaneAegis.Config> {
  private static final Id FANGS = Id.minecraft("evoker_fangs");
  /** Poison ticks arrive as magic damage in vanilla; effects over time are never stopped. */
  private static final Set<DamageCause> LINGERING = EnumSet.of(DamageCause.POISON, DamageCause.WITHER);

  public ArcaneAegis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pointsPerDamageByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.isCancelled() || e.damage() <= 0D || getActiveLevel(p) <= 0
        || !p.isBlocking() || !BlockingShields.held(this, p) || LINGERING.contains(e.cause()) || !stopped(e.damageType())) {
      return;
    }
    Vec3 source = source(e);
    if (source != null && faces(p, source)) {
      fire(p, e instanceof EntityDamageByEntityEvent hit ? hit.damager() : null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef p = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    double damage = e.damage();
    double cost = byLevel(getConfig().pointsPerDamageByLevel, use.level());
    int owed = (int) Math.ceil(damage * cost);
    int paid = ExperiencePoints.take(p, owed);
    if (paid <= 0) {
      return Outcome.MISSED;
    }
    double stopped = paid >= owed ? damage : damage * paid / owed;
    if (stopped >= damage) {
      e.setCancelled(true);
    } else {
      e.setDamage(damage - stopped);
    }
    Vec3 source = source(e);
    Vec3 toward = source == null ? p.location().direction().withY(0D) : source.subtract(p.location().position()).withY(0D);
    glyphs(p, toward, stopped, paid);
    return Outcome.QUIET;
  }

  /** Glyphs swirl into the shield face from the side the hit came from as the experience goes. */
  private void glyphs(PlayerRef p, Vec3 toward, double stopped, int paid) {
    Vec3 offset = GuardFx.shieldOffset(p);
    Loc shield = p.location().add(offset);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_ARCANE_AEGIS, FxArgs.builder().vector("dir", toward)
            .number("stopped", stopped).integer("points", paid).build(), FxPriority.COMBAT, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, 12, offset.x(), offset.y(), offset.z(), 0.3D, 0.6D)
            .chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.2F, Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.0F));
    GuardFx.packCard(this, shield, p, PackLook.GLYPH_RING, SkillMaterial.ENCHANTING_INK, 0.5D, GuardFx.facing(toward),
        getConfig().packTicks, GuardFx.others(p));
  }

  private boolean stopped(Id type) {
    for (String id : getConfig().damageTypes) {
      if (Id.parse(id).equals(type)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Where the hit came from: the caster for evoker fangs, the direct damager otherwise (the thrown potion, the
   * guardian, the Warden, the breath cloud), else the position the platform pinned the damage to.
   */
  private static @Nullable Vec3 source(EntityDamageEvent e) {
    if (e instanceof EntityDamageByEntityEvent hit) {
      EntityRef from = FANGS.equals(hit.damager().type()) ? hit.causingEntity() : hit.damager();
      return from.location().position();
    }
    return e.damageLocation() == null ? null : e.damageLocation().position();
  }

  /** The shield's front half, judged level as vanilla judges a shield; a source on top of the player counts. */
  private static boolean faces(PlayerRef p, Vec3 source) {
    Vec3 to = source.subtract(p.location().position()).withY(0D);
    Vec3 look = p.location().direction().withY(0D);
    if (to.lengthSquared() < 1.0E-6D || look.lengthSquared() < 1.0E-6D) {
      return true;
    }
    return look.normalize().dot(to.normalize()) > 0D;
  }

  @ConfigDescription("A raised shield facing the source stops harming magic, fangs, beams, dragon breath and sonic booms for experience points.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points spent per point of damage stopped at levels 1, 2 and 3.", impact = "Lower values make the guard cheaper.")
    double[] pointsPerDamageByLevel = {4D, 3D, 2D};
    @ConfigDoc(value = "Damage types a raised shield stops for experience.", impact = "Adding types lets the shield stop more kinds of damage.")
    List<String> damageTypes = List.of("minecraft:magic", "minecraft:indirect_magic", "minecraft:dragon_breath",
        "minecraft:sonic_boom");
    @ConfigDoc(value = "Ticks the glyph ring stays on the shield for resource pack viewers.", impact = "Higher values keep it longer.")
    int packTicks = 8;
  }
}
