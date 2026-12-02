package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

/** Unarmed leading Axes, second ability: an axe Disarm knocks loose is flung straight back at its wielder. */
public final class StolenHatchet extends DisarmAbility<StolenHatchet.Config> {
  public StolenHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (ItemKinds.isAxe(item)) {
      fire(player, victim, victim.location(), false, dropped == null ? new Loose(null) : new Loose(dropped));
    }
  }

  private record Loose(@Nullable ItemEntityRef axe) {
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null) {
      return Outcome.MISSED;
    }
    double damage = byLevel(getConfig().damageByLevel, use.level());
    Loose loose = context(Loose.class);
    ItemEntityRef axe = loose == null ? null : loose.axe();
    if (axe != null && axe.isValid() && ThrownPort.current().available()) {
      Loc from = axe.location().add(0D, 0.5D, 0D);
      Vec3 velocity = victim.eyeLocation().position().subtract(from.position()).normalize().multiply(0.8D);
      PlayerRef player = use.player();
      ItemRef flung = axe.item().copy();
      Optional<Thrown> thrown = ThrownPort.current().throwItem(player, flung, from, velocity,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_AXE).spin(40D).onHit((ThrownHit hit) -> {
            if (hit.entity() != null && hit.entity().uuid().equals(victim.uuid())) {
              AbilityDamage.deal(victim, damage, player);
            }
          }).keeps(flung).build());
      if (thrown.isPresent()) {
        axe.remove();
        return Outcome.INSTANT;
      }
    }
    AbilityDamage.deal(victim, damage, use.player());
    cue(victim.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("stolen_hatchet")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
        .sound(Sounds.ITEM_TRIDENT_THROW, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An axe knocked loose by Disarm is flung straight back at its wielder as a Throwing Axe hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of the flung axe at levels 1, 2 and 3.", impact = "Higher values hurt the wielder more.")
    double[] damageByLevel = {4D, 6D, 8D};
  }
}
