package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Blocking leading Excavation, third ability: a parry on soft ground kicks a clod of it into the attacker. */
public final class KickedClod extends ShieldAbility<KickedClod.Config> {
  public KickedClod(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ground(defender) != null) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    BlockRef ground = ground(p);
    if (attacker == null || ground == null || !attacker.isValid() || !canDamageTarget(p, attacker)) {
      return Outcome.MISSED;
    }
    double damage = byLevel(getConfig().damageByLevel, use.level());
    if (GuardFx.lob(p, ground.state(), p.location().add(0, 0.3D, 0), attacker, (EntityRef struck) -> {
      if (attacker.isValid() && !attacker.isDead()) {
        attacker.setNoDamageTicks(0);
        AbilityDamage.deal(attacker, damage, p);
      }
    })) {
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid() && !attacker.isDead()) {
        attacker.setNoDamageTicks(0);
        AbilityDamage.deal(attacker, damage, p);
      }
    });
    Loc to = attacker.location().add(0, 1D, 0);
    GearRigs.streak(this, p.location().add(0, 0.3D, 0), to.position(), ground.type(), 0.2D, 7, FxKind.AESTHETIC, p, GearRigs.EVERYONE);
    fx(p.location().add(0, 0.3D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.9F, 1F);
    return Outcome.INSTANT;
  }

  private static @Nullable BlockRef ground(PlayerRef p) {
    BlockRef below = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    return ExcavationSoftFall.isSoftGround(below.type()) ? below : null;
  }

  @ConfigDescription("A parry while you stand on soft ground kicks a clod of it into the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clod damage at levels 1, 2 and 3.", impact = "Higher values make the kick hurt more.")
    double[] damageByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
