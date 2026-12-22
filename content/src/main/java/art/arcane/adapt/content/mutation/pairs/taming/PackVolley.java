package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Taming leading Ranged, third ability: each kill your pets land makes your next arrows pierce one more mob. */
public final class PackVolley extends PairAbility<PackVolley.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private final Map<UUID, Integer> charges = playerState();
  private final Map<UUID, Integer> full = playerState();

  public PackVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, pet, pet.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (!ARROWS.contains(arrow.type()) || !(arrow.shooter() instanceof PlayerRef player)) {
      return;
    }
    Integer left = charges.get(player.uuid());
    if (left == null || left <= 0) {
      return;
    }
    if (left == 1) {
      charges.remove(player.uuid());
      full.remove(player.uuid());
      GuardFx.hide(player, TamingDeclarations.LAYER_BARBS);
      HudStatus.clear(player.uuid(), this, HudGlyph.CHARGES);
    } else {
      charges.put(player.uuid(), left - 1);
      GuardFx.layer(player, LayerSpec.of(TamingDeclarations.LAYER_BARBS).value(left - 1));
      HudStatus.charges(player.uuid(), this, left - 1, full.getOrDefault(player.uuid(), left));
    }
    arrow.setPierceLevel(arrow.pierceLevel() + 1);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    charges.remove(e.player().uuid());
    full.remove(e.player().uuid());
    HudStatus.clear(e.player().uuid(), this, HudGlyph.CHARGES);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int now = charges.merge(player.uuid(), byLevel(getConfig().arrowsByLevel, use.level()), Math::max);
    full.put(player.uuid(), now);
    GuardFx.layer(player, LayerSpec.of(TamingDeclarations.LAYER_BARBS).value(now));
    HudStatus.charges(player.uuid(), this, now, now);
    cue(player.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_VOLLEY_READY,
            FxArgs.builder().integer("arrows", now).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** The piercing arrows the player has left. */
  int charges(PlayerRef player) {
    return charges.getOrDefault(player.uuid(), 0);
  }

  @ConfigDescription("Pet kills charge your next arrows to pierce one more mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows charged by one pet kill at levels 1, 2 and 3; a new kill refills, it does not add.", impact = "Higher values give more piercing arrows per kill.")
    int[] arrowsByLevel = {2, 4, 6};
  }
}
