package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Blocking leading Rift, third ability: a hit that would kill you while your shield is raised is taken by the shield,
 * as Void Skin would save you, without spending an ender pearl. The shield pays with part of its durability.
 */
public final class PearlBulwark extends PairAbility<PearlBulwark.Config> {
  private static final int CRACK_TICKS = 200;
  public PearlBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durabilityShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && p.isBlocking() && BlockingShields.held(this, p) && getActiveLevel(p) > 0
        && e.finalDamage() >= p.health() + p.absorption()) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef p = use.player();
    ItemRef shield = BlockingShields.preferred(p);
    if (e == null || !BlockingShields.isShield(shield) || shield.maxDamage() <= 1) {
      return Outcome.MISSED;
    }
    int cost = (int) Math.ceil(shield.maxDamage() * byLevel(getConfig().durabilityShareByLevel, use.level()));
    if (shield.maxDamage() - shield.damage() <= cost) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    BlockingShields.wear(this, p, cost);
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_PEARL_CRACK)
        .value((int) Math.round(100D * (shield.damage() + cost) / shield.maxDamage())).forTicks(CRACK_TICKS));
    GuardFx.cue(this, p.location().add(0, 1D, 0), BlockingDeclarations.CUE_RIFT_TEAR, FxArgs.builder().flag("burst", true).build(),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, p, (FxEmitter emitter) -> emitter
            .particle(Particles.PORTAL, 30, 0, 0.4D, 0.8D, 0.4D, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A killing hit while your shield is raised is taken by the shield, which loses part of its durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shield's full durability spent to stop the killing hit at levels 1, 2 and 3.", impact = "Lower values make the save cheaper.")
    double[] durabilityShareByLevel = {0.3D, 0.2D, 0.1D};

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 120_000L, 120_000L};
    }
  }
}
