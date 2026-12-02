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
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Blocking leading Pickaxe, third ability: a melee hit blocked on stone chips the floor into the attacker. */
public final class SplinterGuard extends ShieldAbility<SplinterGuard.Config> {
  public SplinterGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 1);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef) && floor(defender) != null) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    BlockRef floor = floor(defender);
    if (attacker == null || floor == null || !attacker.isValid() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    double damage = byLevel(getConfig().damageByLevel, use.level());
    if (GuardFx.lob(defender, floor.state(), defender.location().add(0, 0.2D, 0), attacker, (EntityRef struck) -> {
      if (attacker.isValid() && !attacker.isDead()) {
        AbilityDamage.deal(attacker, damage, defender);
      }
    })) {
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid() && !attacker.isDead()) {
        AbilityDamage.deal(attacker, damage, defender);
      }
    });
    GearRigs.streak(this, defender.location().add(0, 0.2D, 0), attacker.location().add(0D, 1D, 0D).position(), floor.type(), 0.18D, 7,
        FxKind.AESTHETIC, defender, GearRigs.EVERYONE);
    fx(defender.location().add(0, 0.2D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, defender)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 1.3F);
    return Outcome.INSTANT;
  }

  private static @Nullable BlockRef floor(PlayerRef p) {
    BlockRef below = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    return PickaxeBore.STONE.contains(below.type()) ? below : null;
  }

  @ConfigDescription("Blocking a melee hit while you stand on stone flings stone shards at the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shard damage at levels 1, 2 and 3.", impact = "Higher values make blocking on stone hurt attackers more.")
    double[] damageByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 5_000L, 5_000L};
    }
  }
}
