package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.HunterBoons;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Hunter, first ability: every natural hit the raised shield stops fires the Hunter's struck boons as
 * if it had landed, scaled by level and at most once per cadence, and the attacker glows for you alone.
 */
public final class GuardedInstinct extends ShieldAbility<GuardedInstinct.Config> {
  private static final GlowLayer GLOW = new GlowLayer(Id.adapt("glow/blocking_guarded_instinct"), 605);
  private static final Id ROAR = Id.minecraft("entity.ravager.roar");

  public GuardedInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.pc(byLevel(c.shareByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
    statLore(v, Format.duration(c.glowTicks * 50D, 0), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !defender.uuid().equals(attacker.uuid())) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker), hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    int level = use.level();
    double blocked = hit == null ? 0D : Math.max(hit.damage(), hit.originalDamage());
    HunterBoons.fireStruck(p, blocked * byLevel(getConfig().shareByLevel, level));
    int glow = getConfig().glowTicks;
    if (attacker != null && attacker.isValid() && !GuardFx.outline("blocking-guarded-instinct", p, attacker,
        SkillMaterial.HUNTER_BLOOD, glow)) {
      ViewerGlowPort.current().setFor(GLOW, attacker, p, SkillMaterial.HUNTER_BLOOD, glow);
    }
    HudStatus.cooldown(p, this, cooldownMillis(level));
    Vec3 look = GuardFx.level(p);
    GuardFx.cue(this, (EntityRef) p, BlockingDeclarations.CUE_INSTINCT_PULSE, FxArgs.builder().vector("direction", look).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.only(p)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), 6, 0D, 1.1D, 0D, 0.25D, 0.02D).sound(ROAR, 0.15F, 1.6F));
    Loc shield = p.location().add(GuardFx.shieldOffset(p));
    GuardFx.packCard(this, shield, p, PackLook.BLOOD_SMALL, SkillMaterial.HUNTER_BLOOD, 0.3D, GuardFx.facing(look), 6,
        (PlayerRef viewer) -> viewer.uuid().equals(p.uuid()));
    return Outcome.QUIET;
  }

  @ConfigDescription("Hits your shield stops fire your Hunter struck boons as if they had landed, and the attacker glows for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the blocked hit's damage the boons count as taken, at levels 1, 2 and 3.", impact = "Higher values give stronger Blood Frenzy buffs.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Ticks the attacker glows for you.", impact = "Higher values track it longer.")
    int glowTicks = 200;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
